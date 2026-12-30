package com.gprayer.app.core

import java.net.URLEncoder

/**
 * SPEC: we ship no commentary book and have no licence for one. "Explain this hadith" opens
 * the hadith encyclopedia online instead, searched by the hadith's own opening words — and the
 * app says so before it leaves, so nobody thinks the explanation is bundled offline.
 */
object HadithExplain {

    const val SITE = "https://dorar.net/hadith/search?q="

    /** How much of the hadith to search with: enough to be specific, short enough for a URL. */
    private const val QUERY_CHARS = 60

    fun url(hadith: String): String {
        val clean = hadith.replace(Regex("\\s+"), " ").trim().take(QUERY_CHARS)
        return SITE + URLEncoder.encode(clean, "UTF-8")
    }
}
