package com.gprayer.app

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.location.LocationManager
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.radio.RadioService
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.RadioActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Store screenshots, first three: the times, the page, the radio. Rendered from the app itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreSixShotsATest {

    private val width = 1080
    private val height = 2400

    private fun prepare(): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.city = "القاهرة"
        Prefs.cityManual = true
        Prefs.hasLocation = false
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.method = CalcMethod.EGYPTIAN
        Prefs.methodPickedByHand = true
        Prefs.theme = AppTheme.WHITE
        Prefs.language = "ar"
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
    ) {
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
        File("/tmp/store6").mkdirs()
        FileOutputStream("/tmp/store6/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun shot1Times() {
        prepare()
        shoot(null, MainActivity::class.java, "1-times")
    }

    @Test
    fun shot2Reading() {
        val context = prepare()
        Prefs.translationOn = false
        Prefs.quranContinuous = false
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        shoot(intent, QuranReaderActivity::class.java, "2-reading") { activity ->
            // the tail is the app's own door, but on a still picture it is a stray bar
            activity.findViewById<View?>(R.id.chromeHandle)?.visibility = View.GONE
        }
    }

    @Test
    fun shot4Panel() {
        val context = prepare()
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        shoot(intent, QuranReaderActivity::class.java, "4-panel") { activity ->
            val reader = activity as QuranReaderActivity
            activity.findViewById<View?>(R.id.chromeHandle)?.visibility = View.GONE
            reader.openPanel()
            shadowOf(Looper.getMainLooper()).idle()
            reader.panelView()?.translationY = 0f
        }
    }

    @Test
    fun shot3RadioPlaying() {
        prepare()
        RadioService.setPlayingForTest("quran_cairo")
        shoot(null, RadioActivity::class.java, "3-radio") { activity ->
            (activity as? RadioActivity)?.refreshForTest()
        }
        RadioService.setPlayingForTest(null)
    }
}
