package com.gprayer.app.radio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.gprayer.app.R
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.RadioStations

/**
 * Plays one live station in the background with a media notification, so the radio
 * keeps going while the screen is off and the system controls show up.
 */
class RadioService : Service() {

    companion object {
        const val ACTION_START = "com.gprayer.app.radio.START"
        const val ACTION_STOP = "com.gprayer.app.radio.STOP"
        const val EXTRA_KEY = "station"
        const val CHANNEL = "radio_playback"
        /** تاج اللوج: منه يتعرف إذا السيرفس اشتغلت أصلاً على جهاز المستخدم. */
        const val TAG = "GPrayerRadio"
        private const val NOTIFICATION_ID = 7701

        @Volatile
        var playingKey: String? = null
            private set

        @Volatile
        var lastError: String? = null
            private set

        /**
         * المحطة اللي بتحمّل دلوقتي. من غيرها الشاشة كانت بتفضل تقول «متوقفة» من لحظة
         * الضغط لحد ما الصوت يبدأ (١–٥ ثواني) — والمستخدم بيفتكر إن الزرار مش شغال.
         */
        @Volatile
        var startingKey: String? = null
            private set

        fun start(context: Context, key: String) {
            val intent = Intent(context, RadioService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_KEY, key)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        /** The tests mark a station as playing without opening a stream. */
        internal fun setPlayingForTest(key: String?) {
            playingKey = key
        }

        fun stop(context: Context) {
            context.startService(Intent(context, RadioService::class.java).apply { action = ACTION_STOP })
        }

        fun clearError() {
            lastError = null
        }

        /** للاختبارات وللشاشة: الحالة الحقيقية للسيرفس في لحظة واحدة. */
        internal fun setStartingForTest(key: String?) {
            startingKey = key
        }
    }

    /** A stream that never answers must not spin forever: twenty seconds, then the next address. */
    private val handler = Handler(Looper.getMainLooper())
    private var watchdog: Runnable? = null

    private var player: MediaPlayer? = null
    private var session: MediaSession? = null
    private var currentKey: String? = null
    private var urlIndex = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Prefs.init(this)
        when (intent?.action) {
            ACTION_STOP -> {
                stopPlayback()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val key = intent.getStringExtra(EXTRA_KEY) ?: return START_NOT_STICKY
                if (key == currentKey && player?.isPlaying == true) return START_STICKY
                play(key)
            }
        }
        return START_STICKY
    }

    private fun play(key: String, resetIndex: Boolean = true) {
        val station = RadioStations.byKey(key) ?: return
        if (resetIndex && currentKey != key) urlIndex = 0
        stopPlayback()
        currentKey = key
        lastError = null
        startingKey = key
        android.util.Log.i(TAG, "radio start " + key + " url=" + station.urls.getOrNull(urlIndex))
        val title = station.name
        startForeground(NOTIFICATION_ID, buildNotification(title, false))
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(station.urls[urlIndex.coerceIn(0, station.urls.size - 1)])
            mp.setOnPreparedListener {
                cancelWatchdog()
                android.util.Log.i(TAG, "radio prepared " + key)
                it.start()
                playingKey = key
                startingKey = null
                updateNotification(title, true)
            }
            mp.setOnErrorListener { _, what, extra ->
                android.util.Log.w(TAG, "radio error " + key + " what=" + what + " extra=" + extra)
                // Try the station's next address before giving up on it.
                val stationNow = RadioStations.byKey(key)
                if (stationNow != null && urlIndex + 1 < stationNow.urls.size) {
                    urlIndex++
                    play(key)
                } else {
                    fail()
                }
                true
            }
            mp.prepareAsync()
            armWatchdog(key)
            player = mp
            session = MediaSession(this, "gprayer-radio").apply {
                isActive = true
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() {
                        currentKey?.let { play(it) }
                    }

                    override fun onStop() = stopPlayback()

                    override fun onPause() = stopPlayback()
                })
                setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_STOP or PlaybackState.ACTION_PAUSE)
                        .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                        .build()
                )
            }
        } catch (e: Exception) {
            fail()
        }
    }

    private fun armWatchdog(key: String) {
        cancelWatchdog()
        val runnable = Runnable {
            val stationNow = RadioStations.byKey(key)
            if (stationNow != null && urlIndex + 1 < stationNow.urls.size) {
                urlIndex++
                play(key)
            } else {
                fail()
            }
        }
        watchdog = runnable
        handler.postDelayed(runnable, 20_000L)
    }

    private fun cancelWatchdog() {
        watchdog?.let { handler.removeCallbacks(it) }
        watchdog = null
    }

    private fun fail() {
        cancelWatchdog()
        lastError = "stream"
        playingKey = null
        startingKey = null
        stopPlayback()
        val localized = LocaleHelper.localized(this)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(localized.getString(R.string.radio_failed))
            .setContentText(localized.getString(R.string.radio_failed_body))
            .setAutoCancel(true)
            .build()
        try {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            // Nothing else to do.
        }
        stopSelf()
    }

    private fun stopPlayback() {
        cancelWatchdog()
        try {
            player?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (e: Exception) {
            // Already released.
        }
        player = null
        playingKey = null
        startingKey = null
        session?.isActive = false
        session?.release()
        session = null
        stopForeground(true)
    }

    private fun buildNotification(title: String, playing: Boolean): Notification {
        ensureChannel()
        val localized = LocaleHelper.localized(this)
        val open = PendingIntent.getActivity(
            this,
            9100,
            Intent(this, com.gprayer.app.ui.RadioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            9101,
            Intent(this, RadioService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(localized.getString(if (playing) R.string.radio_playing_now else R.string.radio_connecting))
            .setContentIntent(open)
            .addAction(R.drawable.ic_nav_radio, localized.getString(R.string.radio_stop), stop)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification(title: String, playing: Boolean) {
        try {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager)
                .notify(NOTIFICATION_ID, buildNotification(title, playing))
        } catch (e: Exception) {
            // Ignore: the service keeps playing.
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL,
            getString(R.string.radio_channel),
            NotificationManager.IMPORTANCE_LOW
        )
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        stopPlayback()
        super.onDestroy()
    }
}
