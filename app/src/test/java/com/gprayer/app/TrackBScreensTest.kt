package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.RecitationController
import com.gprayer.app.ui.RecitationBarView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders track B's own view to a picture so it can be looked at, not just asserted.
 * The activities need their manifest entries before Robolectric can start them, so this
 * covers the recitation bar, which is a plain view the reader hosts.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrackBScreensTest {

    private fun shot(root: View, name: String, width: Int = 1080, height: Int = 900) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, width, root.measuredHeight.coerceAtLeast(1))
        val bitmap = Bitmap.createBitmap(width, root.measuredHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val out = File("/tmp/trackb-$name.png")
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(out.exists() && out.length() > 0)
    }

    @Test
    fun recitationBar_rendersInArabic() {
        val context: Context = ApplicationProvider.getApplicationContext()
        Prefs.init(context)
        val controller = RecitationController.create(context)
        val bar = RecitationBarView(context)
        bar.bind(controller)
        bar.setVerse(2, 26)
        controller.setRepeatRange(3)
        controller.setRepeatAyah(2)
        controller.setWaitForGap(true)
        controller.setSpeed(1.25f)
        shot(bar, "recitation-bar")
        controller.stop()
    }

    /** The random self test, as it opens: a draw from the whole mushaf. */
    @Test
    fun randomSelfTest_rendersInArabic() {
        val context: android.content.Context = androidx.test.core.app.ApplicationProvider.getApplicationContext()
        com.gprayer.app.core.Prefs.init(context)
        com.gprayer.app.core.Prefs.cache().edit().clear().apply()
        com.gprayer.app.core.HifzPrefs.setPlan(context, surah = 2, from = 25, to = 29)
        val intent = android.content.Intent(context, com.gprayer.app.ui.HifzTestActivity::class.java)
            .putExtra(com.gprayer.app.ui.HifzTestActivity.EXTRA_MODE, com.gprayer.app.ui.HifzTestActivity.MODE_RANDOM)
        val activity = org.robolectric.Robolectric
            .buildActivity(com.gprayer.app.ui.HifzTestActivity::class.java, intent).setup().get()
        val decor = activity.window.decorView
        decor.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2200, android.view.View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, 1080, 2200)
        val bitmap = android.graphics.Bitmap.createBitmap(1080, 2200, android.graphics.Bitmap.Config.ARGB_8888)
        decor.draw(android.graphics.Canvas(bitmap))
        val out = java.io.File("/tmp/trackb-selftest-random.png")
        java.io.FileOutputStream(out).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        org.junit.Assert.assertTrue(out.exists() && out.length() > 0)
    }

    /** The memorisation plan, including the reminder row that now sits on it. */
    @Test
    fun memorizeScreen_rendersThePlanAndItsReminder() {
        val context: android.content.Context = androidx.test.core.app.ApplicationProvider.getApplicationContext()
        com.gprayer.app.core.Prefs.init(context)
        com.gprayer.app.core.Prefs.cache().edit().clear().apply()
        com.gprayer.app.core.HifzPrefs.setPlan(context, surah = 2, from = 25, to = 29)
        com.gprayer.app.core.HifzPrefs.setDailyTarget(context, 5)
        com.gprayer.app.core.HifzPrefs.setReminderHour(context, 6)
        val activity = org.robolectric.Robolectric
            .buildActivity(com.gprayer.app.ui.MemorizationActivity::class.java).setup().get()
        val decor = activity.window.decorView
        decor.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(3200, android.view.View.MeasureSpec.EXACTLY)
        )
        decor.layout(0, 0, 1080, 3200)
        val bitmap = android.graphics.Bitmap.createBitmap(1080, 3200, android.graphics.Bitmap.Config.ARGB_8888)
        decor.draw(android.graphics.Canvas(bitmap))
        val out = java.io.File("/tmp/trackb-memorize.png")
        java.io.FileOutputStream(out).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        org.junit.Assert.assertTrue(out.exists() && out.length() > 0)
    }
}
