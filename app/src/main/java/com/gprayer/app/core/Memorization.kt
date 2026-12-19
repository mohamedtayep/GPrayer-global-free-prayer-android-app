package com.gprayer.app.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Memorisation, as arithmetic.
 *
 * Three pieces, all of them testable without a device:
 *  - [HifzScheduler] decides when an ayah comes back and how much of it stays hidden;
 *  - [WordHiding] works out which words of an ayah are covered, and what a covered word
 *    looks like on screen;
 *  - [ArabicText] compares what the memoriser wrote with the ayah, ignoring the things
 *    that are not part of knowing it (diacritics, alef shapes, tatweel).
 *
 * SPEC: day 3 - gradual word hiding, offline spaced repetition.
 */

enum class HifzGrade { AGAIN, HARD, GOOD, EASY }

/** One ayah's place in the plan. Everything here is stored on the device. */
data class HifzItem(
    val surah: Int,
    val ayah: Int,
    /** 0 = never recalled on its own, 5 = solid. Index into [HifzScheduler.LADDER]. */
    val strength: Int = 0,
    /** Epoch day the ayah is due again. */
    val dueDay: Long = 0L,
    val lastSeen: Long = 0L,
    val reps: Int = 0,
    val lapses: Int = 0,
    /** Share of the ayah's words covered in practice, 0..100. Rises as it settles. */
    val hidePercent: Int = 40
) {
    val key: String get() = "$surah:$ayah"
}

object HifzScheduler {

    /**
     * Days between reviews, by strength. The first "good" lands a week out, which is what
     * the self test promises on screen: good 7 days, fair 3, weak tomorrow.
     */
    val LADDER = intArrayOf(7, 14, 30, 60, 90)

    const val MIN_HIDE = 20
    const val MAX_HIDE = 100

    /**
     * Applies one review. AGAIN sends the ayah back into the same session and uncovers
     * more of it; EASY jumps two rungs. Nothing here needs a clock or a network: the
     * caller passes today's epoch day, so the result is the same in a test.
     */
    fun review(item: HifzItem, grade: HifzGrade, today: Long): HifzItem {
        val strength = item.strength.coerceIn(0, LADDER.size - 1)
        return when (grade) {
            HifzGrade.AGAIN -> item.copy(
                strength = max(0, strength - 1),
                dueDay = today + 1,
                lastSeen = today,
                reps = item.reps + 1,
                lapses = item.lapses + 1,
                hidePercent = (item.hidePercent - 20).coerceIn(MIN_HIDE, MAX_HIDE)
            )
            HifzGrade.HARD -> item.copy(
                strength = strength,
                dueDay = today + 3,
                lastSeen = today,
                reps = item.reps + 1,
                hidePercent = (item.hidePercent - 10).coerceIn(MIN_HIDE, MAX_HIDE)
            )
            HifzGrade.GOOD -> item.copy(
                strength = min(LADDER.size - 1, strength + 1),
                dueDay = today + max(7, LADDER[strength]),
                lastSeen = today,
                reps = item.reps + 1,
                hidePercent = min(MAX_HIDE, item.hidePercent + 10)
            )
            HifzGrade.EASY -> item.copy(
                strength = min(LADDER.size - 1, strength + 2),
                // SPEC: the wait follows the strength the answer lands on, so an easier answer can
                // never come back sooner than a harder one.
                dueDay = today + LADDER[min(LADDER.size - 1, strength + 2)],
                lastSeen = today,
                reps = item.reps + 1,
                hidePercent = min(MAX_HIDE, item.hidePercent + 20)
            )
        }
    }

    /** The ayahs due today, oldest first, so a short session covers what is slipping. */
    fun due(items: List<HifzItem>, today: Long, limit: Int = 40): List<HifzItem> =
        items.filter { it.dueDay <= today }
            .sortedWith(compareBy({ it.dueDay }, { it.strength }, { it.surah }, { it.ayah }))
            .take(limit)

    /** Share of the plan that has settled (strength 4 or more), 0..100. */
    fun solidPercent(items: List<HifzItem>): Int {
        if (items.isEmpty()) return 0
        val solid = items.count { it.strength >= 4 }
        return (solid * 100.0 / items.size).roundToInt()
    }
}

/** Which words of an ayah are covered, and what a covered word reads as. */
object WordHiding {

    /** The ayah split into words, with any printed ayah marker taken off. */
    fun words(text: String): List<String> =
        text.filterNot { it == '\u06DD' || it == '\u06DE' || it in '\u0660'..'\u0669' }
            .split(' ', '\u00A0', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /**
     * The words to cover for [percent], spread evenly through the ayah so the memoriser
     * never gets a whole run of hidden words or a whole run of visible ones. The first
     * word stays visible: it is the one that starts the ayah off.
     */
    fun hiddenIndexes(count: Int, percent: Int): Set<Int> {
        if (count <= 1 || percent <= 0) return emptySet()
        val wanted = ((count * percent.coerceIn(0, 100)) / 100.0).roundToInt().coerceIn(0, count - 1)
        if (wanted == 0) return emptySet()
        val out = LinkedHashSet<Int>()
        var step = (count - 1).toDouble() / wanted
        var position = step
        while (out.size < wanted && position < count) {
            out.add(position.roundToInt().coerceIn(1, count - 1))
            position += step
            if (step <= 0.0) break
        }
        // Rounding can collide; fill any gap left over from the end.
        var i = count - 1
        while (out.size < wanted && i >= 1) {
            out.add(i)
            i--
        }
        return out
    }

    /**
     * A covered word, shaped like the word it hides: the same number of letters, with the
     * diacritics dropped, so the line keeps its length and the eye keeps its place.
     */
    fun mask(word: String): String {
        val letters = ArabicText.stripMarks(word).count { it != ' ' }
        if (letters <= 0) return "\u25CC"
        return "\u2022".repeat(letters)
    }

    /** The ayah as it reads with [hidden] covered, except the words in [revealed]. */
    fun render(words: List<String>, hidden: Set<Int>, revealed: Set<Int> = emptySet()): String =
        words.mapIndexed { index, word ->
            if (index in hidden && index !in revealed) mask(word) else word
        }.joinToString(" ")
}

/** Comparing what the memoriser wrote with the ayah. */
object ArabicText {

    private const val MARKS = "\u0610\u0611\u0612\u0613\u0614\u0615\u0616\u0617\u0618\u0619\u061A" +
        "\u064B\u064C\u064D\u064E\u064F\u0650\u0651\u0652\u0653\u0654\u0655\u0656\u0657\u0658" +
        "\u0659\u065A\u065B\u065C\u065D\u065E\u065F\u0670\u06D6\u06D7\u06D8\u06D9\u06DA" +
        "\u06DB\u06DC\u06DF\u06E0\u06E1\u06E2\u06E3\u06E4\u06E5\u06E6\u06E7\u06E8\u06EA" +
        "\u06EB\u06EC\u06ED\u0640"

    /** Drops diacritics and tatweel, and unifies the letter shapes people type differently. */
    fun stripMarks(text: String): String {
        val out = StringBuilder(text.length)
        for (ch in text) {
            if (MARKS.indexOf(ch) >= 0) continue
            out.append(ch)
        }
        return out.toString()
    }

    fun normalize(text: String): String {
        val stripped = stripMarks(text)
            .replace('\u0622', '\u0627') // آ
            .replace('\u0623', '\u0627') // أ
            .replace('\u0625', '\u0627') // إ
            .replace('\u0624', '\u0648') // ؤ
            .replace('\u0626', '\u064A') // ئ
            .replace('\u0649', '\u064A') // ى
            .replace('\u0629', '\u0647') // ة
        val collapsed = StringBuilder(stripped.length)
        for (ch in stripped) {
            val keep = ch.isLetterOrDigit()
            if (keep) collapsed.append(ch)
        }
        return collapsed.toString()
    }

    /** True when the two read the same, whatever the diacritics and letter shapes. */
    fun matches(answer: String, expected: String): Boolean =
        normalize(answer) == normalize(expected)

    /** How much of the expected text the answer got right, 0..100, by words. */
    fun score(answer: String, expected: String): Int {
        val a = normalize(expected).length
        if (a == 0) return 0
        val b = normalize(answer).length
        if (b == 0) return 0
        val common = commonPrefix(a = normalize(answer), b = normalize(expected))
        return (common * 100.0 / a).roundToInt().coerceIn(0, 100)
    }

    private fun commonPrefix(a: String, b: String): Int {
        var i = 0
        while (i < a.length && i < b.length && a[i] == b[i]) i++
        return i
    }
}


/**
 * Arabic-Indic digits for the memorisation and recitation screens.
 *
 * The app's shared [Digits] writes Latin digits on purpose; the design for these screens
 * and the review both ask for Arabic-Indic in Arabic. Kept here, in track B's own file, so
 * the merge does not fight over Digits.kt: when the app settles on one convention, this
 * becomes a one-line delegate.
 */
object HifzDigits {
    fun of(number: Int): String = Digits.of(number)

    /** The same conversion over a string that already holds Latin digits, like a date. */
    fun text(value: String): String = Digits.of(value)
}

/**
 * Drawing the self test's ayahs.
 *
 * The memoriser asked for questions from the whole mushaf, not only the passage being
 * worked on: an ayah memorised months ago can turn up next to a new one, which is what
 * tells him whether it is still there. The draw is a plain list of ayahs with no repeats
 * in one session, and it takes a seeded Random so a test can pin it down.
 *
 * SPEC: day 3 - self test questions drawn at random from every ayah.
 */
object HifzDraw {

    data class Spot(val surah: Int, val ayah: Int) {
        val key: String get() = "$surah:$ayah"
    }

    /**
     * [size] distinct ayahs from the 6236, skipping the ones in [avoid] (the ayahs already
     * answered in this session). Returns fewer than asked only when the mushaf cannot
     * supply that many.
     */
    fun session(random: java.util.Random, size: Int, avoid: Set<String> = emptySet()): List<Spot> {
        if (size <= 0) return emptyList()
        val picked = LinkedHashSet<Int>()
        val out = ArrayList<Spot>(size)
        var guard = 0
        while (out.size < size && guard < size * 40) {
            guard++
            val index = 1 + random.nextInt(ReadingPosition.TOTAL_AYAHS)
            if (!picked.add(index)) continue
            val spot = ReadingPosition.at(index)
            val key = "${spot.first}:${spot.second}"
            if (key in avoid) continue
            out.add(Spot(spot.first, spot.second))
        }
        return out
    }

    /** A draw spread over surahs rather than clustered in one, for a longer session. */
    fun spreadSession(random: java.util.Random, size: Int, avoid: Set<String> = emptySet()): List<Spot> {
        if (size <= 0) return emptyList()
        val bySurah = LinkedHashMap<Int, MutableList<Spot>>()
        val drawn = session(random, size * 3, avoid)
        for (spot in drawn) bySurah.getOrPut(spot.surah) { ArrayList() }.add(spot)
        val out = ArrayList<Spot>(size)
        var round = 0
        while (out.size < size) {
            var added = false
            for (list in bySurah.values) {
                if (round < list.size && out.size < size) {
                    out.add(list[round])
                    added = true
                }
            }
            if (!added) break
            round++
        }
        return out
    }
}
