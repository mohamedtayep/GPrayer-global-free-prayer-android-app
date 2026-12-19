package com.gprayer.app.core

import com.gprayer.app.R

import android.content.Context

/**
 * One flat index of everything the app contains: screens, the 114 surahs, every
 * hadith book, every adhkar chapter and the sunnah items. The search screen walks it.
 */
object AppIndex {

    const val KIND_SCREEN = 0
    const val KIND_SURAH = 1
    const val KIND_HADITH = 2
    const val KIND_ADHKAR = 3
    const val KIND_SUNNAH = 4

    data class Entry(
        val kind: Int,
        val title: String,
        val subtitle: String,
        val a: String,
        val b: Int
    )

    /** Screens the index can jump to; the labels are looked up per language. */
    private val screenKeys = listOf(
        "prayer", "quran", "library", "qibla", "month", "sunnah",
        "settings", "alarms", "radio", "rate", "index", "tasbih", "khatma", "names", "duas", "zakat", "marks", "hijri", "iqama"
    )

    fun screenKeysPublic(): List<String> = screenKeys

    fun screenTitle(context: android.content.Context, key: String): String =
        context.getString(screenString(key, false))

    fun screenSubtitle(context: android.content.Context, key: String): String =
        context.getString(screenString(key, true))

    /**
     * Direct references, never reflection: R8 removes R.string fields that only a
     * reflective lookup would touch, and the release build then crashed on this screen.
     */
    private fun screenString(key: String, subtitle: Boolean): Int = when (key) {
        "prayer" -> if (subtitle) R.string.index_screen_prayer_sub else R.string.index_screen_prayer
        "quran" -> if (subtitle) R.string.index_screen_quran_sub else R.string.index_screen_quran
        "library" -> if (subtitle) R.string.index_screen_library_sub else R.string.index_screen_library
        "qibla" -> if (subtitle) R.string.index_screen_qibla_sub else R.string.index_screen_qibla
        "month" -> if (subtitle) R.string.index_screen_month_sub else R.string.index_screen_month
        "sunnah" -> if (subtitle) R.string.index_screen_sunnah_sub else R.string.index_screen_sunnah
        "settings" -> if (subtitle) R.string.index_screen_settings_sub else R.string.index_screen_settings
        "alarms" -> if (subtitle) R.string.index_screen_alarms_sub else R.string.index_screen_alarms
        "radio" -> if (subtitle) R.string.index_screen_radio_sub else R.string.index_screen_radio
        "rate" -> if (subtitle) R.string.index_screen_rate_sub else R.string.rate_title
        "index" -> if (subtitle) R.string.index_screen_index_sub else R.string.index_screen_index
        "tasbih" -> if (subtitle) R.string.index_screen_tasbih_sub else R.string.index_screen_tasbih
        "khatma" -> if (subtitle) R.string.index_screen_khatma_sub else R.string.index_screen_khatma
        "names" -> if (subtitle) R.string.index_screen_names_sub else R.string.index_screen_names
        "duas" -> if (subtitle) R.string.index_screen_duas_sub else R.string.index_screen_duas
        "zakat" -> if (subtitle) R.string.index_screen_zakat_sub else R.string.index_screen_zakat
        "marks" -> if (subtitle) R.string.index_screen_marks_sub else R.string.index_screen_marks
        "hijri" -> if (subtitle) R.string.index_screen_hijri_sub else R.string.index_screen_hijri
        "iqama" -> if (subtitle) R.string.index_screen_iqama_sub else R.string.index_screen_iqama
        else -> R.string.index_title
    }

    private var cache: List<Entry>? = null

    fun entries(context: Context): List<Entry> {
        cache?.let { return it }
        val out = ArrayList<Entry>(1200)
        for (key in screenKeys) {
            out.add(Entry(KIND_SCREEN, screenTitle(context, key), screenSubtitle(context, key), key, 0))
        }
        for (i in 0 until QuranMeta.SURAH_COUNT) {
            out.add(
                Entry(
                    KIND_SURAH,
                    context.getString(R.string.surah_title, QuranMeta.name(i + 1)),
                    context.getString(R.string.index_surah_sub, juzOf(i + 1), QuranMeta.ayahCounts[i]),
                    "",
                    i + 1
                )
            )
        }
        for (collection in HadithRepository.collections(context)) {
            out.add(
                Entry(
                    KIND_HADITH,
                    HadithRepository.displayName(context, collection.key, collection.name),
                    context.getString(R.string.index_hadith_sub, collection.count, collection.chapters.size),
                    collection.key,
                    -1
                )
            )
            for (chapter in collection.chapters) {
                out.add(Entry(KIND_HADITH, chapter.title, collection.name, collection.key, chapter.id))
            }
        }
        for (chapter in AdhkarRepository.chapters(context)) {
            out.add(Entry(KIND_ADHKAR, chapter.title, context.getString(R.string.index_adhkar_sub, chapter.items.size), "", chapter.id))
        }
        SunnahContent.nawafil.forEachIndexed { i, item ->
            out.add(Entry(KIND_SUNNAH, item.title, context.getString(R.string.index_screen_sunnah), "nawafil", i))
        }
        SunnahContent.occasions.forEachIndexed { i, item ->
            out.add(Entry(KIND_SUNNAH, item.title, context.getString(R.string.index_screen_sunnah_sub), "occasions", i))
        }
        cache = out
        return out
    }

    private fun juzOf(surah: Int): Int {
        for (j in 0 until QuranMeta.JUZ_COUNT) {
            if (QuranMeta.juzSurah[j] == surah) return j + 1
        }
        var juz = 1
        for (j in 0 until QuranMeta.JUZ_COUNT) {
            if (QuranMeta.juzSurah[j] <= surah) juz = j + 1
        }
        return juz
    }

    fun search(context: Context, query: String, limit: Int = 60): List<Entry> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val words = q.split(' ').filter { it.isNotEmpty() }
        return entries(context)
            .asSequence()
            .map { entry -> entry to score(entry, words) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
            .toList()
    }

    private fun score(entry: Entry, words: List<String>): Int {
        val title = normalize(entry.title)
        val sub = normalize(entry.subtitle)
        var total = 0
        for (word in words) {
            val inTitle = title.contains(word)
            val inSub = sub.contains(word)
            if (!inTitle && !inSub) return 0
            total += if (inTitle) 4 else 1
            if (title.startsWith(word)) total += 3
        }
        return total
    }

    /** Strips diacritics and unifies the letter shapes people type differently. */
    fun normalize(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when (ch) {
                in '\u064B'..'\u065F' -> Unit
                '\u0670', '\u0640' -> Unit
                in '\u06D6'..'\u06ED' -> Unit
                in '\u0610'..'\u061A' -> Unit
                '\u0623', '\u0625', '\u0622', '\u0671' -> sb.append('\u0627')
                '\u0649' -> sb.append('\u064A')
                '\u0629' -> sb.append('\u0647')
                '\u0624' -> sb.append('\u0648')
                '\u0626' -> sb.append('\u064A')
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString().replace('\u0621', '\u0627').trim()
    }
}
