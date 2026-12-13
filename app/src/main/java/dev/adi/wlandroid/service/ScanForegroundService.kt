package dev.adi.wlandroid.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicBoolean

class ScanForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "WlanDroid Active Scan"
        val body = intent?.getStringExtra(EXTRA_BODY) ?: "Scanning network..."
        val progress = intent?.getIntExtra(EXTRA_PROGRESS, -1) ?: -1
        startForeground(NOTIFICATION_ID, buildNotification(this, title, body, progress))
        isForegroundStarted.set(true)

        if (pendingStop.getAndSet(false)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            isForegroundStarted.set(false)
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        isForegroundStarted.set(false)
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "wlandroid_scan_channel"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"
        const val EXTRA_PROGRESS = "extra_progress"

        private val pendingStop = AtomicBoolean(false)
        private val isForegroundStarted = AtomicBoolean(false)

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(
                            CHANNEL_ID,
                            "Active Network Scans",
                            NotificationManager.IMPORTANCE_LOW
                        )
                    )
                }
            }
        }

        private fun buildNotification(context: Context, title: String, body: String, progress: Int) =
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(body)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .apply {
                    if (progress in 0..100) setProgress(100, progress, false)
                    else setProgress(0, 0, true)
                }
                .build()

        fun start(context: Context, title: String, body: String) {
            runCatching {
                pendingStop.set(false)
                ensureChannel(context)
                val intent = Intent(context, ScanForegroundService::class.java).apply {
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_BODY, body)
                    putExtra(EXTRA_PROGRESS, 0)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun updateProgress(context: Context, title: String, body: String, progress: Int) {
            runCatching {
                ensureChannel(context)
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID, buildNotification(context, title, body, progress))
            }
        }

        fun stop(context: Context) {
            runCatching {
                pendingStop.set(true)
                if (isForegroundStarted.get()) {
                    context.stopService(Intent(context, ScanForegroundService::class.java))
                }
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIFICATION_ID)
            }
        }
    }
}
