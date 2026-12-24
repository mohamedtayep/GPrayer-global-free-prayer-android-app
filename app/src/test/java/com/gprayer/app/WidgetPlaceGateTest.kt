package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * «وقت صلاة غلط قبل أول فتح أسوأ من إنه يبان فاضي» (بلاغ محمد على ١١٧):
 * الودجت مايحسبش وقت إلا لما المكان والمنطقة يبقوا محفوظين ومتطابقين.
 */
@RunWith(RobolectricTestRunner::class)
class WidgetPlaceGateTest {

    private fun fresh(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("gprayer_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        Prefs.init(context)
        return context
    }

    @Test
    fun freshInstallRendersNothing() {
        val context = fresh()
        assertFalse("تركيب نضيف: مفيش وقت", com.gprayer.app.widget.Widgets.canRenderTimes(context))
    }

    /** إعدادات مستعادة من نسخة قديمة: مكان محفوظ من غير منطقة — مايتحسبش جاهز. */
    @Test
    fun restoredPlaceWithoutZoneRendersNothing() {
        val context = fresh()
        Prefs.city = "القاهرة"
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.cityManual = true
        Prefs.placeZone = ""
        assertFalse("مكان بلا منطقة: مفيش وقت", com.gprayer.app.widget.Widgets.canRenderTimes(context))
    }

    @Test
    fun placeWithZoneRenders() {
        val context = fresh()
        Prefs.city = "القاهرة"
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.cityManual = true
        Prefs.rememberPlaceZone()
        assertTrue("مكان + منطقة: الوقت يتحسب", com.gprayer.app.widget.Widgets.canRenderTimes(context))
    }

    @Test
    fun zoneThatDisagreesWithPlaceRendersNothing() {
        val context = fresh()
        Prefs.city = "القاهرة"
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.cityManual = true
        Prefs.placeZone = "America/Los_Angeles"
        assertFalse("منطقة مختلفة عن المكان: مفيش وقت", com.gprayer.app.widget.Widgets.canRenderTimes(context))
    }
}
