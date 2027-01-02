package com.gprayer.app.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.gprayer.app.R
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs

/**
 * خدمة الأذان: صوت واحد، في المقدمة، بزر إيقاف، ومن غير أي أيقونة منبّه في شريط الحالة.
 *
 * الخدمة هي كمان اللي بتطلّق الإقامة لما تكون قريبة من الأذان (المغرب: تنبيه T-٥، أذان T،
 * إقامة T+٥). الثلاثة جوه ١٠ دقايق، وأندرويد بيهدّي المنبّهات المتقاربة في وضع Doze —
 * فبدل منبّه تالت بعد ٥ دقايق، الخدمة اللي شغالة أصلًا بتعدّ بنفسها وتطلّق الإقامة في وقتها.
 */
class AdhanForegroundService : Service() {

    companion object {
        const val ACTION_START = "com.gprayer.app.action.ADHAN_START"
        const val ACTION_STOP = "com.gprayer.app.action.ADHAN_STOP"
        const val EXTRA_PRAYER = "prayer"
        const val EXTRA_URI = "uri"
        const val EXTRA_IQAMA_MINUTES = "iqama_minutes"

        private const val CHANNEL = "alerts_v8_playing"
        private const val NOTIFICATION_ID = 8811

        fun start(context: Context, prayer: Prayer, uri: Uri, iqamaMinutes: Int) {
            val intent = Intent(context, AdhanForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PRAYER, prayer.key)
                putExtra(EXTRA_URI, uri.toString())
                putExtra(EXTRA_IQAMA_MINUTES, iqamaMinutes)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }

    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private val handler = Handler(Looper.getMainLooper())
    private var iqamaTask: Runnable? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        val key = intent?.getStringExtra(EXTRA_PRAYER)
        val prayer = Prayer.five.firstOrNull { it.key == key } ?: Prayer.FAJR
        val uri = intent?.getStringExtra(EXTRA_URI)?.let { Uri.parse(it) }
        val iqamaMinutes = intent?.getIntExtra(EXTRA_IQAMA_MINUTES, 0) ?: 0

        startInForeground(prayer)
        uri?.let { play(it) }

        // الإقامة القريبة: الخدمة بتطلّقها بنفسها بدل منبّه تالت في نافذة الـ٩ دقايق.
        iqamaTask?.let { handler.removeCallbacks(it) }
        if (iqamaMinutes > 0) {
            val task = Runnable {
                Alerts.notify(this, prayer, Alerts.STAGE_IQAMA)
                AlertPlayer.playIqama(this, Prefs.iqamaTone)
                // بعد الإقامة الخدمة مالهاش لازمة — الصوت قصير وبيشتغل من المشغّل.
                stopEverything()
            }
            iqamaTask = task
            handler.postDelayed(task, iqamaMinutes * 60_000L)
        }
        return START_NOT_STICKY
    }

    private fun startInForeground(prayer: Prayer) {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager?.getNotificationChannel(CHANNEL) == null) {
            manager?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    getString(R.string.notif_ch_playing),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        val stop = PendingIntent.getService(
            this, 2,
            Intent(this, AdhanForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(
                this, 3, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_adhan_title, getString(prayer.labelRes)))
            .setContentText(getString(R.string.notif_playing_text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .addAction(0, getString(R.string.notif_stop), stop)
            .apply { open?.let { setContentIntent(it) } }
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun play(uri: Uri) {
        stopPlayer()
        runCatching {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            focus = audio?.let { am ->
                AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .build().also { request -> am.requestAudioFocus(request) }
            }
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setDataSource(this, uri)
            mp.setOnCompletionListener {
                // الأذان خلص، بس الإقامة ممكن تكون لسه جاية — الخدمة تفضل قايمة لحد ما تطلع.
                if (iqamaTask == null) stopEverything()
            }
            mp.prepare()
            mp.start()
            player = mp
        }.onFailure { stopEverything() }
    }

    private fun stopPlayer() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching {
            val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            focus?.let { audio?.abandonAudioFocusRequest(it) }
        }
        focus = null
    }

    private fun stopEverything() {
        iqamaTask?.let { handler.removeCallbacks(it) }
        iqamaTask = null
        stopPlayer()
        AlertPlayer.stop()
        runCatching { stopForeground(true) }
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopPlayer()
        super.onDestroy()
    }
}
