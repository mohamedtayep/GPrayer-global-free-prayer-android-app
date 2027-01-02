package com.gprayer.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gprayer.app.core.Prayer

/**
 * الطلقة الجديدة: بتنفّذ المرحلة اللي جت، وبتعيد تسليح الجدول لبكرة.
 *
 * المراحل: pre (مقطع الصلاة نفسها) · adhan (صوته المختار) · iqama («قد قامت الصلاة»).
 * الصوت من المشغّل والقنوات صامتة، فمستحيل يطلع صوتين مع بعض.
 */
class AlertReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(Alerts.EXTRA_PRAYER) ?: return
        val stage = intent.getStringExtra(Alerts.EXTRA_STAGE) ?: return
        if (stage == "stop") {
            AlertPlayer.stop()
            return
        }
        val prayer = Prayer.five.firstOrNull { it.key == key } ?: return

        Alerts.notify(context, prayer, stage)
        when (stage) {
            Alerts.STAGE_PRE -> AlertPlayer.playPreAlert(context, prayer)
            Alerts.STAGE_IQAMA -> AlertPlayer.playIqama(context, com.gprayer.app.core.Prefs.iqamaTone)
            else -> playAdhan(context, prayer)
        }
        // الجدول بيسلّح نفسه: كل طلقة بتتأكد إن بكرة مسلّح كمان.
        runCatching { Alerts.arm(context) }
    }

    /**
     * الأذان: صوته المختار من خدمة في المقدمة، ومعاه مدة الإقامة لو كانت قريبة —
     * الخدمة بتطلّقها بنفسها بدل منبّه تالت جوه نافذة الـ٩ دقايق.
     */
    private fun playAdhan(context: Context, prayer: Prayer) {
        val sound = com.gprayer.app.core.Prefs.adhanSound
        val uri = when (sound) {
            is com.gprayer.app.core.AdhanSound.Bundled -> android.net.Uri.parse(
                "android.resource://" + context.packageName + "/" +
                    com.gprayer.app.core.AdhanSound.resId(sound.id)
            )
            is com.gprayer.app.core.AdhanSound.DeviceFile ->
                android.net.Uri.parse(sound.uri)
            else -> null
        } ?: return
        val iqamaMinutes = com.gprayer.app.core.Prefs.iqamaFor(prayer.ordinal)
        AdhanForegroundService.start(
            context, prayer, uri,
            if (iqamaMinutes in 1..10) iqamaMinutes else 0
        )
    }
}
