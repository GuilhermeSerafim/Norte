package br.com.norte.android;

import android.app.Activity;
import android.app.NotificationManager;
import android.Manifest;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.graphics.Color;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class TestActivity extends Activity {
    private static final int CAPTURE = 11;
    private static final int OFFER_NOTIFICATIONS = 12;
    private LinearLayout page;
    private Button allow, start, alertSettings;
    private TextView feedback;
    private long prepareUntil;
    private final Runnable prepared = this::startWhenReady;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        DestinationContext.warm(getApplicationContext().getAssets()::open);
        PilotOcr.warm();
        ScrollView scroll = new ScrollView(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        scroll.setBackgroundColor(Color.rgb(247, 250, 248));
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            int padding = Math.round(20 * getResources().getDisplayMetrics().density);
            page.setPadding(padding, padding + insets.getSystemWindowInsetTop(),
                    padding, padding + insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(scroll);
        label("Norte", 25);
        label("Compartilhe o app da oferta. A leitura da tela acontece no celular. Para localizar os endereços de cada oferta na capital, o Norte envia o nome do local ou a rua e o número ao servidor e à busca Photon (OpenStreetMap). O servidor envia as coordenadas ao roteador. A sessão dura cinco minutos.", 16);
        allow = button("Permitir exibição sobre outros apps", v -> {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
            } catch (android.content.ActivityNotFoundException e) {
                feedback.setText("Abra os ajustes do Android e permita que Norte apareça sobre outros apps.");
            }
        });
        start = button("Iniciar leitura", v -> {
            if (Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
                    && !getPreferences(MODE_PRIVATE).getBoolean("askedForOfferAlerts",false)) {
                getPreferences(MODE_PRIVATE).edit().putBoolean("askedForOfferAlerts",true).apply();
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},OFFER_NOTIFICATIONS);
            } else beginCapture();
        });
        NotificationManager notices=getSystemService(NotificationManager.class);
        OfferNotification.createChannel(notices);
        alertSettings = button("Ativar avisos de oferta nos ajustes", v -> {
            String action=notices.areNotificationsEnabled() ? Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                    : Settings.ACTION_APP_NOTIFICATION_SETTINGS;
            startActivity(new Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID,OfferNotification.CHANNEL));
        });
        feedback = label("", 15);
    }

    @Override public void onResume() {
        super.onResume();
        boolean allowed = Settings.canDrawOverlays(this);
        allow.setEnabled(!allowed);
        allow.setText(allowed ? "Sobreposição permitida" : "Permitir exibição sobre outros apps");
        start.setEnabled(allowed);
        updateAlertSettings();
    }

    private void updateAlertSettings() {
        NotificationManager notices=getSystemService(NotificationManager.class);
        boolean enabled=notices.areNotificationsEnabled() &&
                notices.getNotificationChannel(OfferNotification.CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
        boolean firstPrompt=Build.VERSION.SDK_INT>=33 && !getPreferences(MODE_PRIVATE).getBoolean("askedForOfferAlerts",false);
        alertSettings.setVisibility(enabled || firstPrompt ? View.GONE : View.VISIBLE);
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grantResults) {
        super.onRequestPermissionsResult(request,permissions,grantResults);
        if (request==OFFER_NOTIFICATIONS) {
            updateAlertSettings();
            beginCapture();
        }
    }

    private void beginCapture() {
        prepareUntil=android.os.SystemClock.elapsedRealtime()+30_000;
        startWhenReady();
    }

    private void startWhenReady() {
        boolean preparing=!PilotOcr.initialized || (DestinationContext.cached==null && !DestinationContext.loadFailed);
        if (preparing && android.os.SystemClock.elapsedRealtime()<prepareUntil) {
            start.setEnabled(false);
            feedback.setText("Preparando o leitor e a base local. O Android abrirá o compartilhamento em seguida.");
            start.postDelayed(prepared,200);
            return;
        }
        start.setEnabled(true);
        feedback.setText("");
        startActivityForResult(getSystemService(MediaProjectionManager.class).createScreenCaptureIntent(), CAPTURE);
    }

    @Override protected void onPause() {
        start.removeCallbacks(prepared);
        super.onPause();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != CAPTURE) return;
        if (result != RESULT_OK || data == null) {
            feedback.setText("Compartilhamento cancelado. Você pode tentar de novo.");
            return;
        }
        Intent service = new Intent(this, CaptureService.class)
                .putExtra("result", result).putExtra("grant", data);
        startForegroundService(service);
        feedback.setText("Permissão recebida. Abra o app selecionado.");
    }

    private TextView label(String value, int size) {
        TextView text = new TextView(this);
        int gap = (int) (8 * getResources().getDisplayMetrics().density);
        text.setPadding(0, gap, 0, gap);
        text.setTextSize(size);
        text.setTextColor(Color.rgb(28, 48, 43));
        text.setText(value);
        page.addView(text);
        return text;
    }

    private Button button(String title, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(title);
        button.setOnClickListener(listener);
        page.addView(button);
        return button;
    }
}
