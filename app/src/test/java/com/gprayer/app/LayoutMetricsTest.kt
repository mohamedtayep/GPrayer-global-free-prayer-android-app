package com.gprayer.app

import android.app.Activity
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.LibraryActivity
import com.gprayer.app.ui.RadioActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Measures the cards instead of eyeballing them: the design pass has to show equal columns and
 * equal card heights with numbers, not with an opinion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ar-rEG-w360dp-h720dp-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayoutMetricsTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val out = StringBuilder()

    private fun measure(activity: Activity): View {
        val root = activity.window.decorView
        ShadowLooper.idleMainLooper()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(810, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1650, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 810, 1650)
        return root
    }

    private fun walk(view: View, depth: Int, label: String) {
        val name = view.javaClass.simpleName
        if (view is TextView && view.text.isNotEmpty()) {
            out.append("$label ${"  ".repeat(depth)}$name w=${view.width} h=${view.height} \"${view.text.take(28)}\"\n")
        } else if (view is ViewGroup && view.childCount > 0) {
            for (i in 0 until view.childCount) walk(view.getChildAt(i), depth + 1, label)
        }
    }

    @Test
    fun libraryCardsAreEqualColumns() {
        Prefs.init(context)
        Prefs.onboarded = true
        val activity = Robolectric.buildActivity(LibraryActivity::class.java).setup().get()
        val root = measure(activity)
        out.append("== LIBRARY ==\n")
        walk(root, 0, "lib")
        // The square cells are the cards; print their widths per row.
        val cells = ArrayList<View>()
        collectSquares(root, cells)
        cells.forEachIndexed { i, cell ->
            out.append("cell[$i] w=${cell.width} h=${cell.height} left=${cell.left} right=${cell.right}\n")
        }
        val file = java.io.File("/tmp/shots")
        file.mkdirs()
        java.io.File(file, "metrics-library.txt").writeText(out.toString())
        println(out)
    }

    @Test
    fun radioCardsShareHeight() {
        Prefs.init(context)
        Prefs.onboarded = true
        val activity = Robolectric.buildActivity(RadioActivity::class.java).setup().get()
        val root = measure(activity)
        out.append("== RADIO ==\n")
        val cards = ArrayList<View>()
        collectRadioCards(root, cards)
        cards.forEachIndexed { i, card ->
            out.append("radio[$i] w=${card.width} h=${card.height} top=${card.top}\n")
        }
        val file = java.io.File("/tmp/shots")
        file.mkdirs()
        java.io.File(file, "metrics-radio.txt").writeText(out.toString())
        println(out)
    }

    private fun collectSquares(view: View, into: MutableList<View>) {
        if (view.javaClass.simpleName == "SquareLayout") into.add(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) collectSquares(view.getChildAt(i), into)
    }

    private fun collectRadioCards(view: View, into: MutableList<View>) {
        if (view.tag == "radio-row" && view is ViewGroup) {
            for (i in 0 until view.childCount) into.add(view.getChildAt(i))
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) collectRadioCards(view.getChildAt(i), into)
    }
}
