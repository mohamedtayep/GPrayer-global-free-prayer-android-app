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

    @Test
    fun widgetRendersWithoutThrowing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.city = "القاهرة"
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        val rendered = com.gprayer.app.widget.WidgetRenderer.renderWithAnchor(
            context, 250, 110, forceStyle = "geometric"
        )
        assertTrue(rendered.bitmap.width > 0 && rendered.bitmap.height > 0)
    }

    @Test
    fun widgetRendersWithNoCity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.city = ""
        val rendered = com.gprayer.app.widget.WidgetRenderer.renderWithAnchor(
            context, 250, 110, forceStyle = "geometric"
        )
        assertTrue(rendered.bitmap.width > 0)
    }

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
