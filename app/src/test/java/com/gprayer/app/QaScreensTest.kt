package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AdhkarChapterActivity
import com.gprayer.app.ui.BookActivity
import com.gprayer.app.ui.DownloadsActivity
import com.gprayer.app.ui.DuasActivity
import com.gprayer.app.ui.FirstRunActivity
import com.gprayer.app.ui.HadithChapterActivity
import com.gprayer.app.ui.HifzTestActivity
import com.gprayer.app.ui.ImsakiyyaActivity
import com.gprayer.app.ui.KhatmaActivity
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.MemorizationActivity
import com.gprayer.app.ui.NamesActivity
import com.gprayer.app.ui.QiblaActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.QuranSearchActivity
import com.gprayer.app.ui.RuqyaActivity
import com.gprayer.app.ui.SettingsActivity
import com.gprayer.app.ui.SunnahActivity
import com.gprayer.app.ui.TasbihActivity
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
 * Every screen the release gate names, drawn by Robolectric from the real activity at
 * 411x866dp and saved as a numbered PNG.
 *
 * The point of this class is the check, not the file: a screen that draws a blank sheet, a
 * single flat colour, or nothing at all fails the run and says which screen it was. A picture
 * that exists but is empty is exactly the defect this is meant to catch, so "wrote a PNG" is
 * never treated as a pass.
 *
 * Native graphics is what makes Robolectric produce real pixels; without it every shot is a
 * blank canvas and the check below would fail every screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h866dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QaScreensTest {

    // 411dp x 866dp at xxhdpi.
    private val width = 1233
    private val height = 2598
    // app/build/screens by default, so CI can upload the folder as an artifact; the same path
    // the build sets through -Dqa.shots.dir. Never /tmp: a run whose PNGs land in /tmp is a run
    // that produced no pictures as far as anyone reviewing it is concerned.
    private val dir = File(System.getProperty("qa.shots.dir") ?: "build/screens").apply { mkdirs() }

    private val failures = ArrayList<String>()
    private val saved = ArrayList<String>()

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    /**
     * Lets whatever a screen loads off the main thread land before the picture is taken. A list
     * that is still loading draws as one flat colour, and that is a picture of the harness, not
     * of the screen: three screens were flagged blank only because the shot came too early.
     */
    private fun settle(rounds: Int = 8) {
        repeat(rounds) {
            shadowOf(Looper.getMainLooper()).idle()
            try {
                Thread.sleep(25)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun start() {
        Prefs.init(context())
        Prefs.language = "ar"
        Prefs.onboarded = true
    }

    /** Renders one screen, saves it, and fails the run if the page it drew is not a page. */
    private fun shoot(name: String, build: () -> View) {
        try {
            start()
            val root = build()
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, width, height)
            settle()
            // The list may have filled in after the first measure: measure again so the shot is
            // of the screen as it ends up, not of the frame it had while it was loading.
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, width, height)
            settle(2)

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            FileOutputStream(File(dir, "$name.png")).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            saved.add("$name.png")

            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val counts = HashMap<Int, Int>()
            var sampled = 0
            var i = 0
            while (i < pixels.size) {
                val colour = pixels[i]
                counts[colour] = (counts[colour] ?: 0) + 1
                sampled++
                i += 7
            }
            val distinct = counts.size
            val biggest = counts.values.maxOrNull() ?: sampled
            val share = biggest.toFloat() / sampled.toFloat()
            bitmap.recycle()

            if (distinct < 12) {
                failures.add("$name: drew only $distinct colours - the screen is blank or nearly blank")
            } else if (share > 0.97f) {
                failures.add("$name: ${(share * 100).toInt()}% of the screen is one colour - nothing was drawn")
            }
        } catch (t: Throwable) {
            failures.add("$name: ${t::class.java.simpleName}: ${t.message?.take(200)}")
        }
    }

    private fun decor(clazz: Class<out android.app.Activity>, intent: Intent? = null): View {
        val controller = if (intent == null) {
            Robolectric.buildActivity(clazz).setup()
        } else {
            Robolectric.buildActivity(clazz, intent).setup()
        }
        settle()
        return controller.get().window.decorView
    }

    private fun findScroll(view: View): ScrollView? {
        if (view is ScrollView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            findScroll(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    // ------------------------------------------------------------------ the screens

    @Test
    fun everyScreenDrawsSomething() {
        shoot("01-home") { decor(MainActivity::class.java) }

        // The verse of the day, opened the way the card opens it.
        shoot("02-verse-card") {
            val intent = Intent(context(), QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_SURAH, 67)
                .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            decor(QuranReaderActivity::class.java, intent)
        }

        shoot("03-library") { decor(LibraryActivity::class.java) }

        // The library's branches, each opened as its own screen.
        shoot("04-hadith-list") { decor(HadithChapterActivity::class.java) }
        shoot("05-adhkar") { decor(AdhkarChapterActivity::class.java) }
        shoot("06-sunnah") { decor(SunnahActivity::class.java) }
        shoot("07-names") { decor(NamesActivity::class.java) }
        shoot("08-duas") { decor(DuasActivity::class.java) }
        shoot("09-ruqya") { decor(RuqyaActivity::class.java) }
        shoot("10-tibb-book") { decor(BookActivity::class.java) }

        shoot("11-reader") {
            val intent = Intent(context(), QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_PAGE, 562)
            decor(QuranReaderActivity::class.java, intent)
        }

        shoot("12-index-surahs") { decor(QuranActivity::class.java) }
        shoot("13-index-juz") {
            val root = decor(QuranActivity::class.java)
            root.findViewById<View>(R.id.tabJuz)?.performClick()
            settle()
            root
        }
        shoot("14-index-pages") {
            val root = decor(QuranActivity::class.java)
            root.findViewById<View>(R.id.tabPages)?.performClick()
            settle()
            root
        }
        shoot("15-index-marks") {
            val root = decor(QuranActivity::class.java)
            root.findViewById<View>(R.id.tabMarks)?.performClick()
            settle()
            root
        }

        shoot("16-search") {
            val intent = Intent(context(), QuranSearchActivity::class.java)
                .putExtra(QuranSearchActivity.EXTRA_QUERY, "الرحمن")
            decor(QuranSearchActivity::class.java, intent)
        }

        shoot("17-settings") { decor(SettingsActivity::class.java) }
        shoot("18-about") {
            val root = decor(SettingsActivity::class.java)
            findScroll(root)?.fullScroll(View.FOCUS_DOWN)
            shadowOf(Looper.getMainLooper()).idle()
            root
        }

        shoot("19-tasbih") { decor(TasbihActivity::class.java) }
        shoot("20-tasbih-after-a-count") {
            start()
            Prefs.tasbihCount = 0
            Prefs.tasbihTarget = 33
            val controller = Robolectric.buildActivity(TasbihActivity::class.java).setup()
            shadowOf(Looper.getMainLooper()).idle()
            val activity = controller.get()
            val root: View = activity.window.decorView
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, width, height)
            val area = activity.findViewById<View>(R.id.tapArea)
            repeat(33) { area?.performClick() }
            shadowOf(Looper.getMainLooper()).idle()
            root
        }

        shoot("21-qibla") { decor(QiblaActivity::class.java) }
        shoot("22-khatma") { decor(KhatmaActivity::class.java) }
        shoot("23-hifz") { decor(MemorizationActivity::class.java) }
        shoot("24-hifz-test") { decor(HifzTestActivity::class.java) }
        shoot("25-imsakiyya") { decor(ImsakiyyaActivity::class.java) }
        shoot("26-downloads") { decor(DownloadsActivity::class.java) }
        shoot("27-first-run") {
            start()
            Prefs.onboarded = false
            Prefs.onboardingStep = 0
            decor(FirstRunActivity::class.java)
        }

        // Written before the assertion, always: a red run that still leaves 27 pictures behind is
        // the run we can act on, and a red run with nothing to look at is worthless.
        File(dir, "index.txt").writeText(
            "dir: " + dir.absolutePath + "\n" +
                "rendered: " + saved.size + "\n" +
                "failed: " + failures.size + "\n" +
                saved.joinToString("\n") + "\n"
        )

        assertTrue(
            "screens that did not draw (" + failures.size + " of " + (saved.size + failures.size) +
                "), pictures saved in " + dir.absolutePath + ":\n" + failures.joinToString("\n"),
            failures.isEmpty()
        )
    }
}
