package com.ferrous.music

import android.app.*
import android.content.Intent
import android.os.IBinder

class TransferService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    private val refresh: () -> Unit = {
        val pending = Downloads.pending()
        val message = pending.firstOrNull()?.title ?: "Finishing"
        val tap = PendingIntent.getActivity(this, 712, Intent(this, MainActivity::class.java)
            .putExtra("widgetPage","Downloads").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this,"downloads").setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Ferrous · ${pending.size} remaining").setContentText(message)
            .setContentIntent(tap).setOnlyAlertOnce(true).setOngoing(true)
            .setProgress(100,Downloads.percent.coerceAtLeast(0),Downloads.percent < 0).build()
        startForeground(712,notification)
        if (pending.isEmpty() || Downloads.paused) stopSelf()
    }
    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("downloads","Offline music",NotificationManager.IMPORTANCE_LOW))
        Downloads.add(refresh)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        refresh()
        return START_NOT_STICKY
    }
    override fun onDestroy() { Downloads.remove(refresh); super.onDestroy() }
}
