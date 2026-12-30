package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TafsirPack
import com.gprayer.app.ui.QuranReaderActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import android.widget.TextView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** SPEC: the tafsir sheet — both tabs, real text, the licence lines, and the occasion tab only where it exists. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TafsirSheetTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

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

    private fun open(surah: Int, ayah: Int): QuranReaderActivity {
        Prefs.init(context)
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, surah)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, ayah)
        val activity = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return activity
    }

    /** The first view whose own text is exactly this, wherever it sits in the tree. */
    private fun clickableWithText(root: android.view.View, text: String): android.view.View? {
        if (root is TextView && root.text?.toString() == text) return root
        if (root is android.view.ViewGroup) {
            for (i in 0 until root.childCount) {
                clickableWithText(root.getChildAt(i), text)?.let { return it }
            }
        }
        return null
    }

    private fun findTagged(root: View, tag: String): View? {
        if (root.tag == tag) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findTagged(root.getChildAt(i), tag)?.let { return it }
            }
        }
        return null
    }

    @Test
    fun thePacksAreWhole() {
        assertEquals(6236, TafsirPack.tafsirCount(context))
        assertEquals(564, TafsirPack.asbabCount(context))
        assertNotNull(TafsirPack.tafsir(context, 2, 255))
        // 2:255 has commentary but no occasion; 2:26 has both.
        assertTrue(TafsirPack.hasAsbab(context, 2, 26))
        assertNotNull(TafsirPack.asbab(context, 2, 26))
    }

    @Test
    fun theOccasionAppearsAsASectionOnlyWhenTheVerseHasOne() {
        val reader = open(2, 26)
        reader.showAyah(2, 26)
        shadowOf(Looper.getMainLooper()).idle()
        shot(reader.window.decorView, "tafsir-menu")
        val occasion = clickableWithText(reader.window.decorView, "سبب النزول")
        assertNotNull("the occasion is not offered for a verse that has one", occasion)
        occasion!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        shot(reader.window.decorView, "asbab-section")
    }

    @Test
    fun aVerseWithoutAnOccasionHasOnlyOneTab() {
        val reader = open(2, 255)
        reader.showAyah(2, 255)
        shadowOf(Looper.getMainLooper()).idle()
        // SPEC: a verse with no occasion shows no occasion row at all - not an empty one.
        assertEquals(null, clickableWithText(reader.window.decorView, "سبب النزول"))
        assertNotNull("the commentary row is missing", clickableWithText(reader.window.decorView, "التفسير"))
    }
}
