package com.sam.videoplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Keeps the app process alive (and shows a notification) while video audio plays in the background. */
public class BgService extends Service {
    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("bg", "تشغيل بالخلفية", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "bg");
        } else b = new Notification.Builder(this);
        Intent open = new Intent(this, PlayerActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        boolean sleepTimer = intent != null && intent.getBooleanExtra("sleep", false);
        b.setContentTitle("مشغل فيديو")
                .setContentText(sleepTimer ? "مؤقت النوم شغال، التشغيل هيقف لوحده" : "التشغيل شغال في الخلفية، دوس للرجوع")
                .setSmallIcon(R.drawable.ic_play).setContentIntent(pi).setOngoing(true);
        if (Build.VERSION.SDK_INT >= 29) startForeground(11, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(11, b.build());
        return START_NOT_STICKY;
    }
}
