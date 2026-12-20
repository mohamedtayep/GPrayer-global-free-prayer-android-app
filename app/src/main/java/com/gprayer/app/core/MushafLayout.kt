package com.gprayer.app.core

import android.content.Context
import android.util.JsonReader
import org.tukaani.xz.XZInputStream
import java.io.InputStream
import java.io.InputStreamReader

/**
 * The printed Madinah mushaf's own page: which words of which verse stand on each of the 604
 * pages, where each of its fifteen lines breaks, where a surah's band and its basmala stand, and
 * which words end an ayah.
 *
 * The asset is the layout the reader's page numbers already come from, so the reader's page and
 * the printed page are the same page - including the ayahs that sit on a different page than a
 * plain verse count puts them.
 *
 * Read once, kept as packed ints: no object per word and the JSON is not kept. The read runs on
 * its own thread ([prefetch]); a page asked for before it lands is built the flowing way and built
 * again the moment [generation] moves.
 */
class MushafLayout private constructor(
    private val pageFirstLine: IntArray,
    private val lineKind: ByteArray,
    private val lineFirstWord: IntArray,
    private val lineWordCount: IntArray,
    private val lineSurah: IntArray,
    private val words: IntArray,
    private val verseWords: IntArray
) {

    fun has(page: Int): Boolean = page in 1..PAGE_COUNT && pageFirstLine[page] >= 0

    /** The printed page's own line count: fifteen, except on the two pages that hold eight. */
    fun lineCount(page: Int): Int {
        if (!has(page)) return 0
        val from = pageFirstLine[page]
        val to = pageFirstLine[page + 1]
        return if (to > from) to - from else 0
    }

    fun kind(page: Int, line: Int): Int =
        lineKind[pageFirstLine[page] + line].toInt() and KIND_MASK

    /** True when the printed page centres this line instead of justifying it. */
    fun isCentered(page: Int, line: Int): Boolean =
        (lineKind[pageFirstLine[page] + line].toInt() and CENTERED) != 0

    /** The surah a band or a basmala line belongs to; 0 on a text line. */
    fun surahOfLine(page: Int, line: Int): Int = lineSurah[pageFirstLine[page] + line]

    fun wordCount(page: Int, line: Int): Int = lineWordCount[pageFirstLine[page] + line]

    fun word(page: Int, line: Int, index: Int): Int =
        words[lineFirstWord[pageFirstLine[page] + line] + index]

    /**
     * How many words the printed page gives a verse. The app's own text agrees with it everywhere
     * but on the two verses [MushafLayout.JOINED] names, and a verse whose count differs is not
     * mapped: its line would take the wrong marks from that word on.
     */
    fun verseWordCount(surah: Int, ayah: Int): Int {
        if (surah !in 1..114 || ayah < 1 || ayah >= VERSE_SLOT) return 0
        return verseWords[surah * VERSE_SLOT + ayah]
    }

    companion object {

        const val PAGE_COUNT = 604
        const val KIND_TEXT = 0
        const val KIND_BAND = 1
        const val KIND_BASMALA = 2

        private const val ASSET = "content/mushaf_layout_madinah_604.json.xz"

        /** One word is packed: surah, ayah, its index in the verse, and whether it ends the ayah. */
        private const val WORD_MASK = 0x3F
        private const val AYAH_SHIFT = 6
        private const val AYAH_MASK = 0x1FF
        private const val SURAH_SHIFT = 15
        private const val AYAH_END = 1 shl 23

        /** The room one surah's ayahs take in [verseWords]: the longest surah has 286. */
        private const val VERSE_SLOT = 400

        /**
         * SPEC: two ayahs are stored in this app's text with a word the printed page keeps whole -
         * 27:20 "مَالِيَ" and 36:22 "وَمَالِيَ". The layout's references count the printed word, so
         * the split pair is joined before the words are mapped, or every word after it on the line
         * would carry the wrong mark and the wrong colour. The value is the joined word with its
         * marks taken off, which is how the pair is recognised whatever marks the edition carries.
         */
        private val JOINED = mapOf((27 to 20) to "مالي", (36 to 22) to "ومالي")

        /** The printed word this app's text splits in two, marks off; null for every other verse. */
        fun joinedWord(surah: Int, ayah: Int): String? = JOINED[surah to ayah]

        /** A line the printed page centres: the Fatiha's short verses, a surah's last line. */
        private const val CENTERED = 0x10
        private const val KIND_MASK = 0x0F

        // The verse-end flag sits above the surah's own bits, so the surah is read through a
        // mask: without it every word that ends a verse reads as surah 323 and the printed page
        // is refused for the whole book, leaving the reader on the flowing text.
        fun surahOf(word: Int): Int = (word ushr SURAH_SHIFT) and 0xFF
        fun ayahOf(word: Int): Int = (word ushr AYAH_SHIFT) and AYAH_MASK
        fun indexOf(word: Int): Int = word and WORD_MASK
        fun endsAyah(word: Int): Boolean = (word and AYAH_END) != 0

        /**
         * 0 until the layout is read, 1 once it is, -1 when this build carries no layout. It is
         * part of the page cache's key, so a page built before it landed is built again.
         */
        @Volatile
        var generation: Int = 0
            private set

        @Volatile
        private var loaded: MushafLayout? = null

        @Volatile
        private var started = false

        @Volatile
        private var worker: Thread? = null

        /** The layout when it is already read; reading it is [prefetch]'s work, not the frame's. */
        fun forContext(context: Context): MushafLayout? {
            loaded?.let { return it }
            prefetch(context)
            return null
        }

        /** Reads the layout once, off the thread that asked for it. */
        fun prefetch(context: Context) {
            if (started) return
            started = true
            val app = context.applicationContext ?: context
            val thread = Thread({
                val layout = try {
                    open(app)
                } catch (e: Exception) {
                    null
                }
                loaded = layout
                generation = if (layout == null) -1 else 1
            }, "mushaf-layout")
            thread.isDaemon = true
            worker = thread
            thread.start()
        }

        /**
         * The layout, waiting for it when it is still being read. A page that is drawn before the
         * read finishes must not be drawn the flowing way and swapped a moment later, so the first
         * page waits for the read it started; the wait is bounded so a broken asset cannot hang
         * the reader.
         */
        fun await(context: Context, timeoutMs: Long = 1500L): MushafLayout? {
            loaded?.let { return it }
            prefetch(context)
            val thread = worker
            if (thread !== null && thread !== Thread.currentThread()) {
                try {
                    thread.join(timeoutMs)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            loaded?.let { return it }
            // SPEC: the page is either the printed page or it is not, and a background read that
            // has not landed is no reason to hand the reader the flowing text. Read it here, once,
            // on the thread that asked: a hundred kilobytes of xz parses in a few milliseconds,
            // and every page after this one finds it already read.
            synchronized(this) {
                loaded?.let { return it }
                val layout = try {
                    open(context.applicationContext ?: context)
                } catch (e: Exception) {
                    null
                }
                loaded = layout
                generation = if (layout == null) -1 else 1
                return layout
            }
        }

        /**
         * Why the layout could not be read, for a test to say out loud. Empty when it reads.
         * A page that falls back to the flowing text must never be a silent fallback.
         */
        fun probe(context: Context): String {
            val app = context.applicationContext ?: context
            return try {
                val stream = app.assets.open(ASSET)
                val parsed = XZInputStream(stream.buffered()).use { parse(it) }
                if (parsed == null) "the layout parsed to nothing" else ""
            } catch (e: Throwable) {
                "${e::class.java.simpleName}: ${e.message}"
            }
        }

        private fun open(context: Context): MushafLayout? {
            val stream: InputStream = try {
                context.assets.open(ASSET)
            } catch (e: Exception) {
                // SPEC: a missing layout is why a page can come out blank - say so instead of
                // returning null into a screen that then draws nothing.
                android.util.Log.e("GPrayer", "mushaf layout asset missing: $ASSET", e)
                return null
            }
            XZInputStream(stream.buffered()).use { input ->
                return parse(input)
            }
        }

        /**
         * Streams the layout into packed arrays. The file's own order is kept: page, then line,
         * then word, so a page's lines are one contiguous slice and nothing is sorted at read time.
         */
        private fun parse(input: InputStream): MushafLayout? {
            val kinds = ArrayList<Byte>(9400)
            val firstWord = ArrayList<Int>(9400)
            val wordCounts = ArrayList<Int>(9400)
            val surahs = ArrayList<Int>(9400)
            val words = ArrayList<Int>(80000)
            val verseWords = IntArray(115 * VERSE_SLOT)
            val pageFirst = IntArray(PAGE_COUNT + 2) { -1 }
            var pages = 0

            val reader = JsonReader(InputStreamReader(input, Charsets.UTF_8))
            reader.beginObject()
            while (reader.hasNext()) {
                if (reader.nextName() != "pages") {
                    reader.skipValue()
                    continue
                }
                reader.beginArray()
                while (reader.hasNext()) {
                    var page = 0
                    val pKind = ArrayList<Byte>(16)
                    val pFirst = ArrayList<Int>(16)
                    val pCount = ArrayList<Int>(16)
                    val pSurah = ArrayList<Int>(16)
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "p" -> page = reader.nextInt()
                            "lines" -> {
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    var kind = KIND_TEXT
                                    var lineSurah = 0
                                    var start = words.size
                                    var count = 0
                                    val ends = ArrayList<IntArray>(2)
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        when (reader.nextName()) {
                                            "t" -> kind = when (reader.nextString()) {
                                                "band" -> KIND_BAND
                                                "basmala" -> KIND_BASMALA
                                                else -> KIND_TEXT
                                            }
                                            "surah" -> lineSurah = reader.nextInt()
                                            "c" -> if (reader.nextBoolean()) kind = kind or CENTERED
                                            "w" -> {
                                                start = words.size
                                                reader.beginArray()
                                                while (reader.hasNext()) {
                                                    reader.beginArray()
                                                    val s = reader.nextInt()
                                                    val a = reader.nextInt()
                                                    val w = reader.nextInt()
                                                    reader.endArray()
                                                    words.add(
                                                        (s shl SURAH_SHIFT) or
                                                            (a shl AYAH_SHIFT) or
                                                            (w and WORD_MASK)
                                                    )
                                                    if (s in 1..114 && a in 1 until VERSE_SLOT &&
                                                        w > verseWords[s * VERSE_SLOT + a]
                                                    ) {
                                                        verseWords[s * VERSE_SLOT + a] = w
                                                    }
                                                    count++
                                                }
                                                reader.endArray()
                                            }
                                            "e" -> {
                                                reader.beginArray()
                                                while (reader.hasNext()) {
                                                    reader.beginArray()
                                                    val s = reader.nextInt()
                                                    val a = reader.nextInt()
                                                    // The line table ends a verse at its word, so
                                                    // every entry is a triple; the word is not
                                                    // needed here, only the verse it ends.
                                                    if (reader.hasNext()) reader.nextInt()
                                                    reader.endArray()
                                                    ends.add(intArrayOf(s, a))
                                                }
                                                reader.endArray()
                                            }
                                            else -> reader.skipValue()
                                        }
                                    }
                                    reader.endObject()
                                    // The mark belongs to the last word of that verse in this line.
                                    for (pair in ends) {
                                        var k = start + count - 1
                                        while (k >= start) {
                                            val word = words[k]
                                            if (surahOf(word) == pair[0] && ayahOf(word) == pair[1]) {
                                                words[k] = word or AYAH_END
                                                break
                                            }
                                            k--
                                        }
                                    }
                                    pKind.add(kind.toByte())
                                    pFirst.add(start)
                                    pCount.add(count)
                                    pSurah.add(lineSurah)
                                }
                                reader.endArray()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                    if (page in 1..PAGE_COUNT) {
                        pageFirst[page] = kinds.size
                        for (i in pKind.indices) {
                            kinds.add(pKind[i])
                            firstWord.add(pFirst[i])
                            wordCounts.add(pCount[i])
                            surahs.add(pSurah[i])
                        }
                        pages++
                    }
                }
                reader.endArray()
            }
            reader.endObject()

            // A layout missing a page is no layout: the reader falls back rather than show a hole.
            if (pages != PAGE_COUNT) return null
            for (p in 1..PAGE_COUNT) if (pageFirst[p] < 0) return null
            if (kinds.isEmpty()) return null
            pageFirst[PAGE_COUNT + 1] = kinds.size
            return MushafLayout(
                pageFirst,
                kinds.toByteArray(),
                firstWord.toIntArray(),
                wordCounts.toIntArray(),
                surahs.toIntArray(),
                words.toIntArray(),
                verseWords
            )
        }
    }
}
