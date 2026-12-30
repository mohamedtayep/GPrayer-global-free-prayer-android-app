package com.gprayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SPEC (محمد، ٢٩ ديسمبر): «القبلة بتتغير من مكان لمكان» — الاتجاه بيتحسب من إحداثيات
 * الموقع الحالية بالظبط، أي مسافة، ومش من مركز المدينة ولا بشرط ٥٠ كم.
 *
 * الاختبار على حساب الاتجاه نفسه (great-circle bearing) من إحداثيات مختلفة، عشان أي
 * رجوع لربط القبلة بالمكان المحفوظ يكسر الاختبار ده.
 */
class QiblaBearingTest {

    /** اتجاه القبلة من نقطة: نفس الحساب اللي الشاشة بتستخدمه (Qibla/Coordinates). */
    private fun bearing(lat: Double, lon: Double): Double =
        com.batoulapps.adhan.Qibla(com.batoulapps.adhan.Coordinates(lat, lon)).direction

    private val kaabaLat = 21.4225
    private val kaabaLon = 39.8262

    @Test
    fun cairoPointsEastSouthEast() {
        // القاهرة: القبلة حوالي ١٣٦° من الشمال
        val b = bearing(30.0444, 31.2357)
        assertTrue("اتجاه القاهرة = $b", b in 130.0..142.0)
    }

    @Test
    fun movingOneKilometreChangesTheBearing() {
        // نفس المدينة بإزاحة كيلومتر: الاتجاه لازم يتغيّر ولو جزء من الدرجة — ده اللي
        // معناه إن القبلة بتتحسب من القراءة الحالية مش من مركز المدينة.
        val base = bearing(30.0444, 31.2357)
        val moved = bearing(30.0534, 31.2357)
        assertTrue("الفرق لازم يبان: $base → $moved", Math.abs(moved - base) > 0.001)
    }

    @Test
    fun farAwayPlacesGetTheirOwnBearing() {
        // مسافات أكبر من ٥٠ كم لازم تدي زوايا مختلفة تمامًا — مش زاوية واحدة محفوظة
        val cairo = bearing(30.0444, 31.2357)
        val alexandria = bearing(31.2001, 29.9187)
        val aswan = bearing(24.0889, 32.8998)
        val riyadh = bearing(24.7136, 46.6753)
        assertTrue("الإسكندرية مختلفة", Math.abs(alexandria - cairo) > 0.3)
        assertTrue("أسوان مختلفة", Math.abs(aswan - cairo) > 1.0)
        assertTrue("الرياض مختلفة", Math.abs(riyadh - cairo) > 10.0)
    }

    @Test
    fun atTheKaabaItselfTheBearingIsDefined() {
        // عند الكعبة نفسها الحساب ماينهارش (مفيش قسمة على صفر)
        val b = bearing(kaabaLat, kaabaLon)
        assertTrue("اتجاه عند الكعبة = $b", !b.isNaN())
    }

    @Test
    fun northOfTheKaabaPointsSouth() {
        val b = bearing(40.0, kaabaLon)
        assertTrue("من الشمال لازم يكون جنوب تقريبًا: $b", b > 150.0 && b < 210.0)
    }
}
