package com.gprayer.app.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.gprayer.app.R
import com.gprayer.app.ui.MainActivity

/**
 * قرار محمد (٢٩ ديسمبر): التلاوة تفضل شغالة في الخلفية — الشاشة تتقفل أو المستخدم يخرج من
 * التطبيق، والصوت مكمّل لحد ما هو يوقفه.
 *
 * الخدمة دي هي اللي بتخلي ده ممكن: foreground service من نوع mediaPlayback، بإشعار فيه
 * اسم السورة وزرارين (السورة التالية / إيقاف)، وMediaSession عشان أزرار القفل والشاشة
 * الذكية تشتغل. الصوت نفسه لسه في [RecitationController] (النسخة المشتركة)، والخدمة بتقرأ
 * حالتها وبتنفّذ الأوامر عليها — مش بتعمل MediaPlayer تاني.
 */
class RecitationService : Service() {

    companion object {
        const val ACTION_START = "com.gprayer.app.action.RECITATION_START"
        const val ACTION_STOP = "com.gprayer.app.action.RECITATION_STOP"
        const val ACTION_NEXT = "com.gprayer.app.action.RECITATION_NEXT"

        /** بند ٥٢: إيقاف/متابعة من الإشعار ومن شاشة القفل. */
        const val ACTION_TOGGLE = "com.gprayer.app.action.RECITATION_TOGGLE"
        private const val NOTIFICATION_ID = 43
        private const val CHANNEL = "recitation_playback"

        /** يبدأ الخدمة في المقدمة، أو يحدّث الإشعار لو شغالة أصلاً. */
        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, RecitationService::class.java).setAction(ACTION_START)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
                else context.startService(intent)
            }
        }

        /** يقفل الخدمة والإشعار (لما التلاوة تقف). */
        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, RecitationService::class.java)) }
        }
    }

    private var session: MediaSession? = null
    private var running = false
    private var shownKey: String? = null

    /**
     * بند ٥٢: الإشعار كان بيتعمل مرة واحدة عند البدء وبس، فاسم الآية يفضل على أول آية
     * والسورة كلها شغالة. الـlistener ده بيخلّي الإشعار يتبع حالة التلاوة.
     */
    private val listener = object : RecitationController.Listener {
        override fun onState(state: RecitationState) = refresh()
        override fun onRangeFinished() = refresh()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                RecitationController.shared(this).stop()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_NEXT -> nextSurah()
            ACTION_TOGGLE -> {
                val controller = RecitationController.shared(this)
                if (controller.state.playing) controller.pause() else controller.resume()
            }
        }
        running = true
        // startForeground نفسه ممكن يترفض على أندرويد ١٢+ لو التطبيق في الخلفية؛ بنلفّه
        // بحماية عشان الخدمة ما تقعش في نص التلاوة.
        ensureSession()
        runCatching { startForeground(NOTIFICATION_ID, buildNotification()) }
        runCatching { RecitationController.shared(this).addListener(listener) }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        runCatching { RecitationController.shared(this).removeListener(listener) }
        runCatching { session?.isActive = false; session?.release() }
        session = null
        super.onDestroy()
    }

    private fun nextSurah() {
        val controller = RecitationController.shared(this)
        val current = controller.state.surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        val next = (current + 1).coerceAtMost(QuranMeta.SURAH_COUNT)
        controller.play(next, 1, QuranMeta.ayahCounts[next - 1])
        shownKey = null
        runCatching { startForeground(NOTIFICATION_ID, buildNotification()) }
    }

    private fun ensureSession() {
        if (session != null) return
        val made = MediaSession(this, "GPrayer")
        made.setCallback(object : MediaSession.Callback() {
            override fun onStop() {
                RecitationController.shared(this@RecitationService).stop()
                stopSelf()
            }
            override fun onSkipToNext() = nextSurah()

            // بند ٥٢: أزرار شاشة القفل كانت بتوصل لـonPlay/onStop بس — الإيقاف المؤقت
            // (ACTION_PAUSE) كان معلن في الـMediaSession ومفيش له تنفيذ، فماكانش بيعمل حاجة.
            override fun onPause() {
                RecitationController.shared(this@RecitationService).pause()
            }

            override fun onPlay() {
                val controller = RecitationController.shared(this@RecitationService)
                val state = controller.state
                if (state.playing) return
                if (state.surah > 0 && state.ayah > 0 && !state.idle) {
                    controller.resume()
                } else if (state.surah > 0 && state.ayah > 0) {
                    controller.play(
                        state.surah, state.ayah, QuranMeta.ayahCounts[state.surah - 1]
                    )
                }
            }
        })
        made.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_STOP or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_PAUSE
                )
                .setState(PlaybackState.STATE_PLAYING, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build()
        )
        made.isActive = true
        session = made
    }

    /** يعيد نشر الإشعار ويزامن الـMediaSession مع حالة التلاوة — بس لما الحالة تتغيّر فعلًا. */
    private fun refresh() {
        if (!running) return
        val controller = RecitationController.shared(this)
        val state = controller.state
        val key = state.surah.toString() + ":" + state.ayah + ":" + state.playing
        if (key == shownKey) return
        shownKey = key
        runCatching {
            getSystemService(NotificationManager::class.java)
                ?.notify(NOTIFICATION_ID, buildNotification())
        }
        updateSession(state)
    }

    private fun updateSession(state: RecitationState) {
        val made = session ?: return
        val controller = RecitationController.shared(this)
        runCatching {
            made.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                            PlaybackState.ACTION_SKIP_TO_NEXT
                    )
                    .setState(
                        if (state.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                        controller.positionMs(),
                        1f
                    )
                    .build()
            )
        }
    }

    private fun buildNotification(): Notification {
        val localized = LocaleHelper.localized(this)
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            manager.getNotificationChannel(CHANNEL) == null
        ) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    localized.getString(R.string.mushaf_section_recite),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }
        val controller = RecitationController.shared(this)
        val state = controller.state
        val surah = state.surah.coerceIn(1, QuranMeta.SURAH_COUNT)
        val title = localized.getString(
            R.string.recitation_playing,
            QuranMeta.name(surah),
            Digits.of(state.ayah.coerceAtLeast(1).toString())
        )
        val reciter = runCatching {
            QuranAudio.reciter(this, Prefs.quranReciter)?.arabic
        }.getOrNull()
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), flags
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, RecitationService::class.java).setAction(ACTION_STOP), flags
        )
        val nextIntent = PendingIntent.getService(
            this, 2,
            Intent(this, RecitationService::class.java).setAction(ACTION_NEXT), flags
        )
        val toggleIntent = PendingIntent.getService(
            this, 3,
            Intent(this, RecitationService::class.java).setAction(ACTION_TOGGLE), flags
        )
        val toggleLabel = localized.getString(
            if (state.playing) R.string.rec_pause_desc else R.string.reader_action_play
        )
        val icon = android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_notification)
        fun action(label: String, intent: PendingIntent): Notification.Action =
            Notification.Action.Builder(icon, label, intent).build()
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(reciter ?: localized.getString(R.string.mushaf_section_recite))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(action(toggleLabel, toggleIntent))
            .addAction(action(localized.getString(R.string.recitation_next), nextIntent))
            .addAction(action(localized.getString(R.string.recitation_stop), stopIntent))
        session?.let {
            builder.setStyle(
                Notification.MediaStyle()
                    .setMediaSession(it.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }
        return builder.build()
    }
}
