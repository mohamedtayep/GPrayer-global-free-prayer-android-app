package com.gprayer.app.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.gprayer.app.R
import com.gprayer.app.core.MushafDownloadState
import com.gprayer.app.core.MushafPages

/**
 * Keeps the 604-page download going when the screen goes off or the app is left:
 * a foreground service with a quiet progress notification, so nothing stops silently.
 */
class MushafDownloadService : Service() {

    companion object {
        private const val CHANNEL = "mushaf_download"
        private const val ID = 4201
        private const val DONE_ID = 4202
        const val ACTION_START = "com.gprayer.app.action.MUSHAF_START"
        const val ACTION_STOP = "com.gprayer.app.action.MUSHAF_STOP"

        fun start(context: Context) {
            val intent = Intent(context, MushafDownloadService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            try {
                context.startService(Intent(context, MushafDownloadService::class.java).setAction(ACTION_STOP))
            } catch (e: Exception) {
                // The service is already gone; nothing to stop.
            }
        }
    }

    private var downloader: MushafPages.Downloader? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return try {
            handle(intent)
        } catch (e: Throwable) {
            MushafDownloadState.lastError = e.javaClass.simpleName + ": " + (e.message ?: "")
            MushafDownloadState.running = false
            stopSelf()
            START_NOT_STICKY
        }
    }

    private fun handle(intent: Intent?): Int {
        if (intent?.action == ACTION_STOP) {
            downloader?.cancelled = true
            MushafDownloadState.running = false
            stopSelf()
            return START_NOT_STICKY
        }
        if (MushafDownloadState.running) return START_STICKY
        createChannel()
        startForeground(ID, progressNotification(0, MushafPages.PAGE_COUNT))
        MushafDownloadState.reset()
        MushafDownloadState.running = true
        val task = MushafPages.Downloader(this)
        downloader = task
        task.onProgress = { done, total, retrying, page ->
            MushafDownloadState.done = done
            MushafDownloadState.total = total
            MushafDownloadState.retrying = retrying
            MushafDownloadState.page = page
            if (done % 4 == 0 || retrying > 0) {
                notificationManager()?.notify(ID, progressNotification(done, total))
            }
        }
        Thread {
            val ok = try {
                task.run()
            } catch (e: Throwable) {
                MushafDownloadState.lastError = e.javaClass.simpleName + ": " + (e.message ?: "")
                false
            }
            MushafDownloadState.running = false
            MushafDownloadState.finished = true
            MushafDownloadState.ok = ok
            MushafDownloadState.missing = if (ok) 0 else MushafPages.missingPages(this).size
            MushafDownloadState.lastError = task.lastError
            try {
                stopForegroundCompat()
                if (ok) notificationManager()?.notify(DONE_ID, doneNotification())
            } catch (e: Throwable) {
                // Nothing to show is not a failure worth crashing over.
            }
            stopSelf()
        }.also { it.isDaemon = true; it.start() }
        return START_STICKY
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun notificationManager(): NotificationManager? =
        getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL,
            getString(R.string.mushaf_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.mushaf_channel_desc)
            setShowBadge(false)
        }
        notificationManager()?.createNotificationChannel(channel)
    }

    private fun openApp(): PendingIntent? {
        val intent = Intent(this, MushafDownloadActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun progressNotification(done: Int, total: Int): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.mushaf_download_title))
            .setContentText(getString(R.string.mushaf_notif_progress, done, total))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(total.coerceAtLeast(1), done, false)
        openApp()?.let { builder.setContentIntent(it) }
        return builder.build()
    }

    private fun doneNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.mushaf_download_title))
            .setContentText(getString(R.string.mushaf_download_done))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .apply { openApp()?.let { setContentIntent(it) } }
            .build()
}
