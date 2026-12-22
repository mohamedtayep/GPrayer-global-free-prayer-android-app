package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.TasbihActivity
import com.gprayer.app.ui.views.TasbihBeadsView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** The tasbih as the app draws it: the chain, the tassel, the dhikr inside it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TasbihShotTest {

    private val width = 1080
    private val height = 2400
    private val out = File("/tmp/tasbih")

    private fun prepare(theme: AppTheme, bead: Int, round: Int, dhikr: Int, target: Int) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        Prefs.theme = theme
        Prefs.language = "ar"
        Prefs.tasbihBead = bead
        Prefs.tasbihRound = round
        Prefs.tasbihDhikr = dhikr
        Prefs.tasbihTarget = target
    }

    private fun shot(activity: Activity, name: String) {
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        out.mkdirs()
        FileOutputStream(File(out, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tap(view: View, x: Float, y: Float) {
        val down = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis() + 40, MotionEvent.ACTION_UP, x, y, 0)
        view.dispatchTouchEvent(down)
        view.dispatchTouchEvent(up)
        down.recycle()
        up.recycle()
    }

    @Test
    fun drawsTheChainInBothThemes() {
        prepare(AppTheme.DARK, 7, 1, 0, 99)
        val night = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        shot(night, "tasbih-night.png")

        prepare(AppTheme.WHITE, 7, 1, 0, 99)
        val day = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        shot(day, "tasbih-light.png")
        assertTrue(File(out, "tasbih-night.png").length() > 0)
    }

    @Test
    fun aTapTurnsTheChainOneBeadAndRemembersIt() {
        prepare(AppTheme.DARK, 4, 1, 0, 33)
        val activity = Robolectric.buildActivity(TasbihActivity::class.java).setup().get()
        val beads = activity.findViewById<TasbihBeadsView>(R.id.beads)
        val root = activity.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        assertEquals(4, beads.count)
        tap(beads, width / 2f, height * 0.70f)
        assertEquals(5, beads.count)
        assertEquals(5, Prefs.tasbihBead)
        // the eleventh bead is one of the two dividers: the chain keeps counting past it
        tap(beads, width / 2f, height * 0.70f)
        assertEquals(6, beads.count)
    }
}
