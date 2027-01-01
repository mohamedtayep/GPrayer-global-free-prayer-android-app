package com.gprayer.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * مدخل اختبار للتطبيق الـdebug بس (مش موجود في نسخة الإصدار).
 *
 * ليه: اختبار التلات تنبيهات على الإيمولاتور كان بيحتاج يعدّي شاشات الترحيب ويدوس على
 * «الإعدادات» و«اختبار التلات تنبيهات» — وكل خطوة من دول بتكلف uiautomator dump بطيء،
 * فالجولة كانت بتخلص وقتها قبل ما توصل للزرار. المدخل ده بيسجّل نفس الاختبار بالظبط
 * من أمر واحد: `adb shell am broadcast -a com.gprayer.app.action.SELF_TEST`.
 *
 * مش بيعمل أي حاجة غير إنه يجدول نفس التلات منبّهات الحقيقية عبر نفس الكود.
 */
class SelfTestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SELF_TEST) return
        PrayerAlarmScheduler.scheduleSelfTest(context)
    }

    companion object {
        const val ACTION_SELF_TEST = "com.gprayer.app.action.SELF_TEST"
    }
}
