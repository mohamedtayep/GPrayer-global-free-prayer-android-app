package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.QuranReaderActivity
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
 * The printed page, day and night, as pictures: page 294 at 411 x 891dp, drawn by Robolectric
 * from the real reader. This is a render, not a device screenshot.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageStyleShotsTest {

    private val width = 1080
    private val height = 2400
    private val dir = File("/tmp/pageshots").apply { mkdirs() }

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun page294Day() = shot("page-294-classic", night = false)

    @Test
    fun page294Night() = shot("page-294-night", night = true)

    @Test
    fun page562Day() = shot("page-562-classic", night = false, page = 562)

    @Test
    fun page562Night() = shot("page-562-night", night = true, page = 562)

    @Test
    fun page562Tajweed() = shot("page-562-tajweed", night = false, page = 562, tajweed = true)

    /** SPEC: the night page with tajweed on - the colours must be the night ones, not the day's. */
    @Test
    fun page562NightTajweed() = shot("page-562-night-tajweed", night = true, page = 562, tajweed = true)

    @Test
    fun page1Day() = shot("page-001-classic", night = false, page = 1)

    @Test
    fun page100Day() = shot("page-100-classic", night = false, page = 100)

    /** The reader with the page's font pack missing: the Unicode page and the download bar. */
    @Test
    fun page100NoPack() = shot("page-100-no-pack", night = false, page = 100)

    private fun shot(name: String, night: Boolean, page: Int = 294, tajweed: Boolean = false) {
        // SPEC: the page is drawn the way a phone draws it - the real pack in the store's own
        // directory, verified by its size and sha256, unpacked, and read as a Typeface. No
        // shortcut: what this render proves is the path the app really runs.
        System.clearProperty("qcf.font.dir")
        val packDir = java.io.File(context().filesDir, "qcf").apply { mkdirs() }
        // Every pack handed to the run is put where the app looks for it, so a shot of any page
        // can be drawn from its own pack instead of the one the test happened to name.
        java.io.File("/tmp").listFiles { f -> f.name.matches(Regex("qcf-\\d+\\.zip")) }
            ?.sortedBy { it.name }
            ?.forEach { pack ->
                val target = java.io.File(packDir, pack.name)
                if (!target.isFile) pack.copyTo(target, overwrite = true)
            }
        Prefs.init(context())
        Prefs.language = "ar"
        Prefs.tajweed = tajweed
        Prefs.nightTheme = night
        val intent = Intent(context(), QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        val root: View = Robolectric.buildActivity(QuranReaderActivity::class.java, intent).setup().get().window.decorView
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        FileOutputStream(File(dir, "$name.png")).use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        File(dir, "manifest.txt").appendText("$name OK\n")
    }
}
