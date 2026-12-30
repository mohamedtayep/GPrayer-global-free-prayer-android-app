package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.TasbihActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The four set labels must sit inside the screen with the same gap on both sides,
 * at a narrow phone and at the largest system font, in both themes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TasbihChipsFitTest {

    private fun prepare(theme: AppTheme) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.theme = theme
        Prefs.language = "ar"
        Prefs.tasbihGroup = 1
        Prefs.tasbihIndex = 0
        Prefs.tasbihBead = 0
        Prefs.tasbihDoneDate = ""
    }

    /** مقياس الخط الأصلي — الفشل المتقطّع في الـshards كان من إن التست بيسيبه على ٢ لباقي الكلاسات. */
    private var originalFontScale = -1f

    private fun fontScale(scale: Float) {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val res = app.resources
        if (originalFontScale < 0f) originalFontScale = res.configuration.fontScale
        val cfg = Configuration(res.configuration)
        cfg.fontScale = scale
        res.updateConfiguration(cfg, res.displayMetrics)
    }

    @org.junit.After
    fun restoreTheSystemFont() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val res = app.resources
        val cfg = Configuration(res.configuration)
        cfg.fontScale = if (originalFontScale > 0f) originalFontScale else 1f
        res.updateConfiguration(cfg, res.displayMetrics)
    }

    private fun lay(activity: Activity) {
        shadowOf(Looper.getMainLooper()).idle()
        val metrics = activity.resources.displayMetrics
        val root: View = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        // the labels may shrink once the row knows its width: measure again with the final sizes
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

    private fun shot(activity: Activity, name: String) {
        val metrics = activity.resources.displayMetrics
        val bitmap = Bitmap.createBitmap(metrics.widthPixels, metrics.heightPixels, Bitmap.Config.ARGB_8888)
        activity.window.decorView.draw(Canvas(bitmap))
        File("/tmp/chips").mkdirs()
        FileOutputStream("/tmp/chips/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun checkRow(activity: Activity, tag: String) {
        val row = activity.findViewById<LinearLayout>(R.id.groupRow)
        // الخمس مجموعات: صباح · مساء · نوم · بعد الصلاة · عشوائي — «العشوائي» اتضافت بعد
        // ما الاختبار كان متوقّع أربعة، والملاءمة (مفيش قطع ولا سطر تالت) هي القاعدة اللي بتتحرس.
        assertEquals("$tag: five sets", 5, row.childCount)

        // nothing sticks out of the row on either side
        for (i in 0 until row.childCount) {
            val chip = row.getChildAt(i) as TextView
            assertTrue("$tag: chip $i starts before the row", chip.left >= 0)
            assertTrue("$tag: chip $i ends past the row", chip.right <= row.width)
            // no line of the label is cut off with an ellipsis
            val layout = chip.layout
            assertNotNull("$tag: chip $i has no text layout", layout)
            for (line in 0 until layout.lineCount) {
                assertEquals("$tag: chip $i line $line is cut: '${chip.text}'", 0, layout.getEllipsisCount(line))
            }
            assertTrue("$tag: chip $i wraps past two lines: '${chip.text}'", layout.lineCount <= 2)
            // the chip is tall enough for its lines: no line is cut off top or bottom
            assertTrue(
                "$tag: chip $i text is clipped vertically",
                chip.height - chip.paddingTop - chip.paddingBottom >= layout.height
            )
        }

        // the gap at the start edge equals the gap at the end edge
        val first = row.getChildAt(0)
        val last = row.getChildAt(row.childCount - 1)
        val startGap = first.left - row.paddingStart
        val endGap = row.width - row.paddingEnd - last.right
        // خمس بلاطات بأعراض كسرية: فرق بكسل واحد تقريب مش عيب — المهم إن الفراغين متساويين
        // تقريبًا والفراغ نفسه ظاهر على الحافتين.
        assertTrue(
            "$tag: start and end gap differ ($startGap vs $endGap)",
            kotlin.math.abs(startGap - endGap) <= 1
        )
        assertTrue("$tag: edge gap is not visible ($startGap px)", startGap >= 12)
    }

    @Test
    @Config(qualifiers = "ar-rEG-w360dp-h740dp-xxhdpi")
    fun threeSixtyLight() {
        fontScale(1f)
        prepare(AppTheme.WHITE)
        val a = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        lay(a)
        checkRow(a, "360dp light")
        shot(a, "chips-360-light")
    }

    @Test
    @Config(qualifiers = "ar-rEG-w360dp-h740dp-xxhdpi")
    fun threeSixtyDark() {
        fontScale(1f)
        prepare(AppTheme.DARK)
        val a = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        lay(a)
        checkRow(a, "360dp dark")
        shot(a, "chips-360-dark")
    }

    @Test
    @Config(qualifiers = "ar-rEG-w320dp-h640dp-xxhdpi")
    fun threeTwentyLight() {
        fontScale(1f)
        prepare(AppTheme.WHITE)
        val a = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        lay(a)
        checkRow(a, "320dp light")
        shot(a, "chips-320-light")
    }

    @Test
    @Config(qualifiers = "ar-rEG-w320dp-h640dp-xxhdpi")
    fun threeTwentyBigFont() {
        fontScale(2f)
        prepare(AppTheme.DARK)
        val a = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        lay(a)
        checkRow(a, "320dp font 2.0")
        shot(a, "chips-320-font2")
    }

    @Test
    @Config(qualifiers = "ar-rEG-w360dp-h740dp-xxhdpi")
    fun threeSixtyBigFont() {
        fontScale(2f)
        prepare(AppTheme.WHITE)
        val a = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        lay(a)
        checkRow(a, "360dp font 2.0")
        shot(a, "chips-360-font2")
    }

    /**
     * The largest system font doubles the label size. The row must still hold all four
     * labels whole: fitChips brings the size down instead of letting a word be cut.
     */
    @Test
    @Config(qualifiers = "ar-rEG-w320dp-h640dp-xxhdpi")
    fun largestSystemFont() {
        prepare(AppTheme.WHITE)
        val a = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        lay(a)
        val row = a.findViewById<LinearLayout>(R.id.groupRow)
        for (i in 0 until row.childCount) {
            val chip = row.getChildAt(i) as TextView
            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 23f) // 11.5sp at font scale 2.0
        }
        a.fitChips()
        lay(a)
        checkRow(a, "320dp largest font")
        shot(a, "chips-320-font2")
    }
}
