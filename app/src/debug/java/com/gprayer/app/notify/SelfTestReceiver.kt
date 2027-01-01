package com.gprayer.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gprayer.app.core.AdhanSound
import com.gprayer.app.core.Prefs

/**
 * مدخل اختبار للتطبيق الـdebug بس (مش موجود في نسخة الإصدار).
 *
 * ليه: اختبار التلات تنبيهات على الإيمولاتور كان بيحتاج يعدّي شاشات الترحيب ويدوس على
 * «الإعدادات» و«اختبار التلات تنبيهات» — وكل خطوة من دول بتكلف uiautomator dump بطيء،
 * فالجولة كانت بتخلص وقتها قبل ما توصل للزرار. المدخل ده بيسجّل نفس الاختبار بالظبط
 * من أمر واحد، وكمان بيغيّر صوت الأذان عشان الاختبار يتأكد إن التغيير بيسري من غير
 * إعادة تثبيت:
 *
 *   adb shell am broadcast -a com.gprayer.app.action.SELF_TEST
 *   adb shell am broadcast -a com.gprayer.app.action.SET_ADHAN_SOUND --ei value 2
 *
 * مش بيعمل أي حاجة غير إنه يجدول نفس التلات منبّهات الحقيقية ويغيّر نفس الإعداد.
 */
class SelfTestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        when (intent.action) {
            ACTION_SELF_TEST -> PrayerAlarmScheduler.scheduleSelfTest(context)
            // الجولة على الإيمولاتور كانت بتاكل مهلة الـ١٥ دقيقة كاملة في شاشات الترحيب:
            // كل uiautomator dump بيستنى «استقرار» الواجهة ~١٠ ثواني (والعدّاد بيرسم كل
            // ثانية، فالواجهة مابتستقرش). المدخل ده بيخلّص أول تشغيل فورًا.
            ACTION_SKIP_ONBOARDING -> {
                Prefs.onboarded = true
                Prefs.firstRunDone = true
                Prefs.onboardingStep = 99
            }
            ACTION_SET_ADHAN_SOUND -> {
                val id = intent.getIntExtra("value", 1)
                Prefs.adhanSound = AdhanSound.Bundled(id)
            }
        }
    }

    companion object {
        const val ACTION_SELF_TEST = "com.gprayer.app.action.SELF_TEST"
        const val ACTION_SET_ADHAN_SOUND = "com.gprayer.app.action.SET_ADHAN_SOUND"
        const val ACTION_SKIP_ONBOARDING = "com.gprayer.app.action.SKIP_ONBOARDING"
    }
}
