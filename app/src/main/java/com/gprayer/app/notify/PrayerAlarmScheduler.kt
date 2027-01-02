package com.gprayer.app.notify

import android.content.Context

/**
 * واجهة التنبيهات — بقيت شبّاك صغير على [Alerts] الجديد.
 *
 * النظام القديم (المنبّهات المتعددة، الإنقاذ، النسخ الاحتياطية، قنواته القديمة) اتشال
 * بالكامل (قرار محمد، ٢ يناير). الاسم باقي عشان كل الشاشات اللي بتنادي التسليح تفضل
 * شغالة زي ما هي، والمنطق كله في Alerts.
 */
object PrayerAlarmScheduler {

    const val ACTION_PRAYER_ALARM = Alerts.ACTION
    const val EXTRA_PRAYER = Alerts.EXTRA_PRAYER
    const val EXTRA_TIME = Alerts.EXTRA_TIME
    const val EXTRA_PRE = "pre"
    const val EXTRA_IQAMA = "iqama"
    const val EXTRA_STAGE = Alerts.EXTRA_STAGE

    /** بيسلّح تلات مراحل لكل صلاة، ويضمن إن القديم اتمسح. */
    fun reschedule(context: Context) {
        Alerts.purgeLegacy(context)
        Alerts.arm(context)
    }

    /** هل الجدول مسلّح النهارده؟ (الشاشة بتسأل عشان تسلّح لو محتاج). */
    fun isUpToDate(context: Context): Boolean {
        val armed = com.gprayer.app.core.Prefs.alertsArmedAt
        if (armed <= 0L) return false
        val day = 24L * 60L * 60L * 1000L
        return System.currentTimeMillis() - armed < day
    }

    fun plannedCount(context: Context): Int = 15

    /** اختبار التلات مراحل بمواعيد قريبة (دقيقة/دقيقتين/٣ دقايق). */
    fun scheduleSelfTest(context: Context) = Alerts.selfTest(context)
}
