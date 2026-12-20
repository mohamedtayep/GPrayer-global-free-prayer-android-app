package com.gprayer.app

import android.app.Activity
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
import com.gprayer.app.ui.AlarmsActivity
import com.gprayer.app.ui.BookActivity
import com.gprayer.app.ui.DownloadsActivity
import com.gprayer.app.ui.DuasActivity
import com.gprayer.app.ui.FirstRunActivity
import com.gprayer.app.ui.HadithSearchActivity
import com.gprayer.app.ui.HijriActivity
import com.gprayer.app.ui.ImsakiyyaActivity
import com.gprayer.app.ui.IqamaActivity
import com.gprayer.app.ui.KhatmaActivity
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.MonthActivity
import com.gprayer.app.ui.NamesActivity
import com.gprayer.app.ui.QiblaActivity
import com.gprayer.app.ui.QuranActivity
import com.gprayer.app.ui.QuranIndexActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.QuranSearchActivity
import com.gprayer.app.ui.RadioActivity
import com.gprayer.app.ui.ReadingLogActivity
import com.gprayer.app.ui.RuqyaActivity
import com.gprayer.app.ui.SettingsActivity
import com.gprayer.app.ui.SpaceActivity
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
 * A sweep of every screen, rendered to a PNG at phone size so the reader can write notes on
 * them. Each shot is independent: a screen that cannot be built in the test harness is skipped
 * and named in the log instead of stopping the sweep.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AllScreensShotTest {

    private val out = File("/tmp/shots").apply { mkdirs() }
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun draw(name: String, scrollTo: Float = 0f) {
        val root = current ?: return
        if (scrollTo > 0f) {
            val scroll = findScroll(root) ?: return
            scroll.scrollTo(0, ((scroll.getChildAt(0)?.height ?: 0) - scroll.height).coerceAtLeast(0) * scrollTo.toInt())
        }
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2200)
        val bitmap = Bitmap.createBitmap(1080, 2200, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        FileOutputStream(File(out, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private var current: View? = null

    private fun findScroll(view: View): ScrollView? {
        if (view is ScrollView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findScroll(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun open(name: String, activity: Class<out Activity>, intent: Intent? = null, scroll: Float = 0f) {
        try {
            val controller = if (intent == null) Robolectric.buildActivity(activity)
            else Robolectric.buildActivity(activity, intent)
            val created = controller.setup().get()
            shadowOf(Looper.getMainLooper()).idle()
            current = created.window.decorView
            draw(name, scroll)
            controller.destroy()
        } catch (e: Throwable) {
            println("SKIPPED $name: ${e.javaClass.simpleName}: ${e.message}")
        }
        current = null
    }

    private fun intent(cls: Class<out Activity>, vararg extras: Pair<String, Any>): Intent =
        Intent(context, cls).apply { extras.forEach { putExtra(it.first, it.second as String) } }

    @Test
    fun everyScreen() {
        val prefs = context.getSharedPreferences("gprayer", Context.MODE_PRIVATE)
        Prefs.init(context)
        Prefs.onboarded = true

        // 1 — first run, one shot per step
        for (step in 0..5) {
            Prefs.onboardingStep = step
            open("01-firstrun-$step", FirstRunActivity::class.java)
        }

        // 2 — prayer times, day and night
        Prefs.nightTheme = true
        open("02-times-night", MainActivity::class.java)
        Prefs.nightTheme = false
        open("02-times-day", MainActivity::class.java)

        // 3 — qibla
        open("03-qibla", QiblaActivity::class.java)

        // 4 — adhkar and tasbih
        open("04-tasbih", TasbihActivity::class.java)
        open("04-adhkar", com.gprayer.app.ui.AdhkarChapterActivity::class.java)

        // 5 — library, top and bottom
        open("05-library-top", LibraryActivity::class.java)
        open("05-library-bottom", LibraryActivity::class.java, null, 1f)

        // 6 — books
        open("06-book-riyad", BookActivity::class.java, Intent(context, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, BookActivity.RIYAD))
        open("06-book-nawawi", BookActivity::class.java, Intent(context, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, BookActivity.NAWAWI))
        open("06-book-tibb", BookActivity::class.java, Intent(context, BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, BookActivity.TIBB))

        // 7 — tools
        open("07-hijri", HijriActivity::class.java)
        open("07-zakat", ZakatActivity::class.java)
        open("07-khatma", KhatmaActivity::class.java)
        open("07-readinglog", ReadingLogActivity::class.java)
        open("07-radio", RadioActivity::class.java)
        open("07-month", MonthActivity::class.java)
        open("07-imsakiyya", ImsakiyyaActivity::class.java)
        open("07-iqama", IqamaActivity::class.java)
        open("07-alarms", AlarmsActivity::class.java)

        // 8 — sunnah and occasions
        open("08-sunnah", SunnahActivity::class.java)

        // 9 — quran
        open("09-quran-index-tab", QuranActivity::class.java)
        open("09-index", QuranIndexActivity::class.java)
        open("09-search", QuranSearchActivity::class.java)
        open("09-page-1", QuranReaderActivity::class.java,
            Intent(context, QuranReaderActivity::class.java).putExtra(QuranReaderActivity.EXTRA_SURAH, 1).putExtra(QuranReaderActivity.EXTRA_AYAH, 1).putExtra(QuranReaderActivity.EXTRA_PAGE, 1))
        open("09-page-3", QuranReaderActivity::class.java,
            Intent(context, QuranReaderActivity::class.java).putExtra(QuranReaderActivity.EXTRA_SURAH, 2).putExtra(QuranReaderActivity.EXTRA_AYAH, 1).putExtra(QuranReaderActivity.EXTRA_PAGE, 3))
        Prefs.nightTheme = true
        open("09-page-1-night", QuranReaderActivity::class.java,
            Intent(context, QuranReaderActivity::class.java).putExtra(QuranReaderActivity.EXTRA_SURAH, 1).putExtra(QuranReaderActivity.EXTRA_AYAH, 1).putExtra(QuranReaderActivity.EXTRA_PAGE, 1))
        Prefs.nightTheme = false

        // 11 — settings, top and the adhan section
        open("11-settings-top", SettingsActivity::class.java)
        open("11-settings-adhan", SettingsActivity::class.java, null, 0.18f)
        open("11-settings-middle", SettingsActivity::class.java, null, 0.45f)
        open("11-settings-bottom", SettingsActivity::class.java, null, 1f)

        // 12 — space and downloads
        open("12-space", SpaceActivity::class.java)
        open("12-downloads", DownloadsActivity::class.java)

        // 14 — the rest
        open("14-names", NamesActivity::class.java)
        open("14-duas", DuasActivity::class.java)
        open("14-ruqya", RuqyaActivity::class.java)
        open("14-hadith-search", HadithSearchActivity::class.java)
        open("14-citypicker", com.gprayer.app.ui.CityPickerActivity::class.java)
    }
}
