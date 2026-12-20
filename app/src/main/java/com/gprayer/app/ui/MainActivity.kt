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
import com.gprayer.app.core.DailyAyah
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.LocationHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.PrayerMode
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.KhatmaScheduler
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.ReadingPosition
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.ui.views.NextPrayerView
import com.gprayer.app.widget.PrayerWidgetProvider
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Locale

class MainActivity : BaseActivity() {
    /** The one-shot fix still running, so the screen can stop it when it goes away. */
    private var pendingFix: (() -> Unit)? = null


    companion object {
        const val REQ_LOCATION = 11
        const val REQ_NOTIFICATIONS = 12

        /** Set when another screen opens the times tab; stops the home redirect. */
        const val EXTRA_STAY = "stay_on_times"
    }

    private lateinit var palette: Palette
    private lateinit var nextTime: TextView
    private lateinit var nextName: TextView
    private lateinit var nextCountdown: TextView
    private lateinit var periodProgress: android.widget.ProgressBar
    private lateinit var prayerTrack: com.gprayer.app.ui.views.PrayerTrackView
    private lateinit var metaText: TextView
    private lateinit var prayerList: LinearLayout
    private val rows = LinkedHashMap<Prayer, View>()
    private var autoCityTried = false
    /** The ayah card is read off the main thread; these keep that read to one at a time. */
    private var ayahLoading = false
    private var ayahFailedDay = Long.MIN_VALUE
    private val handler = Handler(Looper.getMainLooper())

    /** The photo behind this screen and the glass the blocks float on. */
    private lateinit var aqsaBg: com.gprayer.app.ui.views.AqsaBackgroundView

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

        nextTime = findViewById(R.id.nextTime)
        nextName = findViewById(R.id.nextName)
        nextCountdown = findViewById(R.id.nextCountdown)
        periodProgress = findViewById(R.id.periodProgress)
        prayerTrack = findViewById(R.id.prayerTrack)
        metaText = findViewById(R.id.metaText)
        prayerList = findViewById(R.id.prayerList)
        // SPEC: the six prayers are drawn once, as the list that carries their times. The track
        // above it repeated the same six names and made the screen say everything twice.
        prayerTrack.visibility = View.GONE

        styleHeader()
        styleCards()
        buildRows()
        wireUpdateBar()
        wireActions()
        // SPEC: design v19 — the four-destination bar lives on this screen too.
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs).show(BottomNav.PRAYER)
        installAqsaGlass()

        // SPEC: the launch is instant — the country the coordinates fall in is resolved after
        // the first frame, off the main thread, and the times are repainted once it lands.
        window.decorView.post {
            paintLocationNotice()
            refreshAlarmsLater()
            resolveCountryInBackground()
        }
        if (!Prefs.onboarded) {
            startActivity(Intent(this, FirstRunActivity::class.java))
        }
    }

    /**
     * SPEC: a launch leaves the alarms alone unless the plan changed. This runs a moment after
     * the first frame, off the main thread, so the status bar never shows an alarm icon before
     * the screen is ready; when the plan still matches, it does nothing at all.
     */
    private fun refreshAlarmsLater() {
        handler.postDelayed({
            Thread {
                try {
                    if (!PrayerAlarmScheduler.isUpToDate(this)) {
                        PrayerAlarmScheduler.reschedule(this)
                    }
                    if (!com.gprayer.app.widget.WidgetScheduler.isUpToDate(this)) {
                        com.gprayer.app.widget.WidgetScheduler.ensureTick(this)
                    }
                } catch (e: Exception) {
                    // A missed rebuild only means the next launch tries again.
                }
            }.apply { isDaemon = true }.start()
        }, 1200L)
    }

    /**
     * Opens the place table off the main thread, never on it: the launch must not wait for it.
     * The screen already shows the stored times; when the country lands, they are recomputed
     * and the rows repainted on the main thread.
     */
    private fun resolveCountryInBackground() {
        val before = Prefs.storedCountry()
        val cityBefore = Prefs.storedGovernorate()
        Thread {
            try {
                TimesRepository.resolveCountry(this)
            } catch (e: Exception) {
                // The stored country stands; a missing one only means the user's own method wins.
            }
            try {
                // SPEC: the launch is instant — the governorate is looked up here, off the main
                // thread, and the header is repainted once it lands.
                val city = Prefs.city
                if (city.isNotBlank() && Prefs.storedGovernorate().isEmpty()) {
                    Prefs.storeGovernorate(city, CityLookup.governorateOf(this, city))
                }
            } catch (e: Exception) {
                // No governorate only means the header shows the city alone.
            }
            if (Prefs.storedCountry() != before || Prefs.storedGovernorate() != cityBefore) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    TimesRepository.resetCache()
                    refresh()
                }
            }
        }.apply { isDaemon = true }.start()
    }

    /** The small chip opens the radio tab; the tab itself owns playing and stopping. */

    /** «جرجا · سوهاج» — but never «القاهرة · القاهرة»: the governorate is only shown when it adds. */
    private fun cityLabel(name: String): String {
        if (name.isBlank()) return getString(R.string.city_unknown)
        // SPEC: the launch is instant — the governorate was resolved once and stored beside the
        // city, so drawing this line never opens the place table.
        // SPEC: an English interface shows the Latin name of the place, never an Arabic one.
        val shown = com.gprayer.app.core.CityLookup.displayName(this, name)
        val gov = com.gprayer.app.core.CityLookup.displayName(this, Prefs.storedGovernorate())
        return if (gov.isBlank() || gov == shown || gov == name) shown else "$shown · $gov"
    }

    private fun styleHeader() {
        // SPEC: design v19 — the screen title is Amiri 400, not the interface face.
        findViewById<TextView>(R.id.appTitle).let { it.typeface = Fonts.displayLight(this) }
        Fonts.body(metaText, this)
        Fonts.body(findViewById(R.id.nextLabel), this)
        Fonts.body(nextName, this)
        Fonts.headline(nextTime, this)
        Fonts.body(nextCountdown, this, isBold = true)
        nextCountdown.setTextColor(palette.text)
    }

    private fun buildRows() {
        val inflater = LayoutInflater.from(this)
        prayerList.removeAllViews()
        rows.clear()
        for (prayer in Prayer.all) {
            val row = inflater.inflate(R.layout.item_prayer, prayerList, false)
            row.findViewById<TextView>(R.id.rowName).text = getString(prayer.labelRes)
            Fonts.body(row.findViewById(R.id.rowName), this)
            Fonts.body(row.findViewById(R.id.rowStatus), this)
            row.findViewById<TextView>(R.id.rowTime).typeface = Fonts.display(this)
            prayerList.addView(row)
            rows[prayer] = row
        }
    }

    private fun wireActions() {
        // SPEC: the user's decision (19 Dec) - the small shortcut above the title opens the radio.
        findViewById<android.view.View?>(R.id.radioShortcut)?.setOnClickListener {
            startActivity(Intent(this, RadioActivity::class.java))
        }
        // SPEC: the counter is one tap from the home screen, beside the radio shortcut.
        val shortcut = findViewById<android.view.View?>(R.id.radioShortcut)
        val parent = shortcut?.parent as? android.view.ViewGroup
        if (shortcut != null && parent != null) {
            val counter = android.widget.ImageButton(this).apply {
                setImageResource(R.drawable.ic_set_tasbih)
                background = null
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(palette.gold)
                contentDescription = getString(R.string.tasbih_title)
                setOnClickListener {
                    startActivity(Intent(this@MainActivity, com.gprayer.app.ui.TasbihActivity::class.java))
                }
            }
            val side = (44 * resources.displayMetrics.density).toInt()
            parent.addView(counter, parent.indexOfChild(shortcut), android.view.ViewGroup.LayoutParams(side, side))
        }
        // SPEC: design v19 — the header carries no buttons; every destination is on the
        // bottom bar, and the city is changed from the picker in Settings.
        metaText.setOnClickListener {
            PlaceDialogs.show(this, palette) {
                TimesRepository.resetCache()
                refresh()
            }
        }
    }

    override fun onResume() {
        super.onResume()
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

        // SPEC: design v19 screen 01 — the header line is «city · hijri · method», exactly as
        // the design draws it; the next-prayer block carries the time, the name and the countdown.
        metaText.text = getString(
            R.string.home_meta_line,
            cityLabel(Prefs.city),
            Formats.hijri(this, now.toLocalDate(), Prefs.hijriOffset),
            getString(Prefs.method.labelRes)
        )
        val nextAt = today.atOrNull(next.prayer)
        // SPEC: design v19 prints the clock time alone — no ص/م suffix on this screen.
        nextTime.text = nextAt?.let { Formats.timeParts(this, it).first }
            ?: getString(R.string.time_unavailable)
        nextName.text = getString(next.prayer.labelRes)
        val remaining = next.remainingAt(now)
        nextCountdown.text = getString(R.string.next_countdown, shortCountdown(remaining))
        // v20: the period bar shows how much of the wait between the two prayers has passed.
        val total = Duration.between(next.previousAt, next.at).seconds.coerceAtLeast(1)
        val done = total - remaining.seconds
        periodProgress.progress = ((done * 1000) / total).coerceIn(0, 1000).toInt()
        prayerTrack.set(current, next.prayer, done.toFloat() / total.toFloat())
        updateRows(today, current, next.prayer)
        paintCards()
    }

    // ------------------------------------------------------------- the two cards

    private fun styleCards() {
        findViewById<TextView?>(R.id.ayahCardTitle)?.let { Fonts.body(it, this, isBold = true) }
        // Fully vocalised Quran text: the mushaf face, not the interface face.
        findViewById<TextView?>(R.id.ayahCardText)?.let { it.typeface = Fonts.script(this) }
        findViewById<TextView?>(R.id.ayahCardRef)?.let { Fonts.body(it, this) }
        findViewById<TextView?>(R.id.wirdCardTitle)?.let { Fonts.body(it, this, isBold = true) }
        findViewById<TextView?>(R.id.wirdCardPage)?.let { Fonts.headline(it, this) }
        findViewById<TextView?>(R.id.wirdCardPercent)?.let { Fonts.body(it, this) }
    }

    /**
     * SPEC: the user's request (19 Dec) - «آية اليوم» and «وردك النهاردة» sit under the times.
     * Each card hides itself when it has nothing to say, so the screen never shows an empty
     * box: the ayah card waits for the text, the wird card needs a position or a khatma.
     */
    private fun paintCards() {
        paintAyahCard()
        paintWirdCard()
    }

    private fun paintAyahCard() {
        val card = findViewById<View?>(R.id.ayahCard) ?: return
        val body = findViewById<TextView>(R.id.ayahCardText)
        val ref = findViewById<TextView>(R.id.ayahCardRef)
        val today = LocalDate.now(Prefs.zone())
        val verse = DailyAyah.peek(today)
        if (verse == null) {
            card.visibility = View.GONE
            loadAyahOnce(today)
            return
        }
        body.text = verse.text
        ref.text = getString(R.string.ayah_card_ref, QuranMeta.name(verse.surah), Digits.of(verse.ayah))
        card.visibility = View.VISIBLE
        card.setOnClickListener {
            val intent = Intent(this, QuranReaderActivity::class.java)
            intent.putExtra(QuranReaderActivity.EXTRA_SURAH, verse.surah)
            intent.putExtra(QuranReaderActivity.EXTRA_AYAH, verse.ayah)
            startActivity(intent)
        }
    }

    /**
     * The whole mushaf is one bundled file: reading it on the main thread would stall the first
     * frame, so it is read once, off the main thread, and kept for the day. A day that fails is
     * not retried on every repaint - the card simply stays away until tomorrow.
     */
    private fun loadAyahOnce(day: LocalDate) {
        if (ayahLoading || ayahFailedDay == day.toEpochDay()) return
        ayahLoading = true
        val app = applicationContext
        Thread {
            val verse = try {
                DailyAyah.get(app, day)
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                ayahLoading = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (verse == null) ayahFailedDay = day.toEpochDay() else paintAyahCard()
            }
        }.apply { isDaemon = true }.start()
    }

    /** «صفحة ١٢٣» and how much of the khatma is done; nothing at all when neither is known. */
    private fun paintWirdCard() {
        val card = findViewById<View?>(R.id.wirdCard) ?: return
        val pageText = findViewById<TextView>(R.id.wirdCardPage)
        val percentText = findViewById<TextView>(R.id.wirdCardPercent)
        val spot = ReadingPosition.get(this)
        val page = spot?.page?.takeIf { it in 1..QuranPages.PAGE_COUNT }
            ?: Prefs.quranLastPage.takeIf { it in 2..QuranPages.PAGE_COUNT }
        val khatma = KhatmaScheduler.started(this)
        if (page == null && !khatma) {
            card.visibility = View.GONE
            return
        }
        card.visibility = View.VISIBLE
        if (page == null) {
            pageText.visibility = View.GONE
        } else {
            pageText.visibility = View.VISIBLE
            pageText.text = getString(R.string.index_mark_meta, Digits.of(page))
        }
        if (khatma) {
            percentText.visibility = View.VISIBLE
            percentText.text = getString(
                R.string.wird_card_progress,
                Digits.of(KhatmaScheduler.progressPercent(this))
            )
        } else {
            percentText.visibility = View.GONE
        }
        card.setOnClickListener {
            val intent = Intent(this, QuranReaderActivity::class.java)
            if (page != null) intent.putExtra(QuranReaderActivity.EXTRA_PAGE, page)
            startActivity(intent)
        }
    }

    /** «١:٢٣» — hours and minutes only, which is what the design prints under the time. */
    private fun shortCountdown(duration: Duration): String {
        val total = duration.seconds.coerceAtLeast(0)
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        return com.gprayer.app.core.Digits.of(
            if (hours > 0) String.format(java.util.Locale.US, "%d:%02d", hours, minutes)
            else String.format(java.util.Locale.US, "%d", minutes)
        )
    }

    private fun updateRows(today: DayTimes, current: Prayer?, next: Prayer) {
        for ((prayer, row) in rows) {
            // SPEC: design v19 — the copper row is the next prayer, the one the block above shows.
            val isNext = prayer == next
            val name = row.findViewById<TextView>(R.id.rowName)
            val time = row.findViewById<TextView>(R.id.rowTime)
            val status = row.findViewById<TextView>(R.id.rowStatus)

            // A polar day has no such time at all: the row says so instead of crashing.
            val at = today.atOrNull(prayer)
            time.text = if (at != null) {
                Formats.timeParts(this, at).first
            } else {
                getString(R.string.time_unavailable)
            }
            // SPEC: design v19 — the middle column says what this prayer will actually do.
            // Sunrise has no adhan, and a prayer the user switched off (or every prayer while
            // notifications are off) says so instead of claiming an adhan it will not give.
            status.text = when {
                prayer == Prayer.SUNRISE -> getString(R.string.prayer_status_none)
                !Prefs.notificationsEnabled || !Prefs.notifyFor(prayer) -> getString(R.string.prayer_status_none)
                else -> when (Prefs.prayerMode(prayer)) {
                    PrayerMode.ADHAN -> getString(R.string.prayer_status_adhan)
                    PrayerMode.VIBRATE -> getString(R.string.prayer_status_vibrate)
                    PrayerMode.SILENT -> getString(R.string.prayer_status_silent)
                }
            }
            when {
                isNext -> {
                    name.setTextColor(palette.gold)
                    time.setTextColor(palette.gold)
                    status.setTextColor(palette.gold)
                }
                else -> {
                    name.setTextColor(palette.text)
                    time.setTextColor(palette.text)
                    status.setTextColor(palette.muted)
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
            // SPEC: update notice — nothing at all when the installed version is the newest,
            // or when the reader already hid this one.
            val pending = com.gprayer.app.core.UpdateChecker.notice(this)
            if (pending == null) {
                bar.visibility = View.GONE
            } else {
                label.text = getString(R.string.update_bar, pending.versionName)
                bar.visibility = View.VISIBLE
            }
        }
        show()
        bar.setOnClickListener { openUpdatePage() }
        findViewById<View>(R.id.updateClose).setOnClickListener {
            bar.visibility = View.GONE
            com.gprayer.app.core.UpdateChecker.dismiss(this)
        }
        com.gprayer.app.core.UpdateChecker.checkIfDue(this) { show() }
    }

    /**
     * SPEC: day 2 — while any of the four adhan checks is missing, the home screen says so
     * and one tap opens the readiness screen. It stays until the checks pass.
     */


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
        val last = try {
            LocationHelper.lastKnown(this)
        } catch (e: SecurityException) {
            // The permission was revoked between the check and the call: the saved city stands.
            null
        }
        if (last != null) {
            applyAutoCityInBackground(last.latitude, last.longitude)
            return
        }
        pendingFix = LocationHelper.requestOnce(this, 12000) { location ->
            if (location != null) applyAutoCityInBackground(location.latitude, location.longitude)
        }
    }

    /**
     * SPEC: the launch is instant — the place table and the alarm bookkeeping are the slow part
     * of finding the city, so they run off the main thread. The screen has already drawn with
     * the saved city by then; it is repainted only if the fix actually moved the place.
     */
    private fun applyAutoCityInBackground(lat: Double, lon: Double) {
        if (Prefs.cityManual) return
        Thread {
            var repaint = false
            try {
                val name = CityLookup.nearest(this, lat, lon)
                if (!name.isNullOrBlank()) {
                    Prefs.city = name
                    Prefs.storeGovernorate(name, CityLookup.governorateOf(this, name))
                    CityLookup.nearestHit(this, lat, lon)?.let {
                        Prefs.country = it.country
                        Prefs.storeCountry(it.country)
                    }
                    Prefs.lat = lat
                    Prefs.lon = lon
                    Prefs.hasLocation = true
                    CalcMethod.applyForPlace(this, lat, lon)
                    TimesRepository.resetCache()
                    PrayerAlarmScheduler.reschedule(this)
                    PrayerWidgetProvider.refreshAll(this)
                    repaint = true
                }
            } catch (e: Exception) {
                // A fix that cannot be used leaves the saved city in place; nothing is hidden.
                repaint = false
            }
            if (repaint) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    refresh()
                }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun distanceFromHome(lat: Double, lon: Double): Double {
        val results = FloatArray(1)
        android.location.Location.distanceBetween(lat, lon, Prefs.lat, Prefs.lon, results)
        return results[0].toDouble()
    }

    /**
     * SPEC: a phone whose location is off, or whose permission was refused, is told plainly and
     * given the one button that fixes it. The saved city keeps the times right meanwhile, and
     * the fix is asked for once per launch, never in a loop.
     */
    private fun paintLocationNotice() {
        val note = findViewById<TextView>(R.id.highLatNote) ?: return
        val permitted = LocationHelper.hasPermission(this)
        val manager = getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
        val serviceOn = manager != null && (
            manager.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) ||
                manager.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER)
            )
        if (permitted && serviceOn) return
        note.visibility = View.VISIBLE
        note.text = if (!permitted) {
            getString(R.string.location_permission_off, com.gprayer.app.core.CityLookup.displayName(this, Prefs.city))
        } else {
            getString(R.string.location_service_off, com.gprayer.app.core.CityLookup.displayName(this, Prefs.city))
        }
        note.setOnClickListener {
            if (!permitted) {
                requestLocation()
            } else {
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                } catch (e: Exception) {
                    android.widget.Toast.makeText(this, R.string.error_generic, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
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

    /**
     * SPEC: the user's decision (19 Dec) — the photo is behind the whole screen, the next prayer,
     * the times and the bar float on it as glass, and the status and navigation bars are see-
     * through so the photo reaches the edges. The glass itself is drawn by [aqsaBg]; the blocks
     * only register their rectangles, so nothing sits on top of anything else.
     */
    private fun installAqsaGlass() {
        aqsaBg = findViewById(R.id.aqsaBg)
        aqsaBg.bindPalette(palette)
        aqsaBg.attachPane(findViewById(R.id.nextPane), 28f)
        aqsaBg.attachPane(findViewById(R.id.timesPane), 28f)
        aqsaBg.attachPane(findViewById(R.id.wirdCard), 28f)
        aqsaBg.attachPane(findViewById(R.id.ayahCard), 28f)
        aqsaBg.attachPane(
            findViewById(R.id.bottomTabs), 0f,
            tintAlpha = if (palette.night) 132 else 112, veilAlpha = 0
        )
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs).setGlassMode(true)
        findViewById<android.widget.ScrollView>(R.id.homeScroll)
            .setOnScrollChangeListener { _, _, _, _, _ -> aqsaBg.invalidate() }
        goEdgeToEdge()
    }

    /** The photo runs under both system bars; the content keeps its own distance from them. */
    private fun goEdgeToEdge() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
            .isAppearanceLightStatusBars = !palette.night
        val content = findViewById<View>(R.id.homeContent)
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    override fun onDestroy() {
        pendingFix?.invoke()
        pendingFix = null
        super.onDestroy()
    }
}
