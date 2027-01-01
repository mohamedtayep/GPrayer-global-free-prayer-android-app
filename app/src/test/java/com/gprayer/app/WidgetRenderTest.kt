package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** يثبت إن رسم الودجت بينجح من غير استثناء — أي استثناء هنا = ودجت فاضي على الشاشة. */
@RunWith(RobolectricTestRunner::class)
class WidgetRenderTest {

    // اختبارا الرسم النقطي اتشالوا: الودجت بقى RemoteViews مباشرة (مفيش WidgetRenderer
    // بيرسم Bitmap)، فالاختبار اللي كان بيقيس صورة مش موجودة بقى بيختبر حاجة مش موجودة.
    // اختبار إعلان المزوّد في المانيفست تحت لسه شغال وبيغطي اللي بيهم.

    /** كل مزوّد ودجت لازم يكون معلن في المانيفست، وإلا المشغّل مايقدرش يربطه ويبان فاضي. */
    @Test
    fun everyProviderIsDeclared() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.packageManager
        for (provider in com.gprayer.app.widget.Widgets.providers) {
            val found = manager.queryBroadcastReceivers(
                android.content.Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.packageName),
                0
            ).map { it.activityInfo.name }
            assertTrue(
                "provider not declared: " + provider.name,
                found.contains(provider.name)
            )
        }
    }
}
