package com.gprayer.app.core

/**
 * SPEC: the user's decision (19 Dec) - the counter and the remembrances are one screen. A session
 * walks a chapter's dhikr in order: the text is on screen, the count is the dhikr's own repeat
 * from the hadith, and reaching it moves to the next dhikr by itself.
 *
 * The state is plain data, so the rule can be tested without a screen: a dhikr is done at its
 * repeat, and the last dhikr ends the chapter instead of wrapping round.
 */
class TasbihSession(
    val chapterId: Int,
    val items: List<DhikrItem>,
    startIndex: Int = 0
) {
    var index: Int = startIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        private set

    /** How many times the dhikr on screen has been counted. */
    var done: Int = 0
        private set

    /** True when the last dhikr of the chapter has been finished. */
    var finished: Boolean = false
        private set

    val current: DhikrItem? get() = items.getOrNull(index)
    val text: String get() = current?.text.orEmpty()

    /** The repeat the hadith gives; a missing or zero repeat still means once. */
    val target: Int get() = (current?.repeat ?: 1).coerceAtLeast(1)

    /** True at the count that finishes this dhikr. */
    val reachedTarget: Boolean get() = done >= target

    /** One tap. Returns true when that tap finished the dhikr and moved on. */
    fun tap(): Boolean {
        if (finished) return false
        done++
        if (done < target) return false
        return advance()
    }

    /** Moves to the next dhikr; at the end the session is finished and stays on the last one. */
    fun advance(): Boolean {
        if (index >= items.size - 1) {
            finished = true
            return true
        }
        index++
        done = 0
        return true
    }

    fun reset() {
        done = 0
        finished = false
    }
}
