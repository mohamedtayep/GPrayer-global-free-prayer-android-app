package com.gprayer.app.core

import android.content.Context

/** One remembrance as the tasbih counts it: the words, how many times, and where it came from. */
data class TasbihDhikr(val text: String, val count: Int, val source: String)

/**
 * قرار محمد (٣٠ ديسمبر): مصدر واحد للأذكار. `adhkar.xz` هو الأصل المعتمد — نفس النص اللي
 * شاشة الأذكار بتقراه بالحرف، ونفس العدّاد اللي فيه (الخانة الأولى في كل سطر). مفيش ملف
 * تاني بيتولّد بالإيد، فمستحيل الصياغة أو العدد يتعارضوا بين شاشتين.
 *
 * الفصول: ٢٧ أذكار الصباح والمساء · ٢٨ أذكار النوم · ٢٥ الأذكار بعد السلام من الصلاة.
 */
object AdhkarSets {

    private const val SLEEP = 28
    private const val AFTER_PRAYER = 25
    private const val SOURCE = "حصن المسلم"

    fun morning(context: Context): List<TasbihDhikr> = set(context, AdhkarRepository.MORNING_EVENING)

    /**
     * المساء من نفس الفصل (قرار محمد ٣٠ ديسمبر): المشتركة + اللي فيها «أمسينا» = ٢١ من ٢٤.
     * التلاتة اللي فيهم «أصبح» بس (١٨ و١٩ و٢٠) صباحية، فمش بتتحسب في المساء.
     */
    fun evening(context: Context): List<TasbihDhikr> =
        set(context, AdhkarRepository.MORNING_EVENING).filterNot { morningOnly(it.text) }

    fun sleep(context: Context): List<TasbihDhikr> = set(context, SLEEP)

    fun afterPrayer(context: Context): List<TasbihDhikr> = set(context, AFTER_PRAYER)

    /** Everything, for the random set: morning, evening, sleep and after-prayer together. */
    fun all(context: Context): List<TasbihDhikr> =
        morning(context) + evening(context) + sleep(context) + afterPrayer(context)

    private val DIACRITICS = Regex("[\\u064B-\\u0652\\u0670\\u06D6-\\u06ED]")

    /** «أصبح» من غير «أمسى» يعني الذكر ده صباحي بس. التشكيل بيتشال قبل المقارنة. */
    private fun morningOnly(text: String): Boolean {
        val bare = DIACRITICS.replace(text, "")
        return bare.contains("أصبح") && !bare.contains("أمسى")
    }

    private fun set(context: Context, chapter: Int): List<TasbihDhikr> =
        runCatching {
            AdhkarRepository.chapter(context, chapter)?.items.orEmpty()
                .filter { it.text.isNotBlank() }
                .map { TasbihDhikr(it.text, it.repeat.coerceAtLeast(1), SOURCE) }
        }.getOrDefault(emptyList())
}
