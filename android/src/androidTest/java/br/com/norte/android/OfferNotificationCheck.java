package br.com.norte.android;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.List;

final class OfferNotificationCheck {
    static void run(Context context, boolean denied) {
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        OfferNotification subject=new OfferNotification(context);
        try {
            subject.show(1,"Destino A","Calculando…");
            if(denied) {
                if(subject.enabled()) throw new AssertionError("O teste exige notificações desligadas");
                SystemClock.sleep(350);
                expect(manager,0,null,null);
                return;
            }
            String first=expect(manager,1,"Destino A","Calculando…").getKey();
            subject.show(1,"Destino A","Calculando…");
            subject.show(1,"Destino A","Rua A");
            if(!first.equals(expect(manager,1,"Destino A","Rua A").getKey())) throw new AssertionError("Aviso duplicado");
            subject.suspend();
            expect(manager,0,null,null);
            subject.show(1,"Destino A","Rua A");
            StatusBarNotification restored=expect(manager,1,"Destino A","Rua A");
            if(!first.equals(restored.getKey())) throw new AssertionError("Aviso restaurado com outra identidade");
            Notification notice=restored.getNotification();
            if(notice.getGroup()==null || notice.getGroupAlertBehavior()!=Notification.GROUP_ALERT_SUMMARY
                    || (notice.flags & Notification.FLAG_GROUP_SUMMARY)!=0)
                throw new AssertionError("Aviso restaurado sem supressão de alerta");
            subject.show(2,"Destino B","Rua B");
            subject.show(1,"Destino A","Rua atrasada");
            StatusBarNotification next=expect(manager,1,"Destino B","Rua B");
            if(first.equals(next.getKey())) throw new AssertionError("Mesma identidade em ofertas diferentes");
            if(next.getNotification().getGroupAlertBehavior()!=Notification.GROUP_ALERT_ALL)
                throw new AssertionError("Nova oferta com alerta suprimido");
            subject.clear();
            subject.show(2,"Destino B","Rua atrasada");
            expect(manager,0,null,null);
        } finally {
            subject.clear();
        }
    }

    private static StatusBarNotification expect(NotificationManager manager,int count,String title,String pavement) {
        long deadline=SystemClock.elapsedRealtime()+3000;
        do {
            List<StatusBarNotification> active=new ArrayList<>();
            for(StatusBarNotification n: manager.getActiveNotifications())
                if(OfferNotification.CHANNEL.equals(n.getNotification().getChannelId())) active.add(n);
            if(active.size()==count) {
                if(count==0) return null;
                StatusBarNotification current=active.get(0);
                Notification n=current.getNotification();
                String line=n.extras.getString(Notification.EXTRA_TEXT,"");
                if(n.extras.getString(Notification.EXTRA_TITLE,"").equals(title) && line.equals(pavement)
                        && (n.flags & Notification.FLAG_ONLY_ALERT_ONCE)!=0
                        && n.visibility==Notification.VISIBILITY_SECRET) return current;
            }
            SystemClock.sleep(60);
        } while(SystemClock.elapsedRealtime()<deadline);
        throw new AssertionError("Esperava "+count+" aviso(s), destino="+title+", percurso="+pavement);
    }
}
