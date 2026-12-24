package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AdhkarChapterActivity
import com.gprayer.app.ui.AlarmsActivity
import com.gprayer.app.ui.BookActivity
import com.gprayer.app.ui.DownloadsActivity
import com.gprayer.app.ui.DuasActivity
import com.gprayer.app.ui.FirstRunActivity
import com.gprayer.app.ui.HadithSearchActivity
import com.gprayer.app.ui.HijriActivity
import com.gprayer.app.ui.ImsakiyyaActivity
import com.gprayer.app.ui.KhatmaActivity
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.MonthActivity
import com.gprayer.app.ui.NamesActivity
import com.gprayer.app.ui.QiblaActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.QuranSearchActivity
import com.gprayer.app.ui.RadioActivity
import com.gprayer.app.ui.ReadingLogActivity
import com.gprayer.app.ui.RuqyaActivity
import com.gprayer.app.ui.SettingsActivity
import com.gprayer.app.ui.SunnahActivity
import com.gprayer.app.ui.TasbihActivity
import com.gprayer.app.ui.ZakatActivity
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
 * A sweep of every screen, rendered to a PNG at phone size and recorded in sweep.tsv: did the
 * screen open, how much text did it show, and what threw. A screen that cannot be built in the
 * harness is recorded and named instead of stopping the sweep.
 *
 * Robolectric cannot hold every screen in one JVM, so the sweep runs in three chunks chosen by
 * the SWEEP_CHUNK environment variable.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AllScreensShotTest {

    private val out = File("/tmp/shots").apply { mkdirs() }
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val chunk: Int = System.getenv("SWEEP_CHUNK")?.toIntOrNull() ?: -1
    private var index = 0
    private var current: View? = null

    /** رندرات تصميم القارئ والدرج وشيت الآية: صورتين من نفس اللوحة. */
    private fun mockShots() {
        if (only.isNotEmpty() && only.split(",").none { "21-mocks".startsWith(it.trim()) }) return
        try {
            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            val activity = controller.get()
            for ((name, layout) in listOf(
                "21-mocks-reader" to R.layout.mocks_reader,
                "21-mocks-drawer" to R.layout.mocks_drawer,
                "21-mocks-sheet" to R.layout.mocks_sheet
            )) {
                activity.setContentView(layout)
                shadowOf(Looper.getMainLooper()).idle()
                current = activity.window.decorView
                draw(name, 0f)
            }
            record("21-reader-mocks\tOPENED\t0\t")
            controller.destroy()
        } catch (e: Throwable) {
            record("21-reader-mocks\tFAILED\t0\t" + e.javaClass.simpleName + ": " + e.message)
            println("FAILED 21-reader-mocks: " + e.message)
        }
        current = null
    }

    /** أشكال مشغّل التلاوة الثلاثة، كل واحد في صورة لوحده. */
    private fun variantShots() {
        if (only.isNotEmpty() && only.split(",").none { "20-player-variants".startsWith(it.trim()) }) return
        try {
            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            val activity = controller.get()
            activity.setContentView(R.layout.player_variants)
            shadowOf(Looper.getMainLooper()).idle()
            current = activity.window.decorView
            draw("20-player-variants", 0f)
            record("20-player-variants\tOPENED\t0\t")
            controller.destroy()
        } catch (e: Throwable) {
            record("20-player-variants\tFAILED\t0\t" + e.javaClass.simpleName + ": " + e.message)
            println("FAILED 20-player-variants: " + e.message)
        }
        current = null
    }

    /** لقطة القارئ الجديدة بمقاس شاشة حقيقي (٤١١×٨٩١dp) نهاري وليلي. */
    private fun readerV2Shots() {
        if (only.isNotEmpty() && only.split(",").none { "22-reader-v2".startsWith(it.trim()) || "23-balloon".startsWith(it.trim()) }) return
        try {
            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            val activity = controller.get()
            for ((name, layout, page) in listOf(
                Triple("22-reader-v2-day", R.layout.mocks_reader_v2_day, "page_light.png"),
                Triple("22-reader-v2-night", R.layout.mocks_reader_v2_night, "page_dark.png"),
                Triple("22-reader-v2-expanded", R.layout.mocks_reader_v3_expanded, "page_light.png"),
                Triple("23-balloon-overlay", R.layout.mocks_reader_v4_overlay, "page_light.png"),
                Triple("23-balloon-pushed", R.layout.mocks_reader_v4_pushed, "page_light.png")
            )) {
                activity.setContentView(layout)
                shadowOf(Looper.getMainLooper()).idle()
                val img = activity.findViewById<ImageView>(R.id.mock_page)
                val f = java.io.File("/workspace/render-assets/" + page)
                if (img != null && f.exists()) img.setImageBitmap(BitmapFactory.decodeFile(f.path))
                current = activity.window.decorView
                drawSized(name, 1233, 2673)
            }
            record("22-reader-v2\tOPENED\t0\t")
            controller.destroy()
        } catch (e: Throwable) {
            record("22-reader-v2\tFAILED\t0\t" + e.javaClass.simpleName + ": " + e.message)
            println("FAILED 22-reader-v2: " + e.message)
        }
        current = null
    }

    private fun drawSized(name: String, w: Int, h: Int) {
        val root = current ?: return
        root.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, w, h)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream(File(out, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun draw(name: String, scrollTo: Float = 0f) {
        val root = current ?: return
        // القياس والترتيب الأول قبل التمرير: من غيرهم child.height = 0 فالتمرير مابيحصلش
        root.measure(
            View.MeasureSpec.makeMeasureSpec(810, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1650, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 810, 1650)
        shadowOf(Looper.getMainLooper()).idle()
        if (scrollTo > 0f) {
            val scroll = findScroll(root) ?: return
            val max = ((scroll.getChildAt(0)?.height ?: 0) - scroll.height).coerceAtLeast(0)
            scroll.scrollTo(0, (max * scrollTo).toInt())
            root.measure(
                View.MeasureSpec.makeMeasureSpec(810, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1650, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 810, 1650)
        }
        val bitmap = Bitmap.createBitmap(810, 1650, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream(File(out, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun findScroll(view: View): ScrollView? {
        if (view is ScrollView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findScroll(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    /** How much text a screen actually shows: a screen with almost none is a blank screen. */
    private fun countText(view: View?): Int {
        if (view == null) return 0
        var count = 0
        if (view is TextView && view.visibility == View.VISIBLE && view.text.isNotBlank()) count++
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) count += countText(view.getChildAt(i))
        }
        return count
    }

    private fun record(line: String) {
        val file = File(out, "sweep.tsv")
        if (!file.exists()) file.writeText("screen\tstatus\ttexts\tnote\n")
        file.appendText(line + "\n")
    }

    // SHOTS_ONLY=02-times-cards يخلي السويت يرسم اللقطة المطلوبة بس (الرندر الكامل تقيل)
    private val only = System.getenv("SHOTS_ONLY").orEmpty()

    private fun open(name: String, activity: Class<out Activity>, intent: Intent? = null, scroll: Float = 0f) {
        // SHOTS_ONLY بياخد أكتر من اسم مفصولين بفاصلة، فدفعة واحدة ترسم الشاشات المطلوبة بس
        if (only.isNotEmpty() && only.split(",").none { name.startsWith(it.trim()) }) return
        val position = index++
        if (chunk >= 0 && position % 3 != chunk) return
        try {
            val controller = if (intent == null) Robolectric.buildActivity(activity)
            else Robolectric.buildActivity(activity, intent)
            val created = controller.setup().get()
            shadowOf(Looper.getMainLooper()).idle()
            current = created.window.decorView
            val texts = countText(current)
            draw(name, scroll)
            record("$name\tOPENED\t$texts\t")
            controller.destroy()
        } catch (e: Throwable) {
            val where = e.stackTrace.firstOrNull { it.className.startsWith("com.gprayer") }?.toString() ?: ""
            record("$name\tFAILED\t0\t${e.javaClass.simpleName}: ${e.message} @ $where")
            println("FAILED $name: ${e.javaClass.simpleName}: ${e.message} @ $where")
        }
        current = null
    }

    @Test
    fun everyScreen() {
        Prefs.init(context)
        Prefs.onboarded = true

        // 1 — first run, one shot per step
        for (step in 0..4) {
            Prefs.onboardingStep = step
            open("01-firstrun-$step", FirstRunActivity::class.java)
        }

        // 2 — prayer times, day and night
        Prefs.nightTheme = true
        open("02-times-night", MainActivity::class.java)
        Prefs.nightTheme = false
        open("02-times-day", MainActivity::class.java)
        // كروت آية اليوم ووردك تحت الطيّة: لقطة بالتمرير لآخر الشاشة
        open("02-times-cards", MainActivity::class.java, scroll = 1f)

        open("03-qibla", QiblaActivity::class.java)

        open("04-tasbih", TasbihActivity::class.java)
        open("04-adhkar", AdhkarChapterActivity::class.java)

        open("05-library-top", LibraryActivity::class.java)
        open("05-library-bottom", LibraryActivity::class.java, null, 1f)

        open("06-book-riyad", BookActivity::class.java, Intent(context, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, BookActivity.RIYAD))
        open("06-book-nawawi", BookActivity::class.java, Intent(context, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, BookActivity.NAWAWI))
        open("06-book-tibb", BookActivity::class.java, Intent(context, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, BookActivity.TIBB))

        open("07-hijri", HijriActivity::class.java)
        open("07-zakat", ZakatActivity::class.java)
        open("07-khatma", KhatmaActivity::class.java)
        open("07-readinglog", ReadingLogActivity::class.java)
        open("07-radio", RadioActivity::class.java)
        open("07-month", MonthActivity::class.java)
        open("07-imsakiyya", ImsakiyyaActivity::class.java)
        open("07-alarms", AlarmsActivity::class.java)

        open("08-sunnah", SunnahActivity::class.java)

        open("09-quran-index-tab", QuranActivity::class.java)
        open("09-search", QuranSearchActivity::class.java)
        // الوضع المكتوب: لازم يبان فيه شريط المشغّل
        open("09-text-surah", com.gprayer.app.ui.MushafTextActivity::class.java)
        open("09-page-1", QuranReaderActivity::class.java,
            Intent(context, QuranReaderActivity::class.java).putExtra(QuranReaderActivity.EXTRA_SURAH, 1).putExtra(QuranReaderActivity.EXTRA_AYAH, 1).putExtra(QuranReaderActivity.EXTRA_PAGE, 1))
        open("09-page-3", QuranReaderActivity::class.java,
            Intent(context, QuranReaderActivity::class.java).putExtra(QuranReaderActivity.EXTRA_SURAH, 2).putExtra(QuranReaderActivity.EXTRA_AYAH, 1).putExtra(QuranReaderActivity.EXTRA_PAGE, 3))
        Prefs.nightTheme = true
        open("09-page-1-night", QuranReaderActivity::class.java,
            Intent(context, QuranReaderActivity::class.java).putExtra(QuranReaderActivity.EXTRA_SURAH, 1).putExtra(QuranReaderActivity.EXTRA_AYAH, 1).putExtra(QuranReaderActivity.EXTRA_PAGE, 1))
        Prefs.nightTheme = false

        open("11-settings-top", SettingsActivity::class.java)
        open("12-prayer-section", SettingsActivity::class.java,
            Intent(context, SettingsActivity::class.java).putExtra("settings_section", 1))
        variantShots()
        mockShots()
        readerV2Shots()
        open("11-settings-adhan", SettingsActivity::class.java, null, 0.18f)
        open("11-settings-middle", SettingsActivity::class.java, null, 0.45f)
        open("11-settings-bottom", SettingsActivity::class.java, null, 1f)

        open("12-space", com.gprayer.app.ui.DownloadsActivity::class.java)
        open("12-downloads", DownloadsActivity::class.java)

        open("14-names", NamesActivity::class.java)
        open("14-duas", DuasActivity::class.java)
        open("14-ruqya", RuqyaActivity::class.java)
        open("14-hadith-search", HadithSearchActivity::class.java)
        open("14-citypicker", com.gprayer.app.ui.CityPickerActivity::class.java)
        open("14-marks-only", ReadingLogActivity::class.java,
            Intent(context, ReadingLogActivity::class.java).putExtra(ReadingLogActivity.EXTRA_MARKS_ONLY, true))
        open("14-adhan-readiness", com.gprayer.app.ui.AdhanReadinessActivity::class.java)
        open("14-hadith-chapter", com.gprayer.app.ui.HadithChapterActivity::class.java)
        open("14-hifz", com.gprayer.app.ui.HifzTestActivity::class.java)
        open("14-memorization", com.gprayer.app.ui.MemorizationActivity::class.java)
    }
}
