package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Qibla
import com.gprayer.app.R
import com.gprayer.app.core.CityLookup
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.LocationHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.ui.views.QiblaCompassView
import kotlin.math.roundToInt

class QiblaActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY

    private lateinit var palette: Palette
    private lateinit var compass: QiblaCompassView
    private lateinit var city: TextView
    private lateinit var bearingText: TextView
    private lateinit var hint: TextView
    private lateinit var accuracyText: TextView

    /**
     * لما لا يوجد مكان حقيقي محفوظ، السطر ده بيقول الحقيقة بدل ما يفضل ساكت على القاهرة.
     * وبيغلب أي رسالة تانية، عشان اللي بيقرا يعرف إن الاتجاه محسوب على نقطة مش مكانه.
     */
    private var placeWarning: String? = null

    /**
     * شاشة القبلة بتاخد المساحة **فوق** شريط التنقل: الشاشة كلها سكرول، ولازم آخر سطر
     * («دقة البوصلة») ما يعدّيش على التابات. بنقرا ارتفاع الشريط الفعلي بعد التخطيط
     * ونحطه حشو سفلي على السكرول (والـclipToPadding=false عشان الحشو مايقصّش المحتوى).
     */
    private fun clearBottomNav() {
        val scroll = findViewById<android.view.View>(R.id.qiblaScroll) ?: return
        scroll.post {
            val navHost = findViewById<android.view.View>(R.id.bottomNavHost)
            val navHeight = navHost?.height ?: 0
            if (navHeight > 0) {
                scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight, navHeight)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_qibla)
        clearBottomNav()
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)

        compass = findViewById(R.id.compass)
        city = findViewById(R.id.cityText)
        bearingText = findViewById(R.id.bearingText)
        hint = findViewById(R.id.hintText)
        accuracyText = findViewById(R.id.accuracyText)
        Fonts.body(city, this)
        Fonts.body(findViewById(R.id.captionText), this)
        Fonts.headline(bearingText, this)
        Fonts.body(hint, this)
        Fonts.body(accuracyText, this)

        applyPlace()

        if (!compass.sensorAvailable) {
            showHint(getString(R.string.qibla_no_sensor))
        }

        accuracyText.visibility = if (compass.accuracy < 0) TextView.GONE else TextView.VISIBLE
        compass.onAccuracy = { level ->
            accuracyText.visibility = TextView.VISIBLE
            val label = when {
                level >= 3 -> getString(R.string.accuracy_high)
                level == 2 -> getString(R.string.accuracy_medium)
                level == 1 -> getString(R.string.accuracy_low)
                else -> getString(R.string.accuracy_unreliable)
            }
            accuracyText.text = getString(R.string.qibla_accuracy, label)
            accuracyText.setTextColor(
                when {
                    level >= 3 -> palette.accent
                    level == 2 -> palette.gold
                    else -> palette.gold
                }
            )
            if (level <= 1) showHint(getString(R.string.qibla_calibrate))
        }

        compass.onAligned = { aligned ->
            if (aligned) {
                showHint(getString(R.string.qibla_aligned))
            } else if (compass.sensorAvailable) {
                showHint(getString(R.string.qibla_hint))
            }
        }

        // لو لا يوجد مكان محفوظ، السطر بيقول كده وبيتحوّل لاختيار المدينة بضغطة.
        if (!Prefs.isPlaceConfigured()) {
            placeWarning = getString(R.string.qibla_place_unset)
            showHint(placeWarning!!)
            hint.isClickable = true
            hint.setOnClickListener { chooseCity() }
        }

        // آخر موقع من الحساس أحسن من أي مدينة افتراضية: بنجيبه ونحسب عليه القبلة.
        useFreshFix()
    }

    /** الزاوية والمكان اللي على الشاشة، من المكان المحفوظ فعلاً (GPS أو مدينة مختارة). */
    private fun applyPlace() {
        val qibla = Qibla(Coordinates(Prefs.lat, Prefs.lon))
        val bearing = qibla.direction.toFloat()
        compass.qiblaBearing = bearing
        // SPEC: turn the sensor's magnetic north into true north before the needle turns.
        compass.magneticDeclination = try {
            val field = android.hardware.GeomagneticField(
                Prefs.lat.toFloat(), Prefs.lon.toFloat(), 0f, System.currentTimeMillis()
            )
            field.declination
        } catch (e: Exception) {
            0f
        }
        // SPEC: بلا مكان محدَّد لا يوجد زاوية تُعرض ولا إحداثيات: السطر بيقول «لم يُحدَّد الموقع»
        // وخلاص. قبل كده كانت الشاشة بتقول لا يوجد موقع وتعرض إحداثيات ٣٠.٠٤٤ في نفس اللحظة.
        if (!Prefs.isPlaceConfigured()) {
            bearingText.text = ""
            bearingText.visibility = View.GONE
            city.text = getString(R.string.city_unknown)
            return
        }
        bearingText.visibility = View.VISIBLE
        // SPEC: the app writes Arabic-Indic digits everywhere outside phone numbers and links.
        bearingText.text = getString(
            R.string.qibla_from_north,
            com.gprayer.app.core.Digits.of(bearing.roundToInt())
        )
        // اسم المكان اللي الحساب مبني عليه فعلاً: مدينة مختارة أو أقرب مدينة لموقع GPS.
        val name = Prefs.city.ifBlank { getString(R.string.city_unknown) }
        city.text = getString(
            R.string.qibla_place,
            name,
            com.gprayer.app.core.Digits.of(String.format(java.util.Locale.US, "%.4f", Prefs.lat)),
            com.gprayer.app.core.Digits.of(String.format(java.util.Locale.US, "%.4f", Prefs.lon))
        )
    }

    /** الرسالة اللي بتغلب: تحذير المكان الأول، وبعده أي رسالة تانية. */
    private fun showHint(text: String) {
        hint.text = placeWarning ?: text
        hint.visibility = if (hint.text.isNullOrBlank()) TextView.GONE else TextView.VISIBLE
    }

    private fun chooseCity() {
        startActivity(Intent(this, CityPickerActivity::class.java))
    }

    /**
     * قراءة واحدة من الحساس. لو جات، بنحفظها مكان للمستخدم (زي ما شاشة المواقيت بتعمل)
     * ونعيد حساب القبلة على إحداثياتها. لو ماجاتش، بنسيب المحفوظ زي ما هو ومش بنخترع مكان.
     */
    private fun useFreshFix() {
        if (!LocationHelper.hasPermission(this)) return
        if (!LocationHelper.locationEnabled(this)) return
        LocationHelper.requestOnce(this) { location, _ ->
            if (location == null) return@requestOnce
            Prefs.lat = location.latitude
            Prefs.lon = location.longitude
            Prefs.hasLocation = true
            CityLookup.nearestHit(this, location.latitude, location.longitude)?.let {
                Prefs.city = it.name
                Prefs.country = it.country
            }
            placeWarning = null
            hint.isClickable = false
            hint.setOnClickListener(null)
            applyPlace()
            TimesRepository.resetCache()
            showHint(if (compass.sensorAvailable) getString(R.string.qibla_hint) else getString(R.string.qibla_no_sensor))
        }
    }
}
