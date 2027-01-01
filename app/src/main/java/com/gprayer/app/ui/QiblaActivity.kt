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
            // بلاغ محمد (٣١ ديسمبر): دقة الحساس لما تنزل، البوصلة بتدّي زاوية غلط ومحدش
            // بيقول للمستخدم يعمل إيه. السطر بقى فيه خطوة المعايرة نفسها.
            accuracyText.text = if (level <= 1) {
                getString(R.string.qibla_accuracy_calibrate, label)
            } else {
                getString(R.string.qibla_accuracy, label)
            }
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

    /**
     * آخر قراءة من الحساس، في الذاكرة بس — القبلة بتتحسب منها بالظبط مهما كانت المسافة،
     * مش من المكان المحفوظ. (قرار محمد، ٢٩ ديسمبر: «القبلة بتتغير من مكان لمكان».)
     */
    private var fixLat: Double? = null
    private var fixLon: Double? = null

    /**
     * الزاوية اللي على الشاشة. الإحداثيات اللي بتحسب الاتجاه هي قراءة الحساس الحالية لو
     * موجودة، وإلا المكان المحفوظ (GPS أو مدينة مختارة). المكان المحفوظ نفسه بيتبع قاعدة
     * الـ٥٠ كم — لأنه هو اللي المواقيت بتتحسب منه.
     */
    private fun applyPlace() = applyPlace(fixLat ?: Prefs.lat, fixLon ?: Prefs.lon)

    private fun applyPlace(lat: Double, lon: Double) {
        val qibla = Qibla(Coordinates(lat, lon))
        val bearing = qibla.direction.toFloat()
        // SPEC: turn the sensor's magnetic north into true north before the needle turns.
        compass.magneticDeclination = try {
            val field = android.hardware.GeomagneticField(
                lat.toFloat(), lon.toFloat(), 0f, System.currentTimeMillis()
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
        // بند ١٢ (مراجعة ٣١ ديسمبر): الزاوية كانت بتتحط على البوصلة قبل التأكد إن فيه
        // مكان معروف، فالإبرة تدور على إحداثيات مش متأكد منها. بقت تتحط بعد التأكيد.
        compass.qiblaBearing = bearing
        bearingText.visibility = View.VISIBLE
        // SPEC: the app writes Arabic-Indic digits everywhere outside phone numbers and links.
        bearingText.text = getString(
            R.string.qibla_from_north,
            com.gprayer.app.core.Digits.of(bearing.roundToInt())
        )
        // اسم المكان اللي الحساب مبني عليه فعلاً: مدينة مختارة أو أقرب مدينة لموقع GPS.
        // الإحداثيات المعروضة هي اللي الاتجاه اتحسب منها، مش المحفوظة.
        val name = Prefs.city.ifBlank { getString(R.string.city_unknown) }
        city.text = getString(
            R.string.qibla_place,
            name,
            com.gprayer.app.core.Digits.of(String.format(java.util.Locale.US, "%.4f", lat)),
            com.gprayer.app.core.Digits.of(String.format(java.util.Locale.US, "%.4f", lon))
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
            // القبلة من القراءة الحالية بالظبط، أي مسافة — الاتجاه بيتغيّر مع المكان.
            fixLat = location.latitude
            fixLon = location.longitude
            applyPlace(location.latitude, location.longitude)
            // المكان المحفوظ: في الوضع التلقائي كل قراءة دقيقة بتتطبّق على طول (مفيش شرط
            // مسافة)، وفي الوضع اليدوي الـGPS مايلمسوش. وقراءة أسوأ بكتير بتترفض.
            if (!com.gprayer.app.core.PlaceUpdate.shouldAdopt(location.accuracy, Prefs.placeAccuracy)) {
                showHint(if (compass.sensorAvailable) getString(R.string.qibla_hint) else getString(R.string.qibla_no_sensor))
                return@requestOnce
            }
            // بند ٣ (من المراجعة): التعليق فوق بيقول «في الوضع اليدوي الـGPS مايلمسوش»،
            // لكن مفيش أي شرط كان بيعمل كده — الشاشة كانت بتكتب المكان المحفوظ من الحساس
            // مع كل فتح، فالمستخدم اللي اختار مدينته بالإيد كان مكانه بيتغيّر لوحده.
            // دلوقتي: الوضع اليدوي محمي، والقبلة نفسها بتتحسب من القراءة الحالية (فوق)
            // من غير ما تلمس المحفوظ.
            if (Prefs.cityManual && !Prefs.hasLocation) {
                showHint(if (compass.sensorAvailable) getString(R.string.qibla_hint) else getString(R.string.qibla_no_sensor))
                return@requestOnce
            }
            Prefs.placeAccuracy = location.accuracy
            Prefs.lat = location.latitude
            Prefs.lon = location.longitude
            Prefs.hasLocation = true
            placeWarning = null
            hint.isClickable = false
            hint.setOnClickListener(null)
            showHint(if (compass.sensorAvailable) getString(R.string.qibla_hint) else getString(R.string.qibla_no_sensor))
            // بند ١٢ (مراجعة ٣١ ديسمبر): أقرب مدينة + إعادة تسليح المنبهات + تحديث الودجت
            // كانوا بيتنفّذوا على المين ثريد جوه كولباك الموقع، فالشاشة تتجمّد مع كل قراءة.
            val fixLatNow = location.latitude
            val fixLonNow = location.longitude
            Thread {
                runCatching {
                    CityLookup.nearestHit(this, fixLatNow, fixLonNow)?.let {
                        Prefs.city = it.name
                        Prefs.country = it.country
                    }
                    TimesRepository.resetCache()
                    // المكان اتغيّر: الودجت والمنبّه لازم يعرفوا، وإلا المواقيت القديمة تفضل معروضة
                    com.gprayer.app.widget.Widgets.placeChanged(this)
                    com.gprayer.app.notify.PrayerAlarmScheduler.reschedule(this)
                }
                runOnUiThread { runCatching { applyPlace(fixLatNow, fixLonNow) } }
            }.apply { name = "place-update"; isDaemon = true }.start()
        }
    }
}
