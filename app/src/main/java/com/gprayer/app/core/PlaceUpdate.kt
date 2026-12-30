package com.gprayer.app.core

/**
 * قرار تبنّي قراءة GPS كمكان المستخدم.
 *
 * SPEC (محمد، ٢٩ ديسمبر): «عايز اختيار المكان التلقائي GPS يكون دقيق».
 * - الوضع التلقائي (`cityManual == false`): كل قراءة بدقة معقولة تتطبّق على طول — **مفيش
 *   شرط مسافة خالص**.
 * - الوضع اليدوي (`cityManual == true`): الـGPS مايلمسش المكان المختار نهائيًا.
 * - فلتر الدقة: قراءة أسوأ من ١٠٠ متر، أو أسوأ بكتير من آخر قراءة مقبولة، بتترفض عشان
 *   المكان ما يرجفش.
 */
object PlaceUpdate {

    /** أقصى دقة مقبولة للقراءة الواحدة (بالمتر). */
    const val MAX_ACCURACY_METERS = 100f

    /** القراءة الجديدة ما تبقاش أسوأ من المحفوظة بأكتر من كده. */
    const val WORSE_FACTOR = 2.5f

    /** هل القراءة دقيقتها كافية؟ (٠ أو أقل = الجهاز مش بيقول دقته، فبنقبلها) */
    fun isAccurate(accuracy: Float, savedAccuracy: Float = 0f): Boolean {
        if (accuracy <= 0f) return true
        if (accuracy > MAX_ACCURACY_METERS) return false
        if (savedAccuracy > 0f && accuracy > savedAccuracy * WORSE_FACTOR) return false
        return true
    }

    /** هل نتبنّى القراءة كمكان المستخدم؟ */
    fun shouldAdopt(accuracy: Float, savedAccuracy: Float = 0f): Boolean {
        if (Prefs.cityManual) return false
        return isAccurate(accuracy, savedAccuracy)
    }
}
