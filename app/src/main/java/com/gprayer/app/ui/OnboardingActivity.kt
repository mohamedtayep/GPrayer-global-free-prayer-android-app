package com.gprayer.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.gprayer.app.R
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.CityLookup
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.LocationHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.PrayerWidgetProvider

/**
 * First run: language, location, notifications. Every step can be declined —
 * the app keeps working, and nothing is asked again on later launches.
 */
class OnboardingActivity : BaseActivity() {

    private companion object {
        const val REQ_LOCATION = 31
        const val REQ_NOTIFICATIONS = 32
    }

    private lateinit var palette: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        Fonts.headline(findViewById(R.id.welcome), this)
        Fonts.headline(findViewById(R.id.onbHello), this)
        listOf(R.id.sub, R.id.locBody, R.id.notifBody, R.id.methodValue, R.id.adhanValue, R.id.onbExplain, R.id.onbFooter).forEach {
            Fonts.body(findViewById<TextView>(it), this)
        }
        listOf(R.id.langAr, R.id.langEn, R.id.btnLocation, R.id.btnNotifications, R.id.btnStart, R.id.btnMethod, R.id.btnAdhanTry).forEach {
            Fonts.body(findViewById<TextView>(it), this, isBold = true)
        }
        paintFirstRunRows()

        findViewById<TextView>(R.id.langAr).setOnClickListener { setLanguage("ar") }
        findViewById<TextView>(R.id.langEn).setOnClickListener { setLanguage("en") }
        findViewById<TextView>(R.id.btnLocation).setOnClickListener { askLocation() }
        findViewById<TextView>(R.id.btnMethod).setOnClickListener { pickMethod() }
        findViewById<TextView>(R.id.btnAdhanTry).setOnClickListener { previewAdhan() }
        findViewById<TextView>(R.id.btnNotifications).setOnClickListener { askNotifications() }
        findViewById<TextView>(R.id.btnStart).setOnClickListener { finishOnboarding() }

        paintLanguageChips()
        updateNotificationBlock()
    }

    /** SPEC: design v19 screen 38 — the four rows say what they will do, right now. */
    private fun paintFirstRunRows() {
        val city = com.gprayer.app.core.CityLookup.displayName(this, Prefs.city).ifBlank { getString(R.string.city_unknown) }
        findViewById<TextView>(R.id.locBody).text = city
        findViewById<TextView>(R.id.methodValue).text = getString(Prefs.method.labelRes)
        findViewById<TextView>(R.id.adhanValue).text = getString(
            if (Prefs.adhanSound is com.gprayer.app.core.AdhanSound.None) {
                R.string.onb_adhan_silent
            } else {
                R.string.onb_adhan_full
            }
        )
        findViewById<TextView>(R.id.notifBody).text = getString(R.string.onb_notif_need)
    }

    private fun pickMethod() {
        val values = CalcMethod.values()
        val labels = values.map { getString(it.labelRes) }.toTypedArray()
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.method_label)
            .setItems(labels) { _, which ->
                Prefs.method = values[which]
                Prefs.methodPickedByHand = true
                TimesRepository.resetCache()
                PrayerAlarmScheduler.reschedule(this)
                PrayerWidgetProvider.refreshAll(this)
                paintFirstRunRows()
            }
            .show()
    }

    /** The sound itself is chosen and heard in Settings, where the picker lives. */
    private fun previewAdhan() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun paintLanguageChips() {
        val ar = findViewById<TextView>(R.id.langAr)
        val en = findViewById<TextView>(R.id.langEn)
        ar.setTextColor(if (Prefs.language != "en") palette.gold else palette.text)
        en.setTextColor(if (Prefs.language == "en") palette.gold else palette.text)
    }

    private fun setLanguage(tag: String) {
        if (Prefs.language == tag) return
        Prefs.language = tag
        NotificationHelper.ensureChannels(this)
        PrayerWidgetProvider.refreshAll(this)
        recreate()
    }

    private fun askLocation() {
        if (LocationHelper.hasPermission(this)) {
            resolveLocation()
            return
        }
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            REQ_LOCATION
        )
    }

    private fun resolveLocation() {
        Toast.makeText(this, R.string.locating, Toast.LENGTH_SHORT).show()
        LocationHelper.requestOnce(this) { location ->
            if (location == null) {
                Toast.makeText(this, R.string.location_failed, Toast.LENGTH_SHORT).show()
                startActivity(Intent(this, CityPickerActivity::class.java))
                return@requestOnce
            }
            Prefs.lat = location.latitude
            Prefs.lon = location.longitude
            Prefs.hasLocation = true
            // SPEC: the name comes from the bundled place table, never from a network geocoder.
            CityLookup.nearestHit(this, location.latitude, location.longitude)?.let {
                Prefs.city = it.name
                Prefs.country = it.country
            }
            TimesRepository.resetCache()
            PrayerAlarmScheduler.reschedule(this)
            PrayerWidgetProvider.refreshAll(this)
            Toast.makeText(this, R.string.onb_loc_granted, Toast.LENGTH_SHORT).show()
            findViewById<TextView>(R.id.btnLocation).text = getString(R.string.onb_loc_granted)
        }
    }

    private fun updateNotificationBlock() {
        val button = findViewById<TextView>(R.id.btnNotifications)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            button.visibility = TextView.GONE
            return
        }
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        button.text = getString(if (granted) R.string.onb_notif_done else R.string.onb_notif_allow)
    }

    private fun askNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            updateNotificationBlock()
            return
        }
        ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQ_LOCATION -> {
                if (granted) {
                    resolveLocation()
                } else {
                    // SPEC: a declined permission is not a dead end — one search screen, with a
                    // default already picked, so the reader never has to think about it again.
                    Toast.makeText(this, R.string.location_permission_denied, Toast.LENGTH_SHORT).show()
                    startActivity(Intent(this, CityPickerActivity::class.java))
                }
            }
            REQ_NOTIFICATIONS -> {
                if (!granted) Toast.makeText(this, R.string.onb_notif_denied, Toast.LENGTH_LONG).show()
                updateNotificationBlock()
            }
        }
    }

    private fun finishOnboarding() {
        Prefs.onboarded = true
        Prefs.firstRunDone = true
        // SPEC: day 2 — the readiness screen closes the first run: the adhan cannot be heard
        // unless these four are green, so it is shown once before the app opens.
        startActivity(Intent(this, AdhanReadinessActivity::class.java))
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        finishOnboarding()
    }
}
