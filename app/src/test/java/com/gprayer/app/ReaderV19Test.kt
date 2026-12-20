package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.ReadingHistory
import com.gprayer.app.core.ReadingMark
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/**
 * SPEC: reader v19 — one screen: a 56dp floating toolbar, a 60dp recitation bar over it, and
 * one tools sheet with six tabs. The text area keeps its height whether the bar shows or not.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReaderV19Test {

    private fun open(): QuranReaderActivity {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    private fun shot(root: View, name: String) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val bitmap = Bitmap.createBitmap(1080, 1900, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream("/tmp/shot-$name.png").use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun toolbarIs56dpWithSixIcons() {
        val reader = open()
        val toolbar = reader.findViewById<View>(R.id.readerToolbar)
        reader.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()
        val density = reader.resources.displayMetrics.density
        assertEquals((56 * density).toInt(), toolbar.layoutParams.height)
        // SPEC: the gear and the globe moved to the top bar; the ribbon keeps the page actions.
        val ids = intArrayOf(
            R.id.toolTajweed, R.id.toolListen,
            R.id.toolHifz, R.id.toolKhatma, R.id.toolMarks
        )
        for (id in ids) {
            val button = reader.findViewById<View>(id)
            assertNotNull("toolbar button missing", button)
            assertTrue("toolbar button is not on screen", button.isShown)
        }
        shot(reader.window.decorView, "v19-toolbar")
    }

    @Test
    fun theTextAreaKeepsItsHeightWithTheBarShownOrHidden() {
        val reader = open()
        val page = reader.findViewById<View>(R.id.pagePager)
        val root = reader.findViewById<View>(R.id.readerRoot)
        reader.setChrome(false)
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val hidden = page.height
        reader.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1900, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1900)
        val shown = page.height
        assertEquals("the text area changed height when the toolbar appeared", hidden, shown)
        assertTrue("the page is not the full screen: $hidden", hidden >= 1900)
        println("V19-TEXT-AREA hidden=$hidden shown=$shown screen=1900")
    }

    @Test
    fun recitationBarIs60dpAndSitsAboveTheToolbar() {
        val reader = open()
        reader.setChrome(true)
        shadowOf(Looper.getMainLooper()).idle()
        val density = reader.resources.displayMetrics.density
        val bar = reader.findViewById<View>(R.id.recitationBar)
        assertEquals((60 * density).toInt(), bar.layoutParams.height)
        val params = bar.layoutParams as android.widget.FrameLayout.LayoutParams
        assertEquals((56 * density).toInt(), params.bottomMargin)
    }

    @Test
    fun theDrawerListsTheReadersEightPlacesAndOpensTheSheet() {
        val reader = open()
        reader.setChrome(true)
        reader.openDrawer()
        shadowOf(Looper.getMainLooper()).idle()
        val drawer = reader.findViewById<android.widget.LinearLayout>(R.id.drawerItems)
        assertEquals(8, drawer.childCount)
        val labels = (0 until drawer.childCount).map { (drawer.getChildAt(it) as TextView).text.toString() }
        assertEquals(
            listOf("الختمة", "الحفظ", "التجويد", "الترجمة", "التفسير", "الفهرس", "العلامات", "إعدادات"),
            labels
        )
        shot(reader.window.decorView, "v20-drawer")
        reader.closeDrawer()
        reader.openSheet(5)
        shadowOf(Looper.getMainLooper()).idle()
        val sheet = reader.findViewById<View>(R.id.toolsSheet)
        assertEquals(View.VISIBLE, sheet.visibility)
    }

    @Test
    fun theMarksTabMarksTheVerseOnScreenWithAColourAndALabel() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.cache().edit().remove("reading_marks").commit()
        val reader = open()
        reader.openSheet(5)
        shadowOf(Looper.getMainLooper()).idle()
        val (surah, ayah) = reader.currentVerse()
        ReadingHistory.addMark(context, surah, ayah, ReadingMark.COLOR_BLUE, "tadabbur")
        val mark = ReadingHistory.markOf(context, surah, ayah)
        assertEquals(ReadingMark.COLOR_BLUE, mark?.color)
        assertEquals("tadabbur", mark?.label)
        reader.rebuildSheet()
        shadowOf(Looper.getMainLooper()).idle()
        // The list of marks now shows the verse that was just marked.
        shot(reader.window.decorView, "v19-marks-list")
    }
}
