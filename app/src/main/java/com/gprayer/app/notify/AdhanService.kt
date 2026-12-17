package com.gprayer.app.notify

import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.gprayer.app.R
import com.gprayer.app.core.AdhanSound
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs

/**
 * Plays the adhan once, in the background, with a stop action.
 * No audio is bundled except the CC0 recording in res/raw; the user can point
 * this at any file on the device instead.
 */
class AdhanService : Service() {

    companion object {
        const val ACTION_PLAY = "com.gprayer.app.action.PLAY_ADHAN"
        const val ACTION_STOP = "com.gprayer.app.action.STOP_ADHAN"
        const val EXTRA_PRAYER = "prayer"
        const val EXTRA_TIME = "time"
        private const val NOTIFICATION_ID = 42

        fun start(context: Context, prayer: Prayer, atMillis: Long) {
            val intent = Intent(context, AdhanService::class.java).apply {
                action = ACTION_PLAY
                putExtra(EXTRA_PRAYER, prayer.key)
                putExtra(EXTRA_TIME, atMillis)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // Background start refused (Android 12+): fall back to a normal alert.
                NotificationHelper.showAlert(context, prayer, atMillis)
            }
        }
    }

    private var player: MediaPlayer? = null
    private var prayer: Prayer = Prayer.FAJR
    private var atMillis: Long = 0L
    private var wakeLock: PowerManager.WakeLock? = null
    private var focusRequest: AudioFocusRequest? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || intent.action == ACTION_STOP) {
            stopPlayback()
            return START_NOT_STICKY
        }
        Prefs.init(this)
        prayer = Prayer.fromKey(intent.getStringExtra(EXTRA_PRAYER)) ?: Prayer.FAJR
        atMillis = intent.getLongExtra(EXTRA_TIME, System.currentTimeMillis())

        startForeground(NOTIFICATION_ID, NotificationHelper.buildPlayback(this, prayer, atMillis))
        play()
        return START_NOT_STICKY
    }

    /**
     * Plays on the alarm stream at the channel's maximum volume, holding audio
     * focus, so the call is heard even when media volume is low or the phone is
     * on silent. The alarm stream is the one a clock alarm uses; the user asked
     * for exactly that behaviour.
     */
    private fun play() {
        val sound = Prefs.adhanSound
        val source: Uri? = when (sound) {
            AdhanSound.None -> null
            is AdhanSound.Bundled -> Uri.parse("android.resource://$packageName/" + AdhanSound.resId(sound.id))
            is AdhanSound.DeviceFile -> Uri.parse(sound.uri)
        }
        if (source == null) {
            stopPlayback()
            return
        }
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mawaqiti:adhan").apply {
                setReferenceCounted(false)
                acquire(10 * 60 * 1000L)
            }
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audio?.let {
                try {
                    it.setStreamVolume(AudioManager.STREAM_ALARM, it.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
                } catch (e: SecurityException) {
                    // Do Not Disturb can refuse the change; playback still starts.
                }
                requestFocus(it)
            }
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(this@AdhanService, source)
                setOnCompletionListener { stopPlayback() }
                setOnErrorListener { _, _, _ ->
                    stopPlayback()
                    playFallback()
                    true
                }
                prepare()
                start()
            }
        } catch (e: Exception) {
            stopPlayback()
            if (source.toString().startsWith("content:")) playFallback()
        }
    }

    /** The picked file is gone or unreadable: play the bundled adhan instead. */
    private fun playFallback() {
        try {
            val fallback = Uri.parse("android.resource://$packageName/" + AdhanSound.resId(1))
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(this@AdhanService, fallback)
                setOnCompletionListener { stopPlayback() }
                prepare()
                start()
            }
        } catch (e: Exception) {
            // Even the bundled sound would not play: never leave the user in silence.
            alertInsteadOfSound()
            stopPlayback()
        }
    }

    /** Sound is impossible (no audio route, revoked permission, dead media): alarm loudly. */
    private fun alertInsteadOfSound() {
        try {
            NotificationHelper.showAlert(this, prayer, atMillis, silent = false, vibrateOnly = true)
        } catch (e: Exception) {
            // Nothing else can be done; the foreground notification is still showing.
        }
    }

    private fun requestFocus(audio: AudioManager) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attributes)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener { }
                    .build()
                focusRequest = request
                audio.requestAudioFocus(request)
            } else {
                @Suppress("DEPRECATION")
                audio.requestAudioFocus(null, AudioManager.STREAM_ALARM, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            }
        } catch (e: Exception) {
            // Focus is a courtesy; playback proceeds regardless.
        }
    }

    private fun abandonFocus() {
        try {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { audio.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                audio.abandonAudioFocus(null)
            }
        } catch (e: Exception) {
            // Nothing to release.
        }
        focusRequest = null
    }

    private fun stopPlayback() {
        abandonFocus()
        try {
            player?.stop()
        } catch (e: Exception) {
            // Already stopped.
        }
        player?.release()
        player = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        abandonFocus()
        player?.release()
        player = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }
}
