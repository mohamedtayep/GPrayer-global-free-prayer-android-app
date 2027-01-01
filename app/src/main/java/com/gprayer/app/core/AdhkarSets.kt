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

    /**
     * تصحيحات العدد (بلاغ محمد، ٢ يناير: «العدد المكتوب جنب ذكر غلط»).
     *
     * المصدر `adhkar.xz` فيه الخانة الأولى عدد التكرار، وبعض الأذكار جوّه نصها بيقول
     * «ثلاثاً» والخانة فيها ١ — فالعدّاد بيقول «تُقال مرة» والذكر نفسه بيطلب تلاتة.
     * المحتوى نفسه مش بيتلمس (قرار محمد): التصحيح هنا، بمطابقة نص الذكر، ومكتوب صريح
     * عشان أي حد يراجع الأرقام يلاقي السبب.
     */
    private val COUNT_FIXES: List<Pair<String, Int>> = listOf(
        // أذكار بعد السلام: «أستغفر الله (ثلاثاً) اللهم أنت السلام…»
        "اللهم أنت السلام" to 3,
        // أذكار بعد السلام: «لا إله إلا الله وحده… [ثلاثاً] اللهم لا مانع لما أعطيت…»
        "لا مانع لما أعطيت" to 3,
        // أذكار النوم: «سبحان الله (٣٣) والحمد لله (٣٣) والله أكبر (٣٤)» — الخانة كانت ١،
        // والعدّاد بيقف على ٣٣ زي أول تسبيحتين في السنة.
        "والله أكبر (أربعاً وثلاثين)" to 33
    )

    private fun fixedCount(text: String, raw: Int): Int {
        val bare = DIACRITICS.replace(text, "")
        for ((needle, count) in COUNT_FIXES) {
            if (bare.contains(DIACRITICS.replace(needle, ""))) return count
        }
        return raw.coerceAtLeast(1)
    }

    private fun set(context: Context, chapter: Int): List<TasbihDhikr> =
        runCatching {
            AdhkarRepository.chapter(context, chapter)?.items.orEmpty()
                .filter { it.text.isNotBlank() }
                .map { TasbihDhikr(it.text, fixedCount(it.text, it.repeat), SOURCE) }
        }.getOrDefault(emptyList())
}
