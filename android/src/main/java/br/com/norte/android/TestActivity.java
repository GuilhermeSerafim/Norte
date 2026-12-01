package br.com.norte.android;

import android.Manifest;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.method.LinkMovementMethod;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public final class TestActivity extends AppCompatActivity {
    private static final int CAPTURE = 11;
    private static final int OFFER_NOTIFICATIONS = 12;
    private Button primary;
    private Button alertSettings;
    private TextView status;
    private TextView instructions;
    private View progress;
    private long prepareUntil;
    private boolean requestingNotifications;
    private boolean awaitingPicker;
    private int feedback;
    private final Runnable prepared = this::startWhenReady;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) {
            prepareUntil = state.getLong("prepareUntil");
            requestingNotifications = state.getBoolean("requestingNotifications");
            awaitingPicker = state.getBoolean("awaitingPicker");
            feedback = state.getInt("feedback");
        }

        DestinationContext.warm(getApplicationContext().getAssets()::open);
        PilotOcr.warm();
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
        setContentView(R.layout.activity_norte_home);
        TextView sources = findViewById(R.id.home_sources);
        sources.setMovementMethod(LinkMovementMethod.getInstance());
        View scroll = findViewById(R.id.home_scroll);
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return windowInsets;
        });
        ViewCompat.requestApplyInsets(scroll);

        status = findViewById(R.id.home_status);
        instructions = findViewById(R.id.home_instructions);
        progress = findViewById(R.id.home_progress);
        primary = findViewById(R.id.home_primary);
        primary.setOnClickListener(view -> onPrimaryAction());
        NotificationManager notices = getSystemService(NotificationManager.class);
        OfferNotification.createChannel(notices);
        alertSettings = findViewById(R.id.home_alert_settings);
        alertSettings.setOnClickListener(view -> {
            String action = notices.areNotificationsEnabled() ? Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                    : Settings.ACTION_APP_NOTIFICATION_SETTINGS;
            startActivity(new Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, OfferNotification.CHANNEL));
        });
    }

    @Override public void onResume() {
        super.onResume();
        if (!Settings.canDrawOverlays(this)) {
            prepareUntil = 0;
            if (feedback != R.string.home_overlay_open_manually) feedback = 0;
        } else if (feedback == R.string.home_overlay_open_manually) {
            feedback = 0;
        }
        updateHome();
        updateAlertSettings();
        if (prepareUntil != 0) startWhenReady();
    }

    private void onPrimaryAction() {
        feedback = 0;
        if (!Settings.canDrawOverlays(this)) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException e) {
                feedback = R.string.home_overlay_open_manually;
            }
            updateHome();
        } else if (shouldRequestOfferAlerts()) {
            requestingNotifications = true;
            getPreferences(MODE_PRIVATE).edit().putBoolean("askedForOfferAlerts", true).apply();
            updateHome();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, OFFER_NOTIFICATIONS);
        } else {
            beginCapture();
        }
    }

    private void updateHome() {
        boolean allowed = Settings.canDrawOverlays(this);
        boolean preparing = prepareUntil != 0;
        status.setText(allowed ? R.string.home_overlay_allowed : R.string.home_overlay_required);
        int instruction = allowed ? R.string.home_ready_instructions : R.string.home_overlay_instructions;
        if (feedback != 0) instruction = feedback;
        if (preparing || awaitingPicker) instruction = R.string.home_preparing;
        instructions.setText(instruction);
        progress.setVisibility(preparing ? View.VISIBLE : View.GONE);
        primary.setText(allowed ? R.string.home_start : R.string.home_allow_overlay);
        primary.setEnabled(!preparing && !awaitingPicker && !requestingNotifications);
    }

    private boolean shouldRequestOfferAlerts() {
        return shouldRequestOfferAlerts(Build.VERSION.SDK_INT,
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS),
                getPreferences(MODE_PRIVATE).getBoolean("askedForOfferAlerts", false));
    }

    static boolean shouldRequestOfferAlerts(int sdkVersion, int permission, boolean asked) {
        return sdkVersion >= Build.VERSION_CODES.TIRAMISU
                && permission != PackageManager.PERMISSION_GRANTED && !asked;
    }

    private void updateAlertSettings() {
        NotificationManager notices = getSystemService(NotificationManager.class);
        boolean enabled = notices.areNotificationsEnabled() &&
                notices.getNotificationChannel(OfferNotification.CHANNEL).getImportance() != NotificationManager.IMPORTANCE_NONE;
        alertSettings.setVisibility(enabled || shouldRequestOfferAlerts() ? View.GONE : View.VISIBLE);
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(request, permissions, grantResults);
        if (request == OFFER_NOTIFICATIONS) {
            requestingNotifications = false;
            updateAlertSettings();
            beginCapture();
        }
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
        updateHome();
        startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), CAPTURE);
    }

    @Override protected void onPause() {
        primary.removeCallbacks(prepared);
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putLong("prepareUntil", prepareUntil);
        state.putBoolean("requestingNotifications", requestingNotifications);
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
