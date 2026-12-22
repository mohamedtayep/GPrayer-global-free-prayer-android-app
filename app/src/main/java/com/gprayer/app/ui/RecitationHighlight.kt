package com.gprayer.app.ui

import android.view.View
import android.view.ViewGroup
import com.gprayer.app.core.ListeningProgress
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.RecitationController
import com.gprayer.app.core.RecitationState
import com.gprayer.app.ui.views.WrittenPageView

/**
 * Keeps the page in step with the recitation.
 *
 * While the sound runs, the verse being played is washed with the reading tint and the wash
 * moves with the sound, verse by verse. A verse whose own slice reached its end is marked as
 * heard, in a quieter tint that stays on the page. When the recitation reaches a verse that is
 * not on the page in front of the listener, the page turns by itself.
 *
 * The host screen gives it the reader's root, a way to find a verse's page, and a way to turn
 * there; everything else comes from the controller's state, so there is one truth about which
 * verse is playing.
 *
 * SPEC: listening tab - the highlight follows the sound, the page turns on its own.
 */
class RecitationHighlight(
    private val root: ViewGroup,
    private val controller: RecitationController,
    private val pageOf: (surah: Int, ayah: Int) -> Int,
    private val currentPage: () -> Int,
    private val turnTo: (surah: Int, ayah: Int) -> Unit,
    /** The printed pages the reader is looking at right now: one, or two in the spread. */
    private val visiblePages: () -> List<Int> = { listOf(currentPage()) }
) : RecitationController.Listener {

    private val palette = Palette.of(root.context)

    private var playing: Pair<Int, Int>? = null

    fun attach() {
        controller.addListener(this)
        show(controller.state)
    }

    fun detach() {
        controller.removeListener(this)
        playing = null
    }

    override fun onState(state: RecitationState) = show(state)

    /**
     * Paints again from the controller's state. The reader calls it after a page is rebuilt,
     * because a fresh page carries no marks of its own.
     */
    fun refresh() = repaint()

    override fun onAyahFinished(surah: Int, ayah: Int) {
        // SPEC: the recitation no longer tints the page - the sound follows the reader, the page
        // stays as printed. Nothing to mark here.
    }

    /** The page follows the sound; the page itself is never painted over. */
    private fun show(state: RecitationState) {
        val surah = state.surah
        val ayah = state.ayah
        if (surah <= 0 || ayah <= 0 || state.idle || !state.perAyah) return
        val shown = visiblePages().toSet()
        val onScreen = pages().any { it.pageNumber() in shown && it.holdsVerse(surah, ayah) }
        playing = surah to ayah
        if (!onScreen && pageOf(surah, ayah) != currentPage()) {
            // The verse is on a page the listener cannot see: turn to it.
            turnTo(surah, ayah)
            root.postDelayed({ repaint() }, 350L)
        }
    }

    /** After a page is rebuilt: with no wash, this only re-checks the page turn. */
    private fun repaint() {
        show(controller.state)
    }

    private fun pages(): List<WrittenPageView> {
        val out = ArrayList<WrittenPageView>()
        fun walk(view: View) {
            if (view is WrittenPageView) out.add(view)
            if (view is ViewGroup) for (index in 0 until view.childCount) walk(view.getChildAt(index))
        }
        walk(root)
        return out
    }
}
