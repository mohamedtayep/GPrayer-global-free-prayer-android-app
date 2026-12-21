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

    /** The verse being played: a wash strong enough to follow with the eye. */
    /** The verse being recited is washed hard enough to follow; a heard verse only whispers. */
    private val playingTint: Int get() = wash(palette.gold, 0x4D)

    /** A verse already heard: the same wash, quiet enough to leave the letters alone. */
    private val heardTint: Int get() = wash(palette.gold, 0x0F)

    /**
     * SPEC: a wash is a colour with an alpha in its top byte. Written the other way round it is a
     * transparent colour that paints nothing, which is how the verse never looked washed.
     */
    private fun wash(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0, 255)) shl 24)

    fun attach() {
        controller.addListener(this)
        show(controller.state)
    }

    fun detach() {
        controller.removeListener(this)
        for (view in pages()) view.clearHighlight()
        playing = null
    }

    override fun onState(state: RecitationState) = show(state)

    /**
     * Paints again from the controller's state. The reader calls it after a page is rebuilt,
     * because a fresh page carries no marks of its own.
     */
    fun refresh() = repaint()

    override fun onAyahFinished(surah: Int, ayah: Int) {
        // The controller has already written it to ListeningProgress; the page only redraws.
        for (view in pages()) view.markListened(surah, ayah, heardTint)
    }

    /** Where the wash goes for the state the controller is in now. */
    private fun show(state: RecitationState) {
        val surah = state.surah
        val ayah = state.ayah
        // A surah with no usable cut plays whole: nothing is highlighted verse by verse,
        // because a wash on the wrong verse is worse than none.
        if (surah <= 0 || ayah <= 0 || state.idle || !state.perAyah) {
            clearPlaying()
            return
        }
        val views = pages()
        // A page the reader cannot see is not on screen, even when the pager has it laid out:
        // counting it left the wash on a page behind the one in front of the reader and the
        // recitation never turned the page.
        val shown = visiblePages().toSet()
        var onScreen = false
        for (view in views) {
            if (view.pageNumber() in shown && view.holdsVerse(surah, ayah)) {
                view.highlightVerse(surah, ayah, playingTint)
                onScreen = true
            } else {
                view.clearHighlight()
            }
        }
        playing = surah to ayah
        if (!onScreen && pageOf(surah, ayah) != currentPage()) {
            // The verse is on a page the listener cannot see: turn to it, then paint again
            // once the new page has been laid out.
            turnTo(surah, ayah)
            root.postDelayed({ repaint() }, 350L)
        }
    }

    /** Redraws the verse being played and every verse already heard in that surah. */
    private fun repaint() {
        val state = controller.state
        show(state)
        if (state.surah in 1..QuranMeta.SURAH_COUNT) paintHeard(state.surah)
    }

    private fun paintHeard(surah: Int) {
        val flags = ListeningProgress.listened(root.context, Prefs.quranReciter, surah)
        val views = pages()
        for (index in flags.indices) {
            if (!flags[index]) continue
            for (view in views) view.markListened(surah, index + 1, heardTint)
        }
    }

    private fun clearPlaying() {
        if (playing == null) return
        for (view in pages()) view.clearHighlight()
        playing = null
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
