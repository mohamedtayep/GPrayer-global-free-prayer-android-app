package com.gprayer.app.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.gprayer.app.R

/**
 * نسخ الآيات ومشاركتها كنص: آية واحدة أو مدى من نفس السورة.
 *
 * الصيغة: كل آية بين ﴿ ﴾ على سطرها، وبعدها سطر واحد فيه اسم السورة والرقم (أو المدى).
 * الأرقام بتمشي على نفس قاعدة [Digits] — عربية هندية في الواجهة العربية.
 */
object AyahShare {

    /** مدى آيات داخل سورة واحدة. `to` = `from` يعني آية واحدة. */
    data class Span(val surah: Int, val from: Int, val to: Int = from) {
        val first: Int get() = minOf(from, to)
        val last: Int get() = maxOf(from, to)
        val isSingle: Boolean get() = first == last
        val isValid: Boolean get() = surah in 1..114 && first >= 1 && last >= first
    }

    fun text(context: Context, span: Span): String {
        if (!span.isValid) return ""
        val verses = ArrayList<String>(span.last - span.first + 1)
        for (ayah in span.first..span.last) {
            val body = QuranDisplay.ayah(context, span.surah, ayah)
            if (body.isNotBlank()) verses.add("﴿" + body.trim() + "﴾")
        }
        if (verses.isEmpty()) return ""
        return verses.joinToString("\n") + "\n— " + footer(context, span)
    }

    /**
     * SPEC: the translation on its own, under the same footer, for a reader who wants the
     * meaning and not the Arabic. Empty when the reader has no translation on the device.
     */
    fun translationText(context: Context, span: Span): String {
        if (!span.isValid) return ""
        val lines = ArrayList<String>(span.last - span.first + 1)
        for (ayah in span.first..span.last) {
            val words = TranslationRepository.ayah(context, span.surah, ayah)
            if (words.isNotBlank()) lines.add(words.trim())
        }
        if (lines.isEmpty()) return ""
        return lines.joinToString("\n") + "\n— " + footer(context, span)
    }

    /** SPEC: the verse and its translation together: the Arabic first, the meaning under it. */
    fun textWithTranslation(context: Context, span: Span): String {
        if (!span.isValid) return ""
        val blocks = ArrayList<String>(span.last - span.first + 1)
        for (ayah in span.first..span.last) {
            val body = QuranDisplay.ayah(context, span.surah, ayah)
            if (body.isBlank()) continue
            val words = TranslationRepository.ayah(context, span.surah, ayah)
            val block = StringBuilder("﴿").append(body.trim()).append("﴾")
            if (words.isNotBlank()) block.append("\n").append(words.trim())
            blocks.add(block.toString())
        }
        if (blocks.isEmpty()) return ""
        return blocks.joinToString("\n") + "\n— " + footer(context, span)
    }

    /**
     * SPEC: the surah's name follows the interface, not the Arabic text alone. Every other part of
     * the share text already changed language; the name was the one piece that stayed Arabic on an
     * English screen. Arabic for an Arabic interface, the Latin name for every other.
     */
    private fun surahName(surah: Int): String {
        val index = (surah - 1).coerceIn(0, QuranMeta.SURAH_COUNT - 1)
        return if (com.gprayer.app.core.LocaleHelper.tag() == "ar") {
            QuranMeta.names.getOrElse(index) { "" }
        } else {
            com.gprayer.app.core.QuranMetaLatin.names.getOrElse(index) { "" }
        }
    }

    /** The one footer every form ends with: the surah's name and the ayah or the range. */
    private fun footer(context: Context, span: Span): String {
        val name = surahName(span.surah)
        return if (span.isSingle) {
            context.getString(R.string.share_ayah_one, name, Digits.of(span.first))
        } else {
            context.getString(
                R.string.share_ayah_range,
                name,
                Digits.of(span.first),
                Digits.of(span.last)
            )
        }
    }

    fun copy(context: Context, span: Span): Boolean = copyText(context, span, text(context, span))

    fun copyTranslation(context: Context, span: Span): Boolean =
        copyText(context, span, translationText(context, span))

    fun copyWithTranslation(context: Context, span: Span): Boolean =
        copyText(context, span, textWithTranslation(context, span))

    private fun copyText(context: Context, span: Span, body: String): Boolean {
        if (body.isEmpty()) return false
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText(surahName(span.surah), body))
        return true
    }

    fun shareText(
        context: Context,
        span: Span,
        chooserTitle: String,
        withTranslation: Boolean = false
    ): Boolean {
        val body = if (withTranslation) textWithTranslation(context, span) else text(context, span)
        if (body.isEmpty()) return false
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return try {
            context.startActivity(Intent.createChooser(send, chooserTitle))
            true
        } catch (e: Exception) {
            false
        }
    }
}
