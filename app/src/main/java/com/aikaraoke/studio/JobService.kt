package com.aikaraoke.studio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/** Uzun işlemler (analiz, video oluşturma) sırasında uygulamanın arka planda öldürülmemesi için ön plan servisi. */
class JobService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        val n = build(this, intent?.getStringExtra("text") ?: "Çalışıyor…", -1)
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(ID, n)
        return START_NOT_STICKY
    }

    companion object {
        private const val ID = 42
        private const val CH = "jobs"

        fun ensureChannel(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CH) == null)
                nm.createNotificationChannel(NotificationChannel(CH, "İşlemler", NotificationManager.IMPORTANCE_LOW))
        }

        fun build(ctx: Context, text: String, percent: Int): Notification {
            val pi = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            return Notification.Builder(ctx, CH)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle("AI Karaoke Studio")
                .setContentText(text)
                .setOngoing(true).setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .setProgress(100, percent.coerceAtLeast(0), percent < 0)
                .build()
        }

        fun start(ctx: Context, text: String) {
            ContextCompat.startForegroundService(ctx, Intent(ctx, JobService::class.java).putExtra("text", text))
        }

        fun update(ctx: Context, text: String, percent: Int) {
            runCatching { ctx.getSystemService(NotificationManager::class.java).notify(ID, build(ctx, text, percent)) }
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, JobService::class.java)) }
    }
}
