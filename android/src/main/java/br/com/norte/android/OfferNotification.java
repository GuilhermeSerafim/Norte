package br.com.norte.android;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

/** One short-lived Android notification for the confirmed offer on screen. */
final class OfferNotification {
    static final String CHANNEL = "norte_ofertas";
    private static final int ID = 2;
    private final Context context;
    private final NotificationManager manager;
    private long generation = -1;
    private boolean active, posted, silent;
    private long lastPost;
    private String previousDestination, previousPavement;

    OfferNotification(Context context) {
        this.context=context;
        manager=context.getSystemService(NotificationManager.class);
        createChannel(manager);
        for (StatusBarNotification notice : manager.getActiveNotifications()) {
            if (CHANNEL.equals(notice.getNotification().getChannelId())) manager.cancel(notice.getTag(),notice.getId());
        }
    }

    static void createChannel(NotificationManager manager) {
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"Ofertas de corrida",NotificationManager.IMPORTANCE_HIGH));
    }

    boolean enabled() {
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }

    void show(long offer, String destination, String pavement) {
        if (offer<generation || (offer==generation && !active)) return;
        long now=SystemClock.elapsedRealtime();
        if (offer!=generation) {
            clear();
            generation=offer;
            active=true;
        } else if (posted && destination.equals(previousDestination) && pavement.equals(previousPavement)
                && now-lastPost<OfferSession.LIMIT_MS) return;
        if (!enabled()) return;
        boolean firstPost=previousDestination==null;
        boolean restoring=!posted && !firstPost;
        if (restoring) silent=true;
        boolean changed=firstPost || !destination.equals(previousDestination) || !pavement.equals(previousPavement);
        Notification.Builder notice=new Notification.Builder(context,CHANNEL)
                .setSmallIcon(R.drawable.ic_destination)
                .setContentTitle(destination.replace("\n"," · "))
                .setContentText(pavement.replace("\n"," · "))
                .setStyle(new Notification.BigTextStyle().bigText(pavement))
                .setVisibility(Notification.VISIBILITY_SECRET)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setTimeoutAfter(OfferSession.LIMIT_MS*2);
        if (silent) {
            // A cancelled notification is a new post to Android even when it uses the same ID.
            // Keep it visible as a child notification and suppress the child's alert.
            notice.setGroup(tag()).setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY);
        }
        manager.notify(tag(),ID,notice.build());
        if (BuildConfig.DEBUG && changed) android.util.Log.i("NortePilot",
                firstPost ? "Notificação de oferta publicada" : "Notificação da oferta atualizada");
        posted=true;
        previousDestination=destination;
        previousPavement=pavement;
        lastPost=now;
    }

    private String tag() { return "oferta-"+generation; }

    void retain(long offer) {
        if (posted && offer==generation) show(offer,previousDestination,previousPavement);
    }

    void suspend() {
        if (!posted) return;
        manager.cancel(tag(),ID);
        posted=false;
        if (BuildConfig.DEBUG) android.util.Log.i("NortePilot","Notificação da oferta retirada");
    }

    void clear() {
        suspend();
        active=false;
        silent=false;
        previousDestination=null;
        previousPavement=null;
    }
}
