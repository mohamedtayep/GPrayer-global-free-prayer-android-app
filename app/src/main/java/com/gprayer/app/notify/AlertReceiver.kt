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
            else -> playAdhan(context)
        }
        // الجدول بيسلّح نفسه: كل طلقة بتتأكد إن بكرة مسلّح كمان.
        runCatching { Alerts.arm(context) }
    }

    /** الأذان: صوته المختار، مرة واحدة، وبعد ما يخلص يقف. */
    private fun playAdhan(context: Context) {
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
        AlertPlayer.playUri(context, uri, "adhan")
    }
}
