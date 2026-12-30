package com.gprayer.app.core

/**
 * نصوص قصيرة بتتكتب في الكود بدل `strings.xml` (عربي/إنجليزي)، وبتختار حسب لغة الواجهة.
 * السبب: من غير إعادة بناء موارد، ومن غير نص عربي في واجهة إنجليزي.
 */
object Texts {

    /**
     * SPEC: العربية بس هي العربية. قبل كده كان أي لغة غير "en" بتتحسب عربي، فمستخدم فرنسي
     * أو تركي كان بياخد النص العربي بدل نص لغته.
     */
    fun isArabic(): Boolean {
        // الإعداد الفاضي معناه «لغة الجهاز» — قبل كده كان بيرجع false فالنص يطلع إنجليزي
        // («Juz 1») جوه واجهة عربية بالكامل.
        val set = runCatching { Prefs.language }.getOrDefault("")
        if (set.isNotBlank()) return set.startsWith("ar")
        return java.util.Locale.getDefault().language == "ar"
    }

    fun t(ar: String, en: String): String = if (isArabic()) ar else en

    /** «الجزء ٣» / "Juz 3" */
    fun juz(number: String): String = t("الجزء $number", "Juz $number")
}
