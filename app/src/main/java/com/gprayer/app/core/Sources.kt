package com.gprayer.app.core

import android.content.Context
import com.gprayer.app.R

/** One source the app ships, with the licence it comes under and where it came from. */
data class SourceRow(val name: String, val licence: String, val url: String)

/**
 * SPEC: the index carries a references tab, and settings carries the full licences screen.
 * Both read this one list, so the count on the settings row can never disagree with what
 * is actually shipped.
 */
object Sources {

    data class Group(val title: String, val rows: List<SourceRow>)

    private fun row(name: String, licence: String, url: String) = SourceRow(name, licence, url)

    /**
     * ترجمات معاني القرآن: الإسناد بيتقرأ من `translations_licences.json` نفسه، مش مكتوب بالإيد،
     * فأي ترجمة تتضاف تظهر بترخيصها لوحدها (شرط QuranEnc وTanzil: ذكر المترجم والمصدر).
     */
    private fun translationRows(context: Context): List<SourceRow> {
        val out = ArrayList<SourceRow>()
        val text = runCatching { Assets.text(context, "translations_licences.json") }.getOrNull() ?: return out
        val root = runCatching { org.json.JSONObject(text) }.getOrNull() ?: return out
        root.optJSONArray("licences")?.let { terms ->
            for (i in 0 until terms.length()) {
                val t = terms.optJSONObject(i) ?: continue
                out.add(row(t.optString("name"), t.optString("terms_ar").take(90).ifBlank { t.optString("terms_en").take(90) }, t.optString("url")))
            }
        }
        val items = root.optJSONArray("translations") ?: return out
        for (i in 0 until items.length()) {
            val t = items.optJSONObject(i) ?: continue
            val language = t.optString("language_ar").ifBlank { t.optString("language_en") }
            val translator = t.optString("translator")
            val publisher = t.optString("publisher").take(70)
            val source = t.optString("source_name")
            val licence = t.optString("licence_name")
            val url = t.optString("licence_url").ifBlank { t.optString("source_url") }
            val licenceText = listOf(licence, source, publisher).filter { it.isNotBlank() }.joinToString(" · ")
            out.add(row("$language — $translator", licenceText, url))
        }
        return out
    }

    fun groups(context: Context): List<Group> = listOf(
        Group(
            context.getString(R.string.lic_code),
            listOf(
                row("Adhan Java 1.2.1", "MIT", "https://github.com/batoulapps/adhan-java"),
                row("Kotlin standard library 1.8.22", "Apache-2.0", "https://kotlinlang.org"),
                row("AndroidX Core KTX 1.9.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx"),
                row("AndroidX AppCompat 1.6.1", "Apache-2.0", "https://developer.android.com/jetpack/androidx"),
                row("AndroidX ViewPager2 1.0.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx"),
                row("XZ for Java 1.9", "Public domain", "https://tukaani.org/xz/java.html"),
                row(
                    "desugar_jdk_libs 2.0.3",
                    "GPL-2.0 with Classpath Exception",
                    "https://developer.android.com/studio/write/java8-support"
                )
            )
        ),
        Group(
            context.getString(R.string.lic_fonts),
            listOf(
                row("Tajawal (Boutros)", "SIL Open Font License 1.1", "https://github.com/google/fonts/tree/main/ofl/tajawal"),
                row("Amiri (Khaled Hosny)", "SIL Open Font License 1.1", "https://github.com/google/fonts/tree/main/ofl/amiri"),
                row("Scheherazade New (SIL)", "SIL Open Font License 1.1", "https://github.com/google/fonts/tree/main/ofl/scheherazadenew")
            )
        ),
        Group(
            context.getString(R.string.lic_text),
            listOf(
                // The reader shows the KFGQPC Uthmanic text; Tanzil is only the simplified search text.
                row(context.getString(R.string.lic_quran_mushaf), "KFGQPC Uthmanic Hafs", "https://qurancomplex.gov.sa"),
                row(context.getString(R.string.lic_quran_search), "Tanzil simple — CC BY 3.0", "https://tanzil.net"),
                row(context.getString(R.string.lic_surah_names), "Tanzil quran-data — CC BY 3.0", "https://tanzil.net/download/"),
                row(
                    context.getString(R.string.lic_pages),
                    "KFGQPC Madani mushaf — مجمع الملك فهد لطباعة المصحف الشريف",
                    "https://qurancomplex.gov.sa"
                ),

                row(context.getString(R.string.lic_hadith), "Unlicense / public domain", "https://github.com/fawazahmed0/hadith-api"),
                row(context.getString(R.string.lic_adhkar), "Hisn al-Muslim — hisnmuslim.com", "https://hisnmuslim.com"),
                row(context.getString(R.string.lic_cities), "GeoNames — CC BY 4.0", "https://www.geonames.org"),
                // الكتب الخمسة: نصوص كاملة مش PDF، والحواشي والتحقيقات مش مضمّنة
                row(
                    "السيرة النبوية لابن هشام — ملك عام (تحقيق: مصطفى السقا، إبراهيم الأبياري، عبد الحفيظ الشلبي)",
                    context.getString(R.string.lic_public_domain),
                    "https://turath.io/book/23833"
                ),
                row(
                    "قصص الأنبياء لابن كثير — ويكي مصدر، CC BY-SA 4.0",
                    "CC BY-SA 4.0",
                    "https://ar.wikisource.org/wiki/قصص_الأنبياء_لابن_كثير"
                ),
                row(
                    "سير الصحابة من الاستيعاب لابن عبد البر — ملك عام (تحقيق: علي محمد البجاوي)",
                    context.getString(R.string.lic_public_domain),
                    "https://turath.io/book/1499"
                ),
                row(
                    "أمهات المؤمنين من الطبقات لابن سعد — ملك عام (تحقيق: د. محمد عبد القادر عطا)",
                    context.getString(R.string.lic_public_domain),
                    "https://turath.io/book/146"
                ),
                row(
                    context.getString(R.string.lic_books_note),
                    context.getString(R.string.lic_public_domain),
                    ""
                ),
                // تدقيق المحتوى (٣٠ ديسمبر): أربعة مصادر كانت مشحونة ومستخدمة ومش مكتوبة هنا
                row(
                    "التفسير الميسر — مجمع الملك فهد لطباعة المصحف الشريف",
                    "quranpedia.net — نسخة 2026-08-10 · مجاني للاستخدام داخل التطبيقات",
                    "https://quranpedia.net"
                ),
                row(
                    "أسباب نزول القرآن — الواحدي",
                    "quranpedia.net — نسخة 2026-08-10 · نص تراثي (ملك عام)",
                    "https://quranpedia.net"
                ),
                row(
                    "معاني الكلمات",
                    "quranpedia.net 2026-12-16 · الجذور: qawlat.com — CC BY 4.0",
                    "https://quranpedia.net"
                ),
                row(
                    "تشكيل أحكام التجويد",
                    "quran-tajweed corpus 0.5.0 — CC BY 4.0",
                    "https://github.com/quran-ws/quran-tajweed"
                ),
                row(
                    context.getString(R.string.lic_names),
                    context.getString(R.string.lic_public_domain),
                    "https://en.wikipedia.org/wiki/Names_of_God_in_Islam"
                )
            )
        ),
        // شرط ترخيص مش اختياري: كل ترجمة باسم مترجمها ومصدرها ورابط ترخيصها
        Group(context.getString(R.string.lic_translations), translationRows(context)),
        // تسجيلات الأذان اللي محمد بعتها بنفسه: الاسم والمصدر بس، من غير أي ادعاء ترخيص
        Group(
            context.getString(R.string.lic_audio),
            listOf(
                row(
                    context.getString(R.string.lic_adhan_supplied),
                    "",
                    ""
                )
            )
        ),
        Group(
            context.getString(R.string.lic_radio),
            listOf(
                row(context.getString(R.string.radio_cairo), context.getString(R.string.lic_stream), "https://stream.radiojar.com/8s5u5tpdtwzuv"),
                row(context.getString(R.string.radio_makkah), context.getString(R.string.lic_stream), "https://stream.radiojar.com/0tpy1h0kxtzuv"),
                row(context.getString(R.string.radio_sunnah), context.getString(R.string.lic_stream), "https://radiosunna.radioca.st/stream"),
                row(context.getString(R.string.lic_radio_qurango), context.getString(R.string.lic_stream), "https://qurango.net/radio/roqiah")
            )
        ),
        Group(
            context.getString(R.string.lic_icons),
            listOf(
                row("Material Design Icons", "Apache-2.0", "https://github.com/google/material-design-icons"),
                row(
                    context.getString(R.string.lic_app_icon),
                    context.getString(R.string.lic_public_domain),
                    "https://commons.wikimedia.org/wiki/File:Muhammad_Seal.svg"
                )
            )
        )
    )

    fun count(context: Context): Int = groups(context).sumOf { it.rows.size }
}
