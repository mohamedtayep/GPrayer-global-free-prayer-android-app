package com.gprayer.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AdhanReadinessActivity
import com.gprayer.app.ui.AdhkarChapterActivity
import com.gprayer.app.ui.AlarmsActivity
import com.gprayer.app.ui.BookActivity
import com.gprayer.app.ui.CityPickerActivity
import com.gprayer.app.ui.DownloadsActivity
import com.gprayer.app.ui.DuasActivity
import com.gprayer.app.ui.FirstRunActivity
import com.gprayer.app.ui.HadithChapterActivity
import com.gprayer.app.ui.HadithSearchActivity
import com.gprayer.app.ui.HifzTestActivity
import com.gprayer.app.ui.HijriActivity
import com.gprayer.app.ui.ImsakiyyaActivity
import com.gprayer.app.ui.IqamaActivity
import com.gprayer.app.ui.KhatmaActivity
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.MemorizationActivity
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
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.io.FileOutputStream

/**
 * Every screen of the app as a picture, drawn by Robolectric from the real activity at 360dp.
 * This is a render, not a device screenshot. Each shot is saved on its own and a manifest line is
 * written next to it, so a screen that fails is reported instead of stopping the batch.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h633dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FullShotsTest {

    private val width = 1080
    private val height = 1900
    private val dir = File("/tmp/full").apply { mkdirs() }

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private fun start() {
        Prefs.init(context())
        Prefs.language = "ar"
    }

    private fun record(line: String) {
        File(dir, "manifest.txt").appendText(line + "\n")
    }

    private fun save(name: String, root: View) {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        shadowOf(Looper.getMainLooper()).idle()
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        root.draw(android.graphics.Canvas(bitmap))
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        record("$name OK")
    }

    private fun shot(name: String, build: () -> View) {
        try {
            start()
            save(name, build())
        } catch (t: Throwable) {
            record("$name FAIL ${t::class.java.simpleName}: ${t.message?.take(160)}")
        }
    }

    private fun decor(clazz: Class<out android.app.Activity>, intent: Intent? = null): View {
        val controller = if (intent == null) {
            Robolectric.buildActivity(clazz).setup()
        } else {
            Robolectric.buildActivity(clazz, intent).setup()
        }
        shadowOf(Looper.getMainLooper()).idle()
        return controller.get().window.decorView
    }

    private fun intent(clazz: Class<out android.app.Activity>): Intent = Intent(context(), clazz)

    private fun findScroll(view: View): ScrollView? {
        if (view is ScrollView) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            findScroll(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun offsetOf(parent: ViewGroup, needle: String, base: Int = 0): Int {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val top = base + child.top
            if (child is TextView && child.text?.toString()?.contains(needle) == true) return top
            if (child is ViewGroup) {
                val found = offsetOf(child, needle, top)
                if (found >= 0) return found
            }
        }
        return -1
    }

    /** Settings is one long scroll; each section is its own picture. */
    private fun settingsSection(name: String, needleRes: Int) {
        shot(name) {
            val controller = Robolectric.buildActivity(SettingsActivity::class.java).setup()
            shadowOf(Looper.getMainLooper()).idle()
            val activity = controller.get()
            val root: View = activity.window.decorView
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, width, height)
            val scroll = findScroll(root)
            if (scroll != null) {
                val inner = scroll.getChildAt(0) as? ViewGroup
                val y = if (inner != null) offsetOf(inner, activity.getString(needleRes)) else -1
                if (y >= 0) scroll.scrollTo(0, (y - 24).coerceAtLeast(0))
                shadowOf(Looper.getMainLooper()).idle()
            }
            root
        }
    }

    // ---------------------------------------------------------------- 1: first run + home
    @Test
    fun g1() {
        for (step in 0..5) {
            shot("firstrun-${step + 1}") {
                start()
                Prefs.onboardingStep = step
                decor(FirstRunActivity::class.java)
            }
        }
        shot("city-picker") { decor(CityPickerActivity::class.java) }
        shot("home") { decor(MainActivity::class.java) }
    }

    // ---------------------------------------------------------------- 2: quran + library
    @Test
    fun g2() {
        shot("quran") { decor(QuranActivity::class.java) }
        shot("quran-reader") {
            decor(QuranReaderActivity::class.java, intent(QuranReaderActivity::class.java).putExtra(QuranReaderActivity.EXTRA_SURAH, 1))
        }
        shot("quran-index") { decor(QuranIndexActivity::class.java) }
        shot("quran-search") {
            decor(QuranSearchActivity::class.java, intent(QuranSearchActivity::class.java).putExtra(QuranSearchActivity.EXTRA_QUERY, "الرحمن"))
        }
        shot("library") { decor(LibraryActivity::class.java) }
    }

    /** The two screens the user asked about by name: the imsakiyya table and the tibb book. */
    @Test
    fun reviewShots() {
        start()
        shot("imsakiyya") { decor(ImsakiyyaActivity::class.java) }
        shot("book-tibb") {
            decor(BookActivity::class.java, intent(BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, BookActivity.TIBB))
        }
        shot("quran-index") { decor(QuranIndexActivity::class.java) }
    }

    // ---------------------------------------------------------------- 3: library sections
    @Test
    fun g3() {
        shot("adhkar-chapter") {
            start()
            val chapter = AdhkarRepository.chapters(context()).first()
            decor(
                AdhkarChapterActivity::class.java,
                intent(AdhkarChapterActivity::class.java)
                    .putExtra(AdhkarChapterActivity.EXTRA_ID, chapter.id)
                    .putExtra(AdhkarChapterActivity.EXTRA_TITLE, chapter.title)
            )
        }
        shot("hadith-search") { decor(HadithSearchActivity::class.java) }
        shot("hadith-chapter") {
            start()
            val title = com.gprayer.app.core.HadithRepository.collection(context(), "bukhari")?.name ?: ""
            decor(
                HadithChapterActivity::class.java,
                intent(HadithChapterActivity::class.java)
                    .putExtra(HadithChapterActivity.EXTRA_KEY, "bukhari")
                    .putExtra(HadithChapterActivity.EXTRA_CHAPTER, 1)
                    .putExtra(HadithChapterActivity.EXTRA_TITLE, title)
            )
        }
        shot("duas") { decor(DuasActivity::class.java) }
        shot("ruqya") { decor(RuqyaActivity::class.java) }
        shot("names") { decor(NamesActivity::class.java) }
        shot("sunnah") { decor(SunnahActivity::class.java) }
        shot("book-tibb") {
            decor(BookActivity::class.java, intent(BookActivity::class.java).putExtra(BookActivity.EXTRA_BOOK, BookActivity.TIBB))
        }
        shot("downloads") { decor(DownloadsActivity::class.java) }
        shot("radio") { decor(RadioActivity::class.java) }
        shot("imsakiyya") { decor(ImsakiyyaActivity::class.java) }
        shot("month") { decor(MonthActivity::class.java) }
        shot("hijri") { decor(HijriActivity::class.java) }
        shot("zakat") { decor(ZakatActivity::class.java) }
        shot("khatma") { decor(KhatmaActivity::class.java) }
        shot("reading-log") { decor(ReadingLogActivity::class.java) }
        shot("alarms") { decor(AlarmsActivity::class.java) }
        shot("tasbih") { decor(TasbihActivity::class.java) }
        shot("iqama") { decor(IqamaActivity::class.java) }
        shot("qibla") { decor(QiblaActivity::class.java) }
        shot("adhan-readiness") { decor(AdhanReadinessActivity::class.java) }
        shot("memorization") { decor(MemorizationActivity::class.java) }
        shot("hifz-test") {
            decor(
                HifzTestActivity::class.java,
                intent(HifzTestActivity::class.java).putExtra(HifzTestActivity.EXTRA_SURAH, 1)
            )
        }
        shot("space") { decor(SpaceActivity::class.java) }
    }

    // ---------------------------------------------------------------- 4: settings sections
    @Test
    fun g4() {
        settingsSection("settings-place-times", R.string.sec_place_times)
        settingsSection("settings-adhan", R.string.sec_adhan)
        settingsSection("settings-notifications", R.string.notif_section_title)
        settingsSection("settings-quran", R.string.sec_quran)
        settingsSection("settings-theme", R.string.sec_theme)
        settingsSection("settings-data", R.string.sec_data)
        settingsSection("settings-about", R.string.sec_about)
    }
}
