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

    /** «قد قامت الصلاة» — نفس الملف اللي قناة الإقامة كانت بتشغّله. */
    fun playIqama(context: Context, tone: String) {
        val uri = NotificationHelper.iqamaSoundUri(context, tone) ?: return
        play(context, uri, "iqama")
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
