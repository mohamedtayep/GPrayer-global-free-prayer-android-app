package com.gprayer.app.ui

import android.os.Bundle
import android.widget.ImageButton
import android.widget.TextView
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Qibla
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.views.QiblaCompassView
import kotlin.math.roundToInt

class QiblaActivity : BaseActivity() {

    private val REQ_LOCATION = 31

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_qibla)
        val palette = Palette.of(this)
        applyPaletteToStatusBar()

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        val title = findViewById<TextView>(R.id.screenTitle)
        Fonts.headline(title, this)

        // SPEC: the user's decision (19 Dec) - the permission is asked here, where the compass
        // cannot work without a place, and the refusal only means a message, never a dead screen.
        if (!com.gprayer.app.core.LocationHelper.hasPermission(this)) {
            androidx.core.app.ActivityCompat.requestPermissions(
                this,
                arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOCATION
            )
        }
        val compass = findViewById<QiblaCompassView>(R.id.compass)
        val city = findViewById<TextView>(R.id.cityText)
        Fonts.body(city, this)
        city.text = getString(
            R.string.qibla_place,
            com.gprayer.app.core.CityLookup.displayName(this, Prefs.city).ifBlank { getString(R.string.city_unknown) },
            com.gprayer.app.core.Digits.of(String.format(java.util.Locale.US, "%.4f", Prefs.lat)),
            com.gprayer.app.core.Digits.of(String.format(java.util.Locale.US, "%.4f", Prefs.lon))
        )
        Fonts.body(findViewById(R.id.captionText), this)
        val bearingText = findViewById<TextView>(R.id.bearingText)
        val hint = findViewById<TextView>(R.id.hintText)
        val accuracyText = findViewById<TextView>(R.id.accuracyText)
        Fonts.headline(bearingText, this)
        Fonts.body(hint, this)
        Fonts.body(accuracyText, this)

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
        // SPEC: the app writes Arabic-Indic digits everywhere outside phone numbers and links.
        bearingText.text = getString(
            R.string.qibla_from_north,
            com.gprayer.app.core.Digits.of(bearing.roundToInt())
        )

        if (!compass.sensorAvailable) {
            hint.text = getString(R.string.qibla_no_sensor)
        }

        accuracyText.visibility = if (compass.accuracy < 0) TextView.GONE else TextView.VISIBLE
        // An empty banner is a box with nothing in it: it only exists while it has something to say.
        hint.visibility = if (hint.text.isNullOrBlank()) TextView.GONE else TextView.VISIBLE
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
            if (level <= 1) {
                hint.text = getString(R.string.qibla_calibrate)
            }
        }

        compass.onAligned = { aligned ->
            if (aligned) {
                hint.text = getString(R.string.qibla_aligned)
            } else if (compass.sensorAvailable) {
                hint.text = getString(R.string.qibla_hint)
            }
        }
    }
}
