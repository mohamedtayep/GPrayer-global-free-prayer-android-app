package com.gprayer.app.notify

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import com.gprayer.app.R
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.RecentLog

/**
 * مشغّل واحد لكل تنبيهات التطبيق (بند محمد، ١ يناير): «قناة الإشعار صامتة والصوت من المشغّل،
 * ومفيش صوتين مع بعض».
 *
 * الأذان ليه AdhanService (خدمة في المقدمة بزر إيقاف)، أما التنبيه المسبق والإقامة فمش
 * محتاجين خدمة: مقطع قصير بيتشغّل مرة واحدة على STREAM_ALARM وبعدين بيتقفل.
 * كل نداء بيلغي اللي قبله، فمستحيل يطلع صوتين مع بعض.
 */
object AlertPlayer {

    private var player: MediaPlayer? = null

    /**
     * وضع الصلاة المختار (بند محمد، ٢ يناير): «صامت» معناه مفيش صوت **ولا اهتزاز**،
     * و«اهتزاز» معناه اهتزاز بس. قبل كده التنبيه المسبق والإقامة ما كانوش بيقروا الوضع
     * خالص، فالصلاة الصامتة كانت بتطلع صوت.
     */
    fun soundAllowed(context: Context, prayer: Prayer): Boolean =
        com.gprayer.app.core.Prefs.prayerMode(prayer) == com.gprayer.app.core.PrayerMode.ADHAN

    /** في وضع «اهتزاز» بس: نمط اهتزاز قصير زي المنبّه. */
    fun vibrateIfAsked(context: Context, prayer: Prayer) {
        // عيب مهم (مراجعة 3.0.66، بند ٣): الوضع «اهتزاز» كان بيهزّ حتى لو المستخدم قافل
        // مفتاح الاهتزاز من الضبط — المفتاح ده بوابة على الوضعين، مش على الأذان بس.
        if (!com.gprayer.app.core.Prefs.vibrate) return
        if (com.gprayer.app.core.Prefs.prayerMode(prayer) != com.gprayer.app.core.PrayerMode.VIBRATE) return
        runCatching {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
                ?: return
            if (!vibrator.hasVibrator()) return
            vibrator.vibrate(
                android.os.VibrationEffect.createWaveform(longArrayOf(0, 700, 350, 700, 350, 700), -1)
            )
        }
    }

    /** مقطع «اقتربت صلاة …» الخاص بالصلاة. */
    fun playPreAlert(context: Context, prayer: Prayer) {
        val res = when (prayer.key) {
            Prayer.FAJR.key -> R.raw.pre_adhan_fajr
            Prayer.DHUHR.key -> R.raw.pre_adhan_dhuhr
            Prayer.ASR.key -> R.raw.pre_adhan_asr
            Prayer.MAGHRIB.key -> R.raw.pre_adhan_maghrib
            Prayer.ISHA.key -> R.raw.pre_adhan_isha
            else -> return
        }
        play(context, Uri.parse("android.resource://" + context.packageName + "/" + res), "pre_alert")
    }

    /** «قد قامت الصلاة» — ملف الإقامة اللي التطبيق شايله. */
    fun playIqama(context: Context, tone: String) {
        if (tone == "none") return
        play(
            context,
            Uri.parse("android.resource://" + context.packageName + "/" + R.raw.iqama_call),
            "iqama"
        )
    }

    /** تشغيل أي صوت بالأوري — بيستخدمه الأذان في النظام الجديد. */
    fun playUri(context: Context, uri: Uri, tag: String) {
        play(context, uri, tag)
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
    }

    private fun play(context: Context, uri: Uri, tag: String) {
        stop()
        runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setDataSource(context, uri)
            mp.setOnCompletionListener { stop() }
            mp.setOnErrorListener { _, _, _ -> stop(); true }
            mp.prepare()
            mp.start()
            // أثر للاختبار (بند محمد ١ يناير): الملف اللي اشتغل فعلاً ووقته.
            android.util.Log.i("GPrayerAlerts", "sound tag=" + tag + " uri=" + uri +
                " durationMs=" + mp.duration + " now=" + System.currentTimeMillis())
            player = mp
            RecentLog.push(
                context,
                RecentLog.Entry(RecentLog.KIND_ALARM, tag, System.currentTimeMillis().toInt(), tag, "played")
            )
        }
    }
}
