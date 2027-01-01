package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.FileOutputStream

/** جولة تانية: شاشات الكتب والأذكار والحديث والحفظ. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Sweep2Test {

    private fun shot(view: View, name: String) {
        val b = Bitmap.createBitmap(360, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.scale(360f / view.width, 720f / view.height)
        view.draw(c)
        FileOutputStream(TestShots.path("s2-$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        b.recycle()
    }

    private fun open(cls: Class<*>, name: String, extra: Intent.() -> Unit = {}) {
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val a = Robolectric.buildActivity(cls as Class<Activity>, Intent(context, cls).apply { extra() }).setup().get()
            shadowOf(Looper.getMainLooper()).idle()
            val root = a.window.decorView
            root.measure(
                View.MeasureSpec.makeMeasureSpec(540, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            )
            root.layout(0, 0, 540, 1080)
            shadowOf(Looper.getMainLooper()).idle()
            shot(root, name)
            println("PROBE OK " + name)
            a.finish()
            shadowOf(Looper.getMainLooper()).idle()
        } catch (e: Throwable) {
            println("PROBE FAIL " + name + " : " + e.javaClass.simpleName + " " + e.message)
        }
    }

    @Test
    fun batch() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context); Prefs.language = "ar"; Prefs.theme = AppTheme.WHITE
        open(com.gprayer.app.ui.AdhkarChapterActivity::class.java, "adhkar-chapter") { putExtra("chapter", 1) }
        open(com.gprayer.app.ui.HadithChapterActivity::class.java, "hadith-chapter")
        open(com.gprayer.app.ui.HadithSearchActivity::class.java, "hadith-search")
        open(com.gprayer.app.ui.BookActivity::class.java, "book-tibb") {
            putExtra(com.gprayer.app.ui.BookActivity.EXTRA_BOOK, com.gprayer.app.ui.BookActivity.TIBB)
        }
        open(com.gprayer.app.ui.MemorizationActivity::class.java, "memorization")
        open(com.gprayer.app.ui.HifzTestActivity::class.java, "hifz-test")
        open(com.gprayer.app.ui.MonthActivity::class.java, "month")
        open(com.gprayer.app.ui.CityPickerActivity::class.java, "city-picker")
        println("PROBE batch done")
    }
}
