package br.com.norte.android;

import android.animation.ValueAnimator;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.method.LinkMovementMethod;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public final class TestActivity extends AppCompatActivity {
    private static final int CAPTURE = 11;
    private Button primary;
    private View statusPanel;
    private TextView status;
    private TextView instructions;
    private View progress;
    private HomeOpening opening;
    private boolean openingRequested;
    private boolean returningFromSetup;
    private long prepareUntil;
    private boolean awaitingPicker;
    private int feedback;
    private final Runnable warmReader = PilotOcr::warm;
    private final Runnable prepared = this::startWhenReady;
    private final BroadcastReceiver captureState = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!CaptureService.isCaptureActive() && feedback == R.string.home_capture_allowed) feedback = 0;
            updateHome();
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            prepareUntil = state.getLong("prepareUntil");
            awaitingPicker = state.getBoolean("awaitingPicker");
            feedback = state.getInt("feedback");
        }

        DestinationContext.warm(getApplicationContext().getAssets()::open);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
        setContentView(R.layout.activity_norte_home);
        openingRequested = state == null || state.getBoolean("openingRequested");
        TextView mapCredits = findViewById(R.id.home_map_credits);
        mapCredits.setMovementMethod(LinkMovementMethod.getInstance());
        View scroll = findViewById(R.id.home_scroll);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(scroll);

        statusPanel = findViewById(R.id.home_status_panel);
        status = findViewById(R.id.home_status);
        instructions = findViewById(R.id.home_instructions);
        progress = findViewById(R.id.home_progress);
        primary = findViewById(R.id.home_primary);
        primary.setOnClickListener(view -> onPrimaryAction());
        // Remove the per-offer channel left by earlier installations.
        getSystemService(NotificationManager.class).deleteNotificationChannel("norte_ofertas");
    }

    @Override protected void onRestart() {
        super.onRestart();
        openingRequested = true;
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        openingRequested = true;
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && opening != null) opening.startWhenVisible();
    }

    @Override protected void onStart() {
        super.onStart();
        ContextCompat.registerReceiver(this, captureState, new IntentFilter(CaptureService.CAPTURE_STATE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override protected void onStop() {
        unregisterReceiver(captureState);
        super.onStop();
    }

    @Override public void onResume() {
        super.onResume();
        boolean showOpening = openingRequested && !returningFromSetup;
        openingRequested = false;
        returningFromSetup = false;
        if (!Settings.canDrawOverlays(this)) {
            prepareUntil = 0;
            if (feedback != R.string.home_overlay_open_manually) feedback = 0;
        } else if (feedback == R.string.home_overlay_open_manually) {
            feedback = 0;
        }
        updateHome();
        if (prepareUntil != 0) startWhenReady();
        if (showOpening && prepareUntil == 0 && !awaitingPicker
                && !CaptureService.isCaptureActive() && ValueAnimator.areAnimatorsEnabled()
                && !isFinishing()) {
            opening = new HomeOpening(findViewById(android.R.id.content), findViewById(R.id.home_scroll),
                    findViewById(R.id.home_wordmark), () -> {
                        opening = null;
                        primary.post(warmReader);
                    });
            opening.startWhenVisible();
        } else {
            primary.post(warmReader);
        }
    }

    private void onPrimaryAction() {
        feedback = 0;
        if (CaptureService.isCaptureActive()) {
            stopService(new Intent(this, CaptureService.class));
        } else if (!Settings.canDrawOverlays(this)) {
            try {
                returningFromSetup = true;
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException e) {
                returningFromSetup = false;
                feedback = R.string.home_overlay_open_manually;
            }
            updateHome();
        } else {
            beginCapture();
        }
    }

    private void updateHome() {
        boolean allowed = Settings.canDrawOverlays(this);
        boolean preparing = prepareUntil != 0;
        boolean capturing = CaptureService.isCaptureActive();
        status.setVisibility(allowed ? View.GONE : View.VISIBLE);
        int instruction = allowed ? 0 : R.string.home_overlay_instructions;
        if (feedback != 0) instruction = feedback;
        if (preparing || awaitingPicker) instruction = R.string.home_preparing;
        instructions.setText(instruction == 0 ? null : getText(instruction));
        statusPanel.setVisibility(instruction == 0 ? View.GONE : View.VISIBLE);
        progress.setVisibility(preparing ? View.VISIBLE : View.GONE);
        int primaryAction = allowed ? R.string.home_start : R.string.home_allow_overlay;
        primary.setText(capturing ? R.string.home_stop : primaryAction);
        primary.setEnabled(!preparing && !awaitingPicker);
    }

    private void beginCapture() {
        if (!Settings.canDrawOverlays(this)) {
            updateHome();
            return;
        }
        prepareUntil = SystemClock.elapsedRealtime() + 30_000;
        updateHome();
        startWhenReady();
    }

    private void startWhenReady() {
        primary.removeCallbacks(prepared);
        boolean preparing = !PilotOcr.initialized || (DestinationContext.cached == null && !DestinationContext.loadFailed);
        if (preparing && SystemClock.elapsedRealtime() < prepareUntil) {
            primary.postDelayed(prepared, 200);
            return;
        }
        prepareUntil = 0;
        awaitingPicker = true;
        returningFromSetup = true;
        updateHome();
        startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), CAPTURE);
    }

    @Override protected void onPause() {
        primary.removeCallbacks(prepared);
        if (opening != null) {
            opening.finish();
            opening = null;
        }
        primary.removeCallbacks(warmReader);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("openingRequested", openingRequested && !isChangingConfigurations()
                && !returningFromSetup && !awaitingPicker && !CaptureService.isCaptureActive());
        state.putLong("prepareUntil", prepareUntil);
        state.putBoolean("awaitingPicker", awaitingPicker);
        state.putInt("feedback", feedback);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != CAPTURE) return;
        awaitingPicker = false;
        if (result != RESULT_OK || data == null) {
            feedback = R.string.home_cancelled;
        } else {
            Intent service = new Intent(this, CaptureService.class)
                    .putExtra("result", result).putExtra("grant", data);
            if (BuildConfig.DEBUG) {
                service.putExtra("diagnoseResolution", getIntent().getBooleanExtra("diagnoseResolution", false));
            }
            startForegroundService(service);
            feedback = R.string.home_capture_allowed;
        }
        updateHome();
    }
}
