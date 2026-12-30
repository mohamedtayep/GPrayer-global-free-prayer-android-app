package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.AdhkarChapterActivity
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.MainActivity
import com.gprayer.app.ui.SettingsActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Four more shots for the post: the adhkar, the library, the settings, the times in the dark. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PostShotsTest {

    private val width = 1080
    private val height = 2400

    private fun prepare(theme: AppTheme): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.city = "القاهرة"
        Prefs.cityManual = true
        Prefs.hasLocation = false
        Prefs.lat = 30.0444
        Prefs.lon = 31.2357
        Prefs.method = CalcMethod.EGYPTIAN
        Prefs.methodPickedByHand = true
        Prefs.theme = theme
        Prefs.language = "ar"
        return context
    }

    private fun shoot(intent: Intent?, activity: Class<out Activity>, name: String, before: (Activity) -> Unit = {}) {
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
        File("/tmp/post").mkdirs()
        FileOutputStream("/tmp/post/$name.png").use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun shot7Adhkar() {
        val context = prepare(AppTheme.WHITE)
        val intent = Intent(context, AdhkarChapterActivity::class.java)
            .putExtra(AdhkarChapterActivity.EXTRA_ID, AdhkarRepository.MORNING_EVENING)
            .putExtra(AdhkarChapterActivity.EXTRA_TITLE, "أذكار الصباح والمساء")
        shoot(intent, AdhkarChapterActivity::class.java, "7-adhkar") { activity ->
            activity.findViewById<android.widget.ListView?>(R.id.readerList)?.setSelection(1)
        }
    }

    @Test
    fun shot8Library() {
        prepare(AppTheme.WHITE)
        shoot(null, LibraryActivity::class.java, "8-library")
    }

    @Test
    fun shot9Settings() {
        prepare(AppTheme.WHITE)
        shoot(null, SettingsActivity::class.java, "9-settings")
    }

    @Test
    fun shot10TimesDark() {
        prepare(AppTheme.DARK)
        shoot(null, MainActivity::class.java, "10-times-dark")
    }
}
