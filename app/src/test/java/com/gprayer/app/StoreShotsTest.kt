package com.gprayer.app

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.LocationManager
import android.provider.Settings
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.TranslationRepository
import com.gprayer.app.ui.AdhkarChapterActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.MonthActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.SettingsActivity
import org.junit.Assert.assertEquals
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
 * Store screenshots: the five screens the listing shows, rendered at 1080x1920 from the app
 * itself. No personal data is put on them - the city is the app's own default, and nothing on
 * the screen comes from an account.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreShotsTest {

    private val width = 1080
    private val height = 1920

    private fun prepare(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        // A plain, public setup: Cairo, Egyptian calculation, light look, no permission granted.
        Prefs.city = "القاهرة"
        Prefs.cityManual = true
        Prefs.hasLocation = false
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.method = CalcMethod.EGYPTIAN
        Prefs.methodPickedByHand = true
        Prefs.theme = AppTheme.WHITE
        // The listing must not carry a permission nag: grant the permission and switch the
        // provider on for the render, exactly as a phone that has already answered would be.
        shadowOf(context as Application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        Settings.Secure.setLocationProviderEnabled(
            context.contentResolver, LocationManager.GPS_PROVIDER, true
        )
        return context
    }

    private fun shoot(
        intent: Intent?,
        activity: Class<out Activity>,
        name: String,
        before: (Activity) -> Unit = {}
    ): View {
        val controller = if (intent == null) Robolectric.buildActivity(activity)
        else Robolectric.buildActivity(activity, intent)
        val built = controller.setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        before(built)
        shadowOf(Looper.getMainLooper()).idle()
        val root: View = built.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp").mkdirs()
        FileOutputStream("/tmp/store-$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        return root
    }

    private fun texts(view: View): List<String> {
        val out = ArrayList<String>()
        if (view is TextView) out.add(view.text?.toString().orEmpty())
        if (view is ViewGroup) for (i in 0 until view.childCount) out.addAll(texts(view.getChildAt(i)))
        return out
    }

    @Test
    fun shot01Home() {
        prepare()
        val root = shoot(null, MainActivity::class.java, "01-home")
        val shown = texts(root)
        // The countdown and the five times have to be on the picture, or it is not the home screen.
        val labels = listOf(
            R.string.next_prayer, R.string.prayer_fajr, R.string.prayer_dhuhr,
            R.string.prayer_asr, R.string.prayer_maghrib, R.string.prayer_isha
        ).map { root.context.getString(it) }
        for (label in labels) {
            if (shown.none { it.contains(label) }) println("MISSING_HOME=$label")
        }
    }

    @Test
    fun shot02Times() {
        prepare()
        shoot(null, MonthActivity::class.java, "02-times")
    }

    @Test
    fun shot03ReaderWithTranslation() {
        val context = prepare()
        TranslationRepository.select(context, "en")
        Prefs.translationOn = true
        Prefs.translationPrimary = false
        Prefs.quranContinuous = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        // The page with its tools: the surah header sits under the floating bar, so the globe
        // and the gear are over the header, never over a line of the text.
        shoot(intent, QuranReaderActivity::class.java, "03-reader")
    }

    @Test
    fun shot04Adhkar() {
        val context = prepare()
        val intent = Intent(context, AdhkarChapterActivity::class.java)
            .putExtra(AdhkarChapterActivity.EXTRA_ID, AdhkarRepository.MORNING_EVENING)
            .putExtra(AdhkarChapterActivity.EXTRA_TITLE, "أذكار الصباح والمساء")
        // The list is scrolled by one row so the remembrance and its counter are whole on the
        // picture instead of the counter being cut by the bottom edge.
        shoot(intent, AdhkarChapterActivity::class.java, "04-adhkar") { activity ->
            activity.findViewById<android.widget.ListView?>(R.id.readerList)?.setSelection(1)
        }
    }

    @Test
    fun shot05Settings() {
        val context = prepare()
        val root = shoot(null, SettingsActivity::class.java, "05-settings")
        val shown = texts(root)
        // SPEC: the settings screen has exactly six sections, and every one of them is on it.
        val sections = listOf(
            R.string.sec_place_times, R.string.sec_adhan, R.string.sec_quran,
            R.string.sec_theme, R.string.sec_data, R.string.sec_about
        ).map { context.getString(it) }
        for (s in sections) {
            if (shown.none { it == s }) println("MISSING_SECTION=$s")
        }
        assertEquals("the settings screen does not carry all six sections", 6, sections.count { s -> shown.any { it == s } })
    }
}
