package com.gprayer.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SPEC (محمد، ٢٩ ديسمبر): «اختيار المكان التلقائي GPS يكون دقيق».
 * - الوضع التلقائي: أي قراءة دقيقة تتطبّق، مفيش شرط مسافة.
 * - الوضع اليدوي: الـGPS مايلمسش المكان.
 * - قراءة سيئة أو أسوأ بكتير من المحفوظة تترفض.
 */
class PlaceUpdateTest {

    @Test
    fun aGoodFixIsAccurate() {
        assertTrue(com.gprayer.app.core.PlaceUpdate.isAccurate(12f))
        assertTrue(com.gprayer.app.core.PlaceUpdate.isAccurate(100f))
    }

    @Test
    fun aPoorFixIsRejected() {
        assertFalse(com.gprayer.app.core.PlaceUpdate.isAccurate(101f))
        assertFalse(com.gprayer.app.core.PlaceUpdate.isAccurate(2500f))
    }

    @Test
    fun aFixMuchWorseThanTheSavedOneIsRejected() {
        // المحفوظ كان ١٠ متر، الجديدة ٦٠ متر: مسموح (≤ ١٠٠ و ≤ ٢٥ متر؟ لأ) — ٦٠ > ٢٥ فمرفوضة
        assertFalse(com.gprayer.app.core.PlaceUpdate.isAccurate(60f, savedAccuracy = 10f))
        // ٢٠ متر مع محفوظ ١٠ متر: مقبولة
        assertTrue(com.gprayer.app.core.PlaceUpdate.isAccurate(20f, savedAccuracy = 10f))
    }

    @Test
    fun unknownAccuracyIsAccepted() {
        // الجهاز مش بيقول دقته: منرفضهاش عشان الحاجة ما تعلقش
        assertTrue(com.gprayer.app.core.PlaceUpdate.isAccurate(0f))
        assertTrue(com.gprayer.app.core.PlaceUpdate.isAccurate(-1f))
    }

    @Test
    fun thereIsNoDistanceRuleAnyMore() {
        // الدالة بقت بتاخد دقة القراءة بس — مفيش lat/lon ولا مسافة
        val methods = com.gprayer.app.core.PlaceUpdate::class.java.methods.map { it.name }
        assertTrue(methods.contains("shouldAdopt"))
        val params = com.gprayer.app.core.PlaceUpdate::class.java.methods
            .first { it.name == "shouldAdopt" }.parameterTypes.map { it.name }
        assertTrue("shouldAdopt لازم تاخد دقة بس: $params", params.none { it == "double" })
    }
}
