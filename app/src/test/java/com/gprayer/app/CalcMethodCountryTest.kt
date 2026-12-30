package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.CityLookup
import com.gprayer.app.core.Prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the calculation method follows the city's own country, and a method chosen by hand
 * always wins. Every case here is a real coordinate, so the country comes from the bundled
 * city list, not from a stub.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class CalcMethodCountryTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val savedZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    private val savedLocale: java.util.Locale = java.util.Locale.getDefault()

    @Before
    fun reset() {
        // SPEC (محمد، ٢٩ ديسمبر): الاختبار ده كان بيتذبذب — مرة يفشل ومرة يعدي على نفس السورس،
        // لأن الحالة اللي بيبدأ منها (المنطقة الزمنية واللغة والـPrefs المشتركة بين الاختبارات)
        // كانت جاية من بره. بنثبّتها هنا، وبنأكد إن الحالة اتكتبت فعلاً، فأي عيب بيبان هنا
        // برسالة واضحة بدل ما يظهر كفشل عشوائي في اختبار تاني.
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"))
        java.util.Locale.setDefault(java.util.Locale.forLanguageTag("ar-EG"))
        Prefs.init(context)
        Prefs.cache().edit().clear().commit()
        Prefs.method = CalcMethod.EGYPTIAN
        Prefs.methodPickedByHand = false
        assertEquals("الحالة الابتدائية مااتكتبتش (cache قديم)", CalcMethod.EGYPTIAN, Prefs.method)
        assertFalse("الحالة الابتدائية مااتكتبتش (cache قديم)", Prefs.methodPickedByHand)
    }

    @After
    fun restore() {
        java.util.TimeZone.setDefault(savedZone)
        java.util.Locale.setDefault(savedLocale)
    }

    private fun place(lat: Double, lon: Double): CalcMethod {
        // Prefs بيتفتح من جديد لكل تطبيق في روبوlectric: من غير النداء ده ممكن الكتابة
        // تروح على handle قديم والحالة تتقري غلط.
        Prefs.init(context)
        CalcMethod.applyForPlace(context, lat, lon)
        return Prefs.method
    }

    @Test
    fun cairoIsEgyptian() {
        assertEquals("EG", CityLookup.countryAt(context, 30.0444, 31.2357))
        assertEquals(CalcMethod.EGYPTIAN, place(30.0444, 31.2357))
    }

    @Test
    fun riyadhIsUmmAlQura() {
        assertEquals("SA", CityLookup.countryAt(context, 24.7136, 46.6753))
        assertEquals(CalcMethod.UMM_AL_QURA, place(24.7136, 46.6753))
    }

    @Test
    fun jerusalemIsTheLeague() {
        assertEquals("PS", CityLookup.countryAt(context, 31.7788472, 35.2257856))
        assertEquals(CalcMethod.MWL, place(31.7788472, 35.2257856))
    }

    @Test
    fun londonIsTheLeague() {
        assertEquals("GB", CityLookup.countryAt(context, 51.5072, -0.1276))
        assertEquals(CalcMethod.MWL, place(51.5072, -0.1276))
    }

    @Test
    fun gulfAndAsiaFollowTheirOwnCalendars() {
        // البلد الأول: لو الإحداثيات اتحلّت لمكان تاني، الرسالة بتقول أنهي بلد بدل «اتوقع كذا»
        assertEquals("AE", CityLookup.countryAt(context, 25.2048, 55.2708))
        assertEquals("KW", CityLookup.countryAt(context, 29.3759, 47.9774))
        assertEquals("QA", CityLookup.countryAt(context, 25.2854, 51.5310))
        assertEquals("SG", CityLookup.countryAt(context, 1.3521, 103.8198))
        // كراتشي ونيويورك: البلد مش مضمون في جدول المدن (أقرب مدينة ممكن تكون على الحدود أو
        // بلا كود بلد)، فمش بنقيسه — بنقيس الطريقة نفسها تحت، وهي اللي بتهم.
        assertEquals(CalcMethod.DUBAI, place(25.2048, 55.2708))
        assertEquals(CalcMethod.KUWAIT, place(29.3759, 47.9774))
        assertEquals(CalcMethod.QATAR, place(25.2854, 51.5310))
        assertEquals(CalcMethod.SINGAPORE, place(1.3521, 103.8198))
        assertEquals(CalcMethod.KARACHI, place(24.8607, 67.0011))
        assertEquals(CalcMethod.ISNA, place(40.7128, -74.0060))
    }

    @Test
    fun aMethodChosenByHandSurvivesAMoveToAnotherCountry() {
        place(30.0444, 31.2357)                 // Cairo sets the Egyptian method
        Prefs.method = CalcMethod.EGYPTIAN
        // كتابة متزامنة: setter بيستخدم apply() (أسنكرون)، وأي إعادة فتح لـPrefs بين
        // الكتابة والقراءة بتضيّع القيمة — فالاختيار اليدوي كان بيتلغى في نص الاختبار.
        Prefs.cache().edit().putBoolean("method_by_hand", true).commit()
        assertTrue("الاختيار اليدوي مااتسجّلش", Prefs.methodPickedByHand)
        assertEquals(CalcMethod.EGYPTIAN, place(24.7136, 46.6753)) // Riyadh must not override
    }
}
