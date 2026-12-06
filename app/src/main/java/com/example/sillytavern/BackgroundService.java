package com.example.sillytavern;

import android.app.*;
import android.content.*;
import android.net.wifi.WifiManager;
import android.os.*;

/**
 * Foreground service that keeps the app process (and its network connections) alive
 * while MainActivity is in the background. Started/stopped by MainActivity.
 */
public class BackgroundService extends Service {
    static final String CHANNEL = "sillybrowse_background";
    static final int NOTIF_ID = 1001;
    PowerManager.WakeLock wakeLock;
    WifiManager.WifiLock wifiLock;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Background activity", NotificationManager.IMPORTANCE_LOW));
        }
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setContentTitle("SillyBrowse is running in the background")
         .setContentText("Tap to return to the app")
         .setSmallIcon(R.drawable.ic_sillybrowse)
         .setContentIntent(pi)
         .setOngoing(true);
        Notification n = b.build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, 0x40000000); // FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        else startForeground(NOTIF_ID, n);

        try {
            if (wakeLock == null) {
                PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SillyBrowse:background");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire();
            }
            if (wifiLock == null) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wm != null) {
                    wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "SillyBrowse:wifi");
                    wifiLock.setReferenceCounted(false);
                    wifiLock.acquire();
                }
            }
        } catch (Exception ignored) {}
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) {}
        try { if (wifiLock != null && wifiLock.isHeld()) wifiLock.release(); } catch (Exception ignored) {}
        wakeLock = null; wifiLock = null;
        super.onDestroy();
    }
}
