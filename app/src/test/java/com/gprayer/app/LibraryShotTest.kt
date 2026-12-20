package com.gprayer.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.LibraryActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** The library after the mushaf-index card was removed: a fresh render, and the card count. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryShotTest {

    @Test
    fun libraryAfterTheCardWasRemoved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.onboarded = true
        val controller = Robolectric.buildActivity(LibraryActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val root = controller.get().window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(810, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1650, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 810, 1650)
        val bitmap = Bitmap.createBitmap(810, 1650, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        File("/tmp/shots").mkdirs()
        FileOutputStream(File("/tmp/shots/05-library-after.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val labels = ArrayList<String>()
        collect(root, labels)
        println("LIBRARY labels: " + labels.joinToString(" | "))
        println("LIBRARY quran card present: " + labels.any { it.contains("فهرس") })
    }

    private fun collect(view: View, out: ArrayList<String>) {
        if (view is TextView && view.visibility == View.VISIBLE && view.text.isNotBlank()) out.add(view.text.toString())
        if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i), out)
    }
}
