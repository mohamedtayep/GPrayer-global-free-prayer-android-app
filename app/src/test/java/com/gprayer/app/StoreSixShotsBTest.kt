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
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages
import com.gprayer.app.ui.AdhkarChapterActivity
import com.gprayer.app.ui.QiblaActivity
import com.gprayer.app.ui.QuranReaderActivity
import com.gprayer.app.ui.ReaderSheet
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Store screenshots, last three: the adhkar, the tajweed sheet, the qibla. From the app itself. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StoreSixShotsBTest {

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
        // a phone with a compass: the listing must not show the "no sensor" banner
        try {
            val manager = context.getSystemService(Context.SENSOR_SERVICE) as android.hardware.SensorManager
            val sensor = org.robolectric.util.ReflectionHelpers.newInstance(android.hardware.Sensor::class.java)
            val type = android.hardware.Sensor::class.java.getDeclaredField("mType")
            type.isAccessible = true
            type.setInt(sensor, android.hardware.Sensor.TYPE_ROTATION_VECTOR)
            val name = android.hardware.Sensor::class.java.getDeclaredField("mName")
            name.isAccessible = true
            name.set(sensor, "rotation vector")
            shadowOf(manager).addSensor(sensor)
            // the compass also accepts the accelerometer + magnetometer pair
            for (pair in listOf(
                android.hardware.Sensor.TYPE_ACCELEROMETER to "accelerometer",
                android.hardware.Sensor.TYPE_MAGNETIC_FIELD to "magnetometer"
            )) {
                val extra = org.robolectric.util.ReflectionHelpers.newInstance(android.hardware.Sensor::class.java)
                type.setInt(extra, pair.first)
                name.set(extra, pair.second)
                shadowOf(manager).addSensor(extra)
            }
        } catch (e: Exception) {
            println("NO_SENSOR_STUB=" + e.message)
        }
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
    fun shot4Adhkar() {
        val context = prepare()
        val intent = Intent(context, AdhkarChapterActivity::class.java)
            .putExtra(AdhkarChapterActivity.EXTRA_ID, AdhkarRepository.MORNING_EVENING)
            .putExtra(AdhkarChapterActivity.EXTRA_TITLE, "أذكار الصباح والمساء")
        shoot(intent, AdhkarChapterActivity::class.java, "4-adhkar") { activity ->
            activity.findViewById<android.widget.ListView?>(R.id.readerList)?.setSelection(1)
        }
    }

    @Test
    fun shot5TajweedSheet() {
        val context = prepare()
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        shoot(intent, QuranReaderActivity::class.java, "5-tajweed") { activity ->
            val reader = activity as QuranReaderActivity
            reader.openSheet(ReaderSheet.TAB_TAJWEED)
            shadowOf(Looper.getMainLooper()).idle()
            reader.sheetViewForTest()?.translationY = 0f
        }
    }

    @Test
    fun shot6Qibla() {
        prepare()
        shoot(null, QiblaActivity::class.java, "6-qibla") { activity ->
            // a phone that has a compass: the "no sensor" banner belongs to phones that do not
            activity.window.decorView.findViewWithTag<View>("qiblaCompass")
            val compass = findCompass(activity.window.decorView)
            compass?.assumeSensorForTest = true
            // the banner was written in onCreate, before the flag; a phone with a compass has none
            val noSensor = activity.getString(R.string.qibla_no_sensor)
            clearBanner(activity.window.decorView, noSensor)
        }
    }

    @Test
    fun shot7ReadingSettings() {
        val context = prepare()
        val intent = Intent(context, QuranReaderActivity::class.java)
            .putExtra(QuranReaderActivity.EXTRA_SURAH, 2)
            .putExtra(QuranReaderActivity.EXTRA_AYAH, 1)
            .putExtra(QuranReaderActivity.EXTRA_PAGE, QuranPages.pageOf(context, 2, 1))
        shoot(intent, QuranReaderActivity::class.java, "7-settings-sheet") { activity ->
            val reader = activity as QuranReaderActivity
            activity.findViewById<View?>(R.id.chromeHandle)?.visibility = View.GONE
            reader.openSheet(ReaderSheet.TAB_SETTINGS)
            shadowOf(Looper.getMainLooper()).idle()
            reader.sheetViewForTest()?.translationY = 0f
            // the store shot shows the sheet itself, not a page dimmed behind it
            activity.findViewById<View?>(R.id.sheetScrim)?.visibility = View.GONE
        }
    }

    private fun clearBanner(view: View, text: String) {
        if (view is android.widget.TextView && view.text?.toString() == text) {
            view.text = ""
            view.visibility = View.GONE
            return
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) clearBanner(view.getChildAt(i), text)
        }
    }

    private fun findCompass(view: View): com.gprayer.app.ui.views.QiblaCompassView? {
        if (view is com.gprayer.app.ui.views.QiblaCompassView) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                findCompass(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
