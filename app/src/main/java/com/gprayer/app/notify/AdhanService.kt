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
import com.gprayer.app.core.RecentLog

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

        /**
         * SPEC: day 1 — Android 12+ refuses a foreground-service start from the background.
         * Checked by type name so the class is never loaded on older devices.
         */
        internal fun isForegroundStartRefused(e: Throwable): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is android.app.ForegroundServiceStartNotAllowedException

        /** The adhan must be heard even when the service is refused: record why, then alert loudly. */
        internal fun fallbackToAlert(context: Context, prayer: Prayer, atMillis: Long, reason: String) {
            try {
                RecentLog.push(
                    context,
                    RecentLog.Entry(RecentLog.KIND_ALARM, reason, prayer.ordinal, prayer.key, reason)
                )
            } catch (e: Exception) {
                // Logging must never swallow the alert.
            }
            // بند ن (٣١ ديسمبر): الصوت بيتشغّل **دائمًا** على STREAM_ALARM من هنا مباشرة،
            // مش بس لما الإشعارات تكون مقفولة. قبل كده، لو النظام رفض تشغيل الخدمة
            // (ForegroundServiceStartNotAllowed) كنا بنرمي الحكاية على إشعار، والإشعار
            // بيسمع من قناته — ولو القناة قديمة/صامتة أو الإشعارات مقفولة، الأذان يضيع.
            // دلوقتي: المشغّل المباشر هو الأساس، والإشعار (لو مسموح) زيادة عليه.
            playDirect(context)
            if (NotificationHelper.canNotify(context)) {
                NotificationHelper.showAlert(context, prayer, atMillis)
            }
        }

        /** آخر خط دفاع: صوت الأذان على STREAM_ALARM من غير أي إشعار. */
        private var directPlayer: MediaPlayer? = null

        internal fun playDirect(context: Context) {
            try {
                directPlayer?.release()
                // عيب ٣١ ديسمبر: else كانت بتلم None وDeviceFile، فبيشغّل «إسلام صبحي
                // المختصر» حتى لو الأذان مقفول أو المستخدم مختار ملف من جهازه.
                val sound = com.gprayer.app.core.Prefs.adhanSound
                val resId: Int = when (sound) {
                    is com.gprayer.app.core.AdhanSound.None -> {
                        runCatching {
                            RecentLog.push(
                                context,
                                RecentLog.Entry(RecentLog.KIND_ALARM, "silent", 0, "adhan", "silent")
                            )
                        }
                        return
                    }
                    is com.gprayer.app.core.AdhanSound.Bundled ->
                        com.gprayer.app.core.AdhanSound.resId(sound.id)
                    is com.gprayer.app.core.AdhanSound.DeviceFile -> 0
                }
                val deviceUri = (sound as? com.gprayer.app.core.AdhanSound.DeviceFile)?.uri
                // بند محمد (٢ يناير): ملف المستخدم لو اتمسح، playDirect كان بيبلع الاستثناء
                // ويسيب الأذان صامت للأبد. بقى يرجع للمختصر المدمج — نفس بديل الخدمة.
                val source = if (resId != 0) {
                    android.net.Uri.parse("android.resource://" + context.packageName + "/" + resId)
                } else if (deviceUri != null && com.gprayer.app.core.AdhanSound.readable(context, deviceUri)) {
                    android.net.Uri.parse(deviceUri)
                } else {
                    runCatching {
                        RecentLog.push(
                            context,
                            RecentLog.Entry(RecentLog.KIND_ALARM, "device_file_missing", 0, "adhan", deviceUri ?: "")
                        )
                    }
                    android.net.Uri.parse(
                        "android.resource://" + context.packageName + "/" +
                            com.gprayer.app.core.AdhanSound.resId(2)
                    )
                }
                val player = MediaPlayer()
                player.setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                player.setDataSource(context, source)
                player.setOnCompletionListener { it.release(); if (directPlayer === it) directPlayer = null }
                player.prepare()
                player.start()
                directPlayer = player
            } catch (e: Exception) {
                // لو حتى الصوت المباشر فشل، مفيش حاجة تانية نعملها — بس نسجّل.
                runCatching {
                    RecentLog.push(context, RecentLog.Entry(RecentLog.KIND_ALARM, "play_failed", 0, "adhan", e.toString()))
                }
            }
        }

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
                // SPEC: day 1 — never leave a silent notification behind: the loud alert
                // channel carries the adhan when the service cannot start.
                val reason = if (isForegroundStartRefused(e)) "fgs_refused_start" else "start_failed"
                fallbackToAlert(context, prayer, atMillis, reason)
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

        // SPEC: day 1 — startForeground itself can be refused on Android 12+ when the app is
        // in the background. A refused start must still produce a loud alert, not silence.
        try {
            startForeground(NOTIFICATION_ID, NotificationHelper.buildPlayback(this, prayer, atMillis))
        } catch (e: Exception) {
            val reason = if (isForegroundStartRefused(e)) "fgs_refused_foreground" else "foreground_failed"
            fallbackToAlert(this, prayer, atMillis, reason)
            stopSelf()
            return START_NOT_STICKY
        }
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
        // أذان جديد بيوقف اللي شغال: قبل كده `player` كان بيتكتب عليه من غير release،
        // فلو أذان تاني بدأ (أو إقامة نادت الأذان تاني) الصوتين يشتغلوا مع بعض.
        stopPlayback()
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
                    // بند «الأذان بأعلى صوت» (١١:٥٠): بنرفع لمستوى المنبّه الأقصى **بس** لو
                    // المستوى الحالي أقل من ٧٠٪ منه. لو المستخدم واقف على مستوى أعلى،
                    // مابنلمسوش. والمستوى الأصلي بيتحفظ في Prefs كمان، فلو الخدمة اتقتلت
                    // من النظام بيرجع أول ما تشتغل تاني.
                    val max = it.getStreamMaxVolume(AudioManager.STREAM_ALARM)
                    val current = it.getStreamVolume(AudioManager.STREAM_ALARM)
                    if (savedAlarmVolume < 0) {
                        savedAlarmVolume = com.gprayer.app.core.Prefs.alarmVolumeBefore
                    }
                    if (savedAlarmVolume < 0 && current < (max * 0.7f).toInt()) {
                        savedAlarmVolume = current
                        com.gprayer.app.core.Prefs.alarmVolumeBefore = current
                        it.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
                    }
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
                    // بند ١٥: stopPlayback() بينهي الخدمة (stopSelf)، فالبديل كان بيتولد
                    // جوه خدمة بتتقفل ويموت في نفس اللحظة. بنفصل «اقفل المشغّل» عن
                    // «اقفل الخدمة»: البديل بيكمل في خدمة لسه عايشة.
                    releasePlayer()
                    // سؤال محمد (٣٠ ديسمبر): الأذان الافتراضي ملف مدمج في التطبيق
                    // (res/raw/adhan_sobhi_full.mp3). فشل قراءة ملف مدمج = التطبيق نفسه
                    // بايظ، ومفيش «بديل» حقيقي ليه؛ والأسوأ إن البديل كان بيشغّل النغمة
                    // التانية (الطويلة) لو المستخدم مختار القصيرة. البديل بقى لملف
                    // المستخدم بس: لو الملف اللي اختاره من التليفون اتمسح أو بقى غير مقروء.
                    if (isDeviceFile(source)) playFallback() else { alertInsteadOfSound(); stopPlayback() }
                    true
                }
                prepare()
                start()
            }
        } catch (e: Exception) {
            // SPEC: day 1 — a failed playback is a real failure, not a silent one.
            logPlaybackFailure("play_failed:" + (e.javaClass.simpleName ?: "?"))
            releasePlayer()
            if (isDeviceFile(source)) playFallback() else { alertInsteadOfSound(); stopPlayback() }
        }
    }

    /** ملف المستخدم من التليفون (content:/file:) — مش الملف المدمج جوه التطبيق. */
    private fun isDeviceFile(uri: android.net.Uri): Boolean =
        uri.scheme == "content" || uri.scheme == "file"

    /** The picked file is gone or unreadable: play the bundled adhan instead. */
    private fun playFallback() {
        try {
            // قرار محمد (٣٠ ديسمبر): البديل = إسلام صبحي المختصر (نفس التسجيل، أول ٣٤ ثانية)
            // — مش نغمة نظام ومش الصوت الكامل. وهو بيشتغل في حالة واحدة بس: المستخدم
            // مختار ملف من التليفون والملف اتمسح/بقى مش مقروء.
            val fallback = Uri.parse("android.resource://$packageName/" + AdhanSound.resId(2))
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
            logPlaybackFailure("fallback_failed:" + (e.javaClass.simpleName ?: "?"))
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

    /** SPEC: day 1 — the readiness screen exports this log, so every failure is recorded. */
    private fun logPlaybackFailure(reason: String) {
        try {
            RecentLog.push(this, RecentLog.Entry(RecentLog.KIND_ALARM, reason, prayer.ordinal, prayer.key, reason))
        } catch (e: Exception) {
            // Logging must never break playback.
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

    /** مستوى المنبّه اللي كان قبل الأذان — -1 يعني مفيش تغيير محتاج استرجاع. */
    private var savedAlarmVolume = -1

    private fun restoreAlarmVolume() {
        var level = savedAlarmVolume
        if (level < 0) level = com.gprayer.app.core.Prefs.alarmVolumeBefore
        if (level < 0) return
        savedAlarmVolume = -1
        com.gprayer.app.core.Prefs.alarmVolumeBefore = -1
        val audio = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, level, 0)
        } catch (e: SecurityException) {
            // Do Not Disturb can refuse the change; nothing else to do.
        }
    }

    /** يقفل المشغّل الحالي بس — الخدمة والنوتيفيكيشن بيفضلوا شغالين (بند ١٥). */
    private fun releasePlayer() {
        try {
            player?.stop()
        } catch (e: Exception) {
            // Already stopped.
        }
        player?.release()
        player = null
    }

    private fun stopPlayback() {
        abandonFocus()
        releasePlayer()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        restoreAlarmVolume()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // لو المستخدم شال التطبيق من قائمة التشغيل والأذان شغال: نرجّع الصوت زي ما كان
        restoreAlarmVolume()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        abandonFocus()
        restoreAlarmVolume()
        player?.release()
        player = null
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }
}
