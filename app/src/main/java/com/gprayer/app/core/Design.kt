package com.gprayer.app.core

import kotlin.math.abs

/**
 * مقياس التصميم الواحد — المرحلة الأولى من خطة 3.0.0 (البنود ١–٦).
 *
 * كل شاشة بتاخد المسافات والزوايا وأحجام الخط من هنا بدل أرقام مكتوبة في مكانها، عشان
 * الشاشات تبقى على نفس الإيقاع. القيم درجات قليلة ومقصودة: أي رقم جديد لازم يكون واحد منهم.
 */
object Space {
    /** ٢ · ٤ · ٨ · ١٢ · ١٦ · ٢٤ · ٣٢ */
    const val xxs = 2f
    const val xs = 4f
    const val s = 8f
    const val m = 12f
    const val l = 16f
    const val xl = 24f
    const val xxl = 32f

    private val all = floatArrayOf(xxs, xs, s, m, l, xl, xxl)

    /** أقرب درجة في المقياس لرقم قديم — للترحيل التدريجي من غير ما يتغيّر الشكل فجأة. */
    fun snap(value: Float): Float = all.minByOrNull { abs(it - value) } ?: m
}

object Elevation {
    /** ظل خفيف جدًا للكروت — يبان بس كفاصل عن الأرضية */
    const val card = 2f
    /** شيت/ديالوج */
    const val sheet = 8f
}

object Radius {
    /** صف جوه كارت */
    const val row = 14f
    /** كارت */
    const val card = 20f
    /** شيت أو ديالوج */
    const val sheet = 24f
    /** حبّة (pill) */
    const val pill = 999f
}

/**
 * حجم خط التطبيق — ثلاث درجات بس (بند ٦). أي قيمة قديمة محفوظة بتتقرب لأقرب درجة، فمفيش
 * مقاس رابع يقدر يدخل بالغلط.
 */
enum class TextLevel(val scale: Float) {
    SMALL(0.9f),
    NORMAL(1f),
    LARGE(1.15f);

    companion object {
        fun of(scale: Float): TextLevel = values().minByOrNull { abs(it.scale - scale) } ?: NORMAL
        val steps: List<Float> get() = values().map { it.scale }
    }
}
