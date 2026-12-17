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
        val name = QuranMeta.names.getOrElse(span.surah - 1) { "" }
        val footer = if (span.isSingle) {
            context.getString(R.string.share_ayah_one, name, Digits.of(span.first))
        } else {
            context.getString(
                R.string.share_ayah_range,
                name,
                Digits.of(span.first),
                Digits.of(span.last)
            )
        }
        return verses.joinToString("\n") + "\n— " + footer
    }

    fun copy(context: Context, span: Span): Boolean {
        val body = text(context, span)
        if (body.isEmpty()) return false
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        clipboard.setPrimaryClip(
            ClipData.newPlainText(QuranMeta.names.getOrElse(span.surah - 1) { "" }, body)
        )
        return true
    }

    fun shareText(context: Context, span: Span, chooserTitle: String): Boolean {
        val body = text(context, span)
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
