package com.gprayer.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.gprayer.app.R
import com.gprayer.app.core.DayTimes
import com.gprayer.app.core.CityLookup
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.LocationHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.ui.views.NextPrayerView
import com.gprayer.app.widget.PrayerWidgetProvider
import java.time.ZonedDateTime
import java.util.Locale

class MainActivity : BaseActivity() {

    companion object {
        const val REQ_LOCATION = 11
        const val REQ_NOTIFICATIONS = 12

        /** Set when another screen opens the times tab; stops the home redirect. */
        const val EXTRA_STAY = "stay_on_times"
    }

    private lateinit var palette: Palette
    private lateinit var nextView: NextPrayerView
    private lateinit var prayerList: LinearLayout
    private lateinit var cityText: TextView
    private lateinit var hijriText: TextView
    private lateinit var gregText: TextView
    private val rows = LinkedHashMap<Prayer, View>()
    private var autoCityTried = false
    private val handler = Handler(Looper.getMainLooper())

    private val refresher = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 30_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        nextView = findViewById(R.id.nextView)
        prayerList = findViewById(R.id.prayerList)
        cityText = findViewById(R.id.cityText)
        hijriText = findViewById(R.id.hijriText)
        gregText = findViewById(R.id.gregText)

        styleHeader()
        buildRows()
        wireUpdateBar()
        wireReadinessBar()
        wireActions()
        findViewById<ImageButton>(R.id.btnRadio)?.apply {
            setColorFilter(palette.muted)
            setOnClickListener { startActivity(Intent(this@MainActivity, RadioActivity::class.java)) }
        }
        BottomNav.attach(this, BottomNav.PRAYER)

        // The mushaf pages start coming down once this screen is actually up, so the
        // download can never be the reason a launch fails.
        window.decorView.post {
        }
        if (!Prefs.onboarded) {
            startActivity(Intent(this, OnboardingActivity::class.java))
        }
    }

    /** The small chip opens the radio tab; the tab itself owns playing and stopping. */

    /** «جرجا · سوهاج» — but never «القاهرة · القاهرة»: the governorate is only shown when it adds. */
    private fun cityLabel(name: String): String {
        if (name.isBlank()) return getString(R.string.city_unknown)
        val gov = CityLookup.governorateOf(this, name)
        return if (gov.isBlank() || gov == name) name else "$name · $gov"
    }

    private fun styleHeader() {
        findViewById<TextView>(R.id.appTitle).let { Fonts.headline(it, this) }
        Fonts.body(cityText, this)
        Fonts.body(hijriText, this)
        Fonts.body(gregText, this)
        val tint = palette.text
        findViewById<ImageButton>(R.id.btnSettings).setColorFilter(tint)
    }

    private fun buildRows() {
        val inflater = LayoutInflater.from(this)
        prayerList.removeAllViews()
        rows.clear()
        for (prayer in Prayer.all) {
            val row = inflater.inflate(R.layout.item_prayer, prayerList, false)
            row.findViewById<TextView>(R.id.rowName).text = getString(prayer.labelRes)
            Fonts.body(row.findViewById(R.id.rowName), this)
            Fonts.body(row.findViewById(R.id.rowTime), this, isBold = true)
            prayerList.addView(row)
            rows[prayer] = row
        }
    }

    private fun wireActions() {
        findViewById<View>(R.id.btnSettings).setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) }
        findViewById<View>(R.id.btnQuranCard).setOnClickListener {
            startActivity(Intent(this, QuranReaderActivity::class.java))
        }
        findViewById<View>(R.id.btnMarkCard).setOnClickListener { openMark() }
        findViewById<View>(R.id.btnLibraryCard).setOnClickListener {
            startActivity(Intent(this, LibraryActivity::class.java))
        }
        cityText.setOnClickListener {
            PlaceDialogs.show(this, palette) {
                TimesRepository.resetCache()
                refresh()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        BottomNav.attach(this, BottomNav.PRAYER)
        maybeAutoCity()
        refresh()
        handler.removeCallbacks(refresher)
        handler.postDelayed(refresher, 30_000L)
    }

    override fun onPause() {
        handler.removeCallbacks(refresher)
        super.onPause()
    }

    private fun refresh() {

        val zone = Prefs.zone()
        val now = ZonedDateTime.now(zone)
        val today = TimesRepository.day(now.toLocalDate())
        val next = TimesRepository.next(now)
        val current = TimesRepository.current(now)

        nextView.setNext(next, now)
        // SPEC: the governorate rides with the city name — «جرجا · سوهاج» is the visible proof
        // that the place table behind the app is the current one.
        cityText.text = cityLabel(Prefs.city)
        hijriText.text = Formats.hijri(this, now.toLocalDate(), Prefs.hijriOffset)
        // SPEC (temporary, until publish): the build stamp sits on the home screen so the
        // reader can always say which build they are holding.
        // The stamp is Latin, inside an Arabic line: isolated so it keeps its own direction.
        val stamp = "\u2066build ${com.gprayer.app.BuildConfig.VERSION_CODE} · " +
            "${com.gprayer.app.BuildConfig.BUILD_TIME}\u2069"
        gregText.text = Formats.gregorian(this, now.toLocalDate()) + " · " + stamp
        updateRows(today, current, next.prayer)
    }

    private fun updateRows(today: DayTimes, current: Prayer?, next: Prayer) {
        for ((prayer, row) in rows) {
            val isCurrent = prayer == current
            val isNext = prayer == next
            val name = row.findViewById<TextView>(R.id.rowName)
            val time = row.findViewById<TextView>(R.id.rowTime)
            val dot = row.findViewById<View>(R.id.rowDot)

            // A polar day has no such time at all: the row says so instead of crashing.
            val at = today.atOrNull(prayer)
            time.text = if (at != null) Formats.time(at, this) else getString(R.string.time_unavailable)
            row.setBackgroundResource(if (isCurrent) R.drawable.row_current_bg else android.R.color.transparent)
            when {
                isCurrent -> {
                    name.setTextColor(palette.gold)
                    time.setTextColor(palette.gold)
                    dot.setBackgroundResource(R.drawable.dot_gold)
                }
                isNext -> {
                    name.setTextColor(palette.text)
                    time.setTextColor(palette.text)
                    dot.setBackgroundResource(R.drawable.dot_gold)
                }
                else -> {
                    name.setTextColor(palette.muted)
                    time.setTextColor(palette.muted)
                    dot.setBackgroundResource(R.drawable.dot_muted)
                }
            }
            name.alpha = if (prayer == Prayer.SUNRISE) 0.85f else 1f
        }
    }

    /**
     * The city name is filled in from the fix itself, so the user never types it.
     * Runs once per process, and only when there is a usable fix.
     */
    private fun wireUpdateBar() {
        val bar = findViewById<View>(R.id.updateBar)
        val label = findViewById<TextView>(R.id.updateText)
        fun show() {
            val pending = com.gprayer.app.core.UpdateChecker.pending(this)
            if (pending == null) {
                bar.visibility = View.GONE
            } else {
                label.text = getString(R.string.update_bar, pending.versionName)
                bar.visibility = View.VISIBLE
            }
        }
        show()
        bar.setOnClickListener { openUpdatePage() }
        findViewById<View>(R.id.updateClose).setOnClickListener { bar.visibility = View.GONE }
        com.gprayer.app.core.UpdateChecker.checkIfDue(this) { show() }
    }

    /**
     * SPEC: day 2 — while any of the four adhan checks is missing, the home screen says so
     * and one tap opens the readiness screen. It stays until the checks pass.
     */
    private fun wireReadinessBar() {
        paintHighLatNote()
        val bar = findViewById<View>(R.id.readinessBar) ?: return
        bar.visibility = if (com.gprayer.app.core.Readiness.allOk(this)) View.GONE else View.VISIBLE
        bar.setOnClickListener { startActivity(Intent(this, AdhanReadinessActivity::class.java)) }
    }

    private fun openUpdatePage() {
        val url = com.gprayer.app.core.UpdateChecker.pending(this)?.downloadUrl.orEmpty()
        if (url.isNotBlank()) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                return
            } catch (e: Exception) {
                // Fall through to the about screen.
            }
        }
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun maybeAutoCity() {
        if (autoCityTried) return
        if (!LocationHelper.hasPermission(this)) return
        autoCityTried = true
        val last = LocationHelper.lastKnown(this)
        if (last != null) {
            applyAutoCity(last.latitude, last.longitude, distanceFromHome(last.latitude, last.longitude))
            return
        }
        LocationHelper.requestOnce(this, 12000) { location ->
            if (location != null) {
                applyAutoCity(location.latitude, location.longitude, distanceFromHome(location.latitude, location.longitude))
            }
        }
    }

    private fun distanceFromHome(lat: Double, lon: Double): Double {
        val results = FloatArray(1)
        android.location.Location.distanceBetween(lat, lon, Prefs.lat, Prefs.lon, results)
        return results[0].toDouble()
    }

    /**
     * SPEC: above 48° the sun may never reach the twilight angle, so the rule decides Fajr
     * and Isha. The screen says which rule is in force instead of quietly differing.
     */
    private fun paintHighLatNote() {
        val note = findViewById<TextView>(R.id.highLatNote) ?: return
        val latitude = kotlin.math.abs(Prefs.lat)
        if (latitude < 48.0) {
            note.visibility = View.GONE
            return
        }
        val today = com.gprayer.app.core.TimesRepository.day(java.time.LocalDate.now())
        note.text = if (today.missing.isNotEmpty()) {
            getString(R.string.highlat_missing)
        } else {
            getString(R.string.highlat_note, getString(Prefs.highLat.labelRes))
        }
        note.setTextColor(Palette.of(this).muted)
        Fonts.body(note, this)
        note.visibility = View.VISIBLE
    }

    private fun applyAutoCity(lat: Double, lon: Double, moved: Double) {
        // A city the reader chose by hand wins; otherwise the fix decides, so a fresh
        // install stops saying "Cairo" once the phone reports where it really is.
        if (Prefs.cityManual) return
        val name = CityLookup.nearest(this, lat, lon)
        if (name.isNullOrBlank()) return
        Prefs.city = name
        CityLookup.nearestHit(this, lat, lon)?.let { Prefs.country = it.country }
        if (true) {
            Prefs.lat = lat
            Prefs.lon = lon
            Prefs.hasLocation = true
            CalcMethod.applyForPlace(this, lat, lon)
            TimesRepository.resetCache()
            PrayerAlarmScheduler.reschedule(this)
            PrayerWidgetProvider.refreshAll(this)
        }
        cityText.text = cityLabel(name)
    }

    private fun requestLocation() {
        if (!LocationHelper.hasPermission(this)) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOCATION
            )
            return
        }
        resolveLocation()
    }

    private fun resolveLocation() {
        Toast.makeText(this, R.string.locating, Toast.LENGTH_SHORT).show()
        LocationHelper.requestOnce(this) { location ->
            if (location == null) {
                Toast.makeText(this, R.string.location_failed, Toast.LENGTH_LONG).show()
                return@requestOnce
            }
            Prefs.lat = location.latitude
            Prefs.lon = location.longitude
            Prefs.hasLocation = true
            CalcMethod.applyForPlace(this, location.latitude, location.longitude)
            // SPEC: the display name and the country come from the bundled place table — the
            // calculation itself already uses the fix's own coordinates.
            CityLookup.nearestHit(this, location.latitude, location.longitude)?.let {
                Prefs.city = it.name
                Prefs.country = it.country
            }
            TimesRepository.resetCache()
            PrayerAlarmScheduler.reschedule(this)
            PrayerWidgetProvider.refreshAll(this)
            Toast.makeText(this, R.string.location_saved, Toast.LENGTH_SHORT).show()
            refresh()
        }
    }

    private fun reverseGeocode(lat: Double, lon: Double): String {
        return try {
            @Suppress("DEPRECATION")
            val geocoder = Geocoder(this, Locale.getDefault())
            @Suppress("DEPRECATION")
            val results = geocoder.getFromLocation(lat, lon, 1)
            val address = results?.firstOrNull()
            val city = address?.locality ?: address?.subAdminArea ?: address?.adminArea
            city.orEmpty()
        } catch (e: Exception) {
            ""
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (granted) {
                resolveLocation()
            } else {
                Toast.makeText(this, R.string.location_permission_denied, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun askNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }
    }

    /** Straight into the reader at the saved page: one bookmark, no list. */
    private fun openMark() {
        val page = com.gprayer.app.core.Prefs.continuePage
        val intent = Intent(this, QuranReaderActivity::class.java)
        if (page in 1..com.gprayer.app.core.QuranPages.PAGE_COUNT) {
            intent.putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        } else {
            Toast.makeText(this, R.string.no_mark_yet, Toast.LENGTH_SHORT).show()
        }
        startActivity(intent)
    }
}
