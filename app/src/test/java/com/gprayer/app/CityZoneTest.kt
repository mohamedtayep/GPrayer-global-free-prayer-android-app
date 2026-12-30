package com.gprayer.app

import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimeZones
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.TimeZone

/**
 * المواقيت لازم تكون بتوقيت المدينة، مش بتوقيت الجهاز:
 * الجهاز هنا متظبّط على نيويورك، والقاهرة لازم تفضل Africa/Cairo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class CityZoneTest {

    companion object {
        /**
         * المنطقة الزمنية الأصلية بتتقري **مرة واحدة لكل كلاس**. قبل كده كانت بتتقري في
         * إنشاء كل تست، فلو تست فشل قبل ما يرجّعها كانت القيمة «الأصلية» نفسها بتتلوّث،
         * وده اللي كان بيخلّي الفشل يتنقّل بين التستات (mountainView / aZoneTheUserSets).
         */
        private val ORIGINAL: TimeZone = TimeZone.getDefault()
    }

    @Before
    fun setUp() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        Prefs.init(RuntimeEnvironment.getApplication())
        com.gprayer.app.core.TimesRepository.attach(RuntimeEnvironment.getApplication())
        Prefs.timeZoneOverride = ""
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(ORIGINAL)
        Prefs.timeZoneOverride = ""
    }

    private fun place(lat: Double, lon: Double, country: String) {
        Prefs.lat = lat
        Prefs.lon = lon
        Prefs.country = country
        Prefs.storeCountry(country)
    }

    @Test
    fun cairoUsesCairoNotTheDevice() {
        place(30.0444, 31.2357, "EG")
        assertEquals("Africa/Cairo", Prefs.zone().id)
    }

    @Test
    fun riyadhUsesRiyadh() {
        place(24.7136, 46.6753, "SA")
        assertEquals("Asia/Riyadh", Prefs.zone().id)
    }

    /**
     * الحالة اللي الـCI وقع فيها: المستخدم اختار Europe/Istanbul، والهجرة اشتغلت تاني في عملية
     * جديدة (العلم مش موجود) فمسحت الاختيار ورجّعت توقيت البلد — Africa/Cairo.
     */
    @Test
    fun aHandPickedZoneSurvivesTheMigrationRunningAgain() {
        place(30.0444, 31.2357, "EG")
        Prefs.timeZoneOverride = "Europe/Istanbul"
        Prefs.resetZoneMigrationForTest()
        Prefs.clearLegacyZoneOnce()
        assertEquals("the hand-picked zone must not be wiped", "Europe/Istanbul", Prefs.zone().id)
    }

    @Test
    fun aZoneTheUserSetsAfterUpgradeWins() {
        place(30.0444, 31.2357, "EG")
        Prefs.zone() // أول قراءة بتشيل القيمة القديمة اللي كانت بتتكتب أوتوماتيك
        Prefs.timeZoneOverride = "Europe/Istanbul"
        assertEquals("Europe/Istanbul", Prefs.zone().id)
    }

    @Test
    fun mountainViewIsPacificNotNewYork() {
        // نفس حالة الجهاز: مدينة أمريكية على جهاز -8:00 لازم تفضل -8:00
        place(37.3861, -122.0839, "US")
        assertEquals("America/Los_Angeles", Prefs.zone().id)
    }

    @Test
    fun aNewCityOnTheSameInstallChangesTheZone() {
        place(37.3861, -122.0839, "US")
        assertEquals("America/Los_Angeles", Prefs.zone().id)
        // المستخدم غيّر المدينة للقاهرة
        place(30.0444, 31.2357, "EG")
        assertEquals("Africa/Cairo", Prefs.zone().id)
    }

    @Test
    fun theDeviceZoneChangingDoesNotTouchTheCityZone() {
        place(30.0444, 31.2357, "EG")
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
        assertEquals("Africa/Cairo", Prefs.zone().id)
    }

    @Test
    fun theZoneFollowsDaylightSaving() {
        // لو فيه offset ثابت في أي مسار، الاختبار ده بيفشل: القاهرة +2 شتاءً و+3 صيفًا
        place(30.0444, 31.2357, "EG")
        val zone = Prefs.zone()
        val winter = java.time.ZonedDateTime.of(2026, 1, 15, 12, 0, 0, 0, zone).offset.totalSeconds / 3600
        val summer = java.time.ZonedDateTime.of(2026, 7, 15, 12, 0, 0, 0, zone).offset.totalSeconds / 3600
        assertEquals(2, winter)
        assertEquals(3, summer)
    }

    @Test
    fun cairoOnANewYorkDeviceUsesTheEgyptianMethod() {
        // الطريقة الافتراضية من بلد المدينة، مش من بلد الجهاز
        place(30.0444, 31.2357, "EG")
        Prefs.methodPickedByHand = false
        val params = com.gprayer.app.core.TimesRepository.params()
        // زاوية الفجر هي اللي بتفرّق الطرق: المصرية ١٩٫٥ وISNA ١٥
        assertEquals(19.5, params.fajrAngle, 0.01)
    }

    @Test
    fun aMethodPickedByHandStands() {
        place(30.0444, 31.2357, "EG")
        Prefs.methodPickedByHand = true
        Prefs.method = com.gprayer.app.core.CalcMethod.ISNA
        assertEquals(15.0, com.gprayer.app.core.TimesRepository.params().fajrAngle, 0.01)
        Prefs.methodPickedByHand = false
    }

    @Test
    fun countryMapCoversTheGulfAndEgypt() {
        assertEquals("Africa/Cairo", TimeZones.forCountry("EG", 31.2))
        assertEquals("Asia/Riyadh", TimeZones.forCountry("SA", 46.6))
        assertEquals("Asia/Dubai", TimeZones.forCountry("AE", 55.2))
        assertEquals("America/New_York", TimeZones.forCountry("US", -74.0))
        assertEquals("America/Chicago", TimeZones.forCountry("US", -87.6))
    }

    @Test
    fun anUnknownCountryFallsBackToItsLongitude() {
        assertEquals("Etc/GMT-3", TimeZones.forCountry("ZZ", 45.0))
        assertEquals("Etc/GMT+5", TimeZones.forCountry("ZZ", -75.0))
    }

    @Test
    fun withNothingKnownTheDeviceZoneIsTheLastResort() {
        Prefs.country = ""
        Prefs.lat = 0.0
        Prefs.lon = 0.0
        assertEquals("America/New_York", Prefs.zone().id)
    }
}
