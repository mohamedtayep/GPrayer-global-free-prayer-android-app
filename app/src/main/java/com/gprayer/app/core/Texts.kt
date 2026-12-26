package com.gprayer.app.core

/**
 * نصوص قصيرة بتتكتب في الكود بدل `strings.xml` (عربي/إنجليزي)، وبتختار حسب لغة الواجهة.
 * السبب: من غير إعادة بناء موارد، ومن غير نص عربي في واجهة إنجليزي.
 */
object Texts {

    fun isArabic(): Boolean = Prefs.language != "en"

    fun t(ar: String, en: String): String = if (isArabic()) ar else en

    /** «الجزء ٣» / "Juz 3" */
    fun juz(number: String): String = t("الجزء $number", "Juz $number")
}
