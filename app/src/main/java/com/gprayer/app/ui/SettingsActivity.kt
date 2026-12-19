package com.gprayer.app.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.gprayer.app.R
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.res.ResourcesCompat
import com.gprayer.app.core.AdhanSound
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.AsrMadhab
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HighLat
import com.gprayer.app.core.LocationHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Places
import com.gprayer.app.core.PrayerMode
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Backup
import com.gprayer.app.core.DailyScheduler
import com.gprayer.app.core.Formats
import com.gprayer.app.core.KhatmaScheduler
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.UpdateChecker
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.PrayerWidgetProvider
import java.util.Locale

class SettingsActivity : BaseActivity() {

    private companion object {
        /** How many sources the licences screen lists; the settings row shows this number. */
        const val REQ_LOCATION = 21
        const val REQ_PICK_AUDIO = 22
        const val REQUEST_BACKUP_OUT = 9101
        const val REQUEST_BACKUP_IN = 9102
    }

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        container = findViewById(R.id.settingsContainer)

        // SPEC: design v19 screen 06 — this is a tab destination, so it carries no back arrow.
        Fonts.headline(findViewById(R.id.screenTitle), this)
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs)?.show(BottomNav.SETTINGS)
        build()
    }

    /**
     * SPEC: the user's decision (19 Dec) - a permission is asked where it is needed. Turning the
     * adhan on is the moment notifications matter, and it is asked once, not at every launch.
     */
    private fun askNotificationsIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            this, android.Manifest.permission.POST_NOTIFICATIONS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) return
        androidx.core.app.ActivityCompat.requestPermissions(
            this, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 21
        )
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ UI kit

    private var advancedOpen = false
    private var checkingUpdate = false

    private fun build() {
        container.removeAllViews()

        // ---- 1) الموقع والمواقيت ----
        section(R.string.sec_place_times)
        valueRow(R.string.city_label, Prefs.city.ifBlank { getString(R.string.city_unknown) }) {
            searchCity()
        }
        // SPEC: the first-run picker is reachable at any time — an install that already has
        // data, or a reader who declined the permission, can still set their city here.
        actionRow(R.string.pick_city_open) {
            startActivity(Intent(this, CityPickerActivity::class.java))
        }
        valueRow(R.string.location_mode, if (Prefs.hasLocation) R.string.location_mode_gps else R.string.location_mode_manual) {
            choose(getString(R.string.location_mode), listOf(
                true to getString(R.string.location_mode_gps),
                false to getString(R.string.location_mode_manual)
            ), Prefs.hasLocation) { gps ->
                Prefs.hasLocation = gps
                if (gps) requestLocation() else editCoordinates()
                build()
            }
        }

        valueRow(R.string.method_title, getString(Prefs.method.labelRes)) {
            choose(getString(R.string.method_title), CalcMethod.values().map { it to getString(it.labelRes) }, Prefs.method) {
                Prefs.method = it
                // SPEC: a method chosen by hand wins over the city's own country from now on.
                Prefs.methodPickedByHand = true
                refreshEverything()
                build()
            }
        }
        valueRow(R.string.offsets_title, offsetsLabel()) { editOffsets() }
        valueRow(R.string.highlat_title, getString(Prefs.highLat.labelRes)) {
            choose(
                getString(R.string.highlat_title),
                HighLat.values().map { it to getString(it.labelRes) },
                Prefs.highLat
            ) { picked ->
                Prefs.highLat = picked
                refreshEverything()
                build()
            }
        }
        valueRow(R.string.madhab_title, getString(Prefs.madhab.labelRes)) {
            choose(getString(R.string.madhab_title), AsrMadhab.values().map { it to getString(it.labelRes) }, Prefs.madhab) {
                Prefs.madhab = it
                refreshEverything()
                build()
            }
        }

        // ---- 3) الأذان ----
        section(R.string.sec_adhan)
        switchRow(R.string.adhan_enabled, Prefs.adhanEnabled) {
            Prefs.adhanEnabled = it
            if (it) askNotificationsIfNeeded()
        }
        // SPEC: the row may carry a file name (`adhan_makkah.mp3`); it is an identifier, so it is
        // never run through the digit converter.
        identifierRow(R.string.adhan_sound, soundLabel(Prefs.adhanSound)) { chooseSound() }
        // The readiness check is a diagnostic, not a setting: محمد saw "٣ بنود ناقصة" on the
        // screen and it read like a fault in his phone, so it sits in About, behind one quiet row.
        // SPEC: the iqama times live here, not on a library card.
        valueRow(
            R.string.iqama_title,
            resources.getQuantityString(R.plurals.iqama_minutes, Prefs.iqamaMinutes, Prefs.iqamaMinutes)
        ) {
            startActivity(Intent(this, IqamaActivity::class.java))
        }
        // SPEC: adhan, vibrate or silent, prayer by prayer. The chooser existed but nothing
        // opened it, so vibrate could not be chosen at all.
        valueRow(R.string.prayer_mode_title, getString(R.string.prayer_mode_row_sub)) { editModes() }
        // Sunrise is a time, not a prayer: it has no adhan and no sound switch.
        // Each prayer says its own state in words, so a row of identical green circles never
        // leaves you guessing which prayer is on adhan and which is silent.
        for (prayer in Prayer.five) {
            val row = baseRow()
            rowTitle(row, getString(prayer.labelRes))
            rowValue(row, modeLabel(Prefs.prayerMode(prayer)))
            val toggle = com.gprayer.app.ui.views.LampSwitchView(this)
            toggle.isChecked = Prefs.prayerMode(prayer) == PrayerMode.ADHAN
            toggle.onToggle = { on ->
                Prefs.setPrayerMode(prayer, if (on) PrayerMode.ADHAN else PrayerMode.SILENT)
                NotificationHelper.ensureChannels(this)
                PrayerAlarmScheduler.reschedule(this)
            }
            row.addView(toggle)
            row.setOnClickListener { toggle.performClick() }
        }
        // ---- 4) الإشعارات والمناسبات ----
        // SPEC: one section for everything that can speak to the reader, with four group
        // headings inside it - prayer, daily reminders, occasions, general.
        section(R.string.notif_section_title)

        groupLabel(R.string.notif_group_prayer)
        switchRow(R.string.notifications_enabled, Prefs.notificationsEnabled) {
            Prefs.notificationsEnabled = it
            PrayerAlarmScheduler.reschedule(this)
        }
        // SPEC: each kind of reminder is switched on its own, so turning the adhkar off never
        // silences the khatma, and the master switch still stops everything.
        switchRow(R.string.dnd_bypass, dndAllowed()) {
            // SPEC: the switch follows the system grant; refusing simply leaves it off.
            openDndSettings()
            build()
        }
        valueRow(R.string.pre_alert_row, preAlertLabel()) {
            val options = listOf(0, 5, 10, 15)
            choose(getString(R.string.pre_alert_row), options.map { it to preAlertLabelFor(it) }, Prefs.preAlertMinutes) {
                PrayerAlarmScheduler.setPreAlertMinutes(this, it)
                build()
            }
        }

        switchRow(
            R.string.countdown_channel,
            com.gprayer.app.core.CountdownNotification.enabled(this)
        ) { on ->
            com.gprayer.app.core.CountdownNotification.setEnabled(this, on)
        }

        groupLabel(R.string.notif_group_daily)
        switchRow(R.string.notif_adhkar_switch, Prefs.adhkarRemindersOn) {
            Prefs.adhkarRemindersOn = it
            com.gprayer.app.notify.ReminderScheduler.reschedule(this)
        }
        switchRow(R.string.notif_khatma_switch, Prefs.khatmaReminderOn) {
            Prefs.khatmaReminderOn = it
            // The khatma reminder re-arms itself daily; the switch alone decides if it shows.
        }
        switchRow(R.string.notif_wird_switch, Prefs.wirdReminderOn) {
            Prefs.wirdReminderOn = it
            com.gprayer.app.notify.WirdScheduler.reschedule(this)
        }
        // SPEC: the user's request (19 Dec) - the ayah of the day has its own notification at a
        // time he picks. It rides the silent reminder channel, so it never makes a sound.
        switchRow(R.string.daily_ayah_notify, Prefs.dailyEnabled) { on ->
            Prefs.dailyEnabled = on
            Prefs.dailyKind = 0
            if (on) askNotificationsIfNeeded()
            DailyScheduler.reschedule(this)
            build()
        }
        if (Prefs.dailyEnabled) {
            valueRow(
                R.string.daily_ayah_time,
                Formats.clockTime(this, Prefs.dailyHour, Prefs.dailyMinute)
            ) { pickDailyTime() }
        }
        // SPEC: the occasions are worked out on the phone from the Hijri table, each with its
        // own switch, and the notification only lands on the day itself.
        groupLabel(R.string.notif_group_occasions)
        for (occasion in com.gprayer.app.notify.OccasionScheduler.ALL) {
            switchRow(
                com.gprayer.app.notify.NotificationHelper.occasionLabel(occasion),
                Prefs.occasionOn(occasion)
            ) { on ->
                Prefs.setOccasion(occasion, on)
                com.gprayer.app.notify.OccasionScheduler.reschedule(this)
            }
        }

        groupLabel(R.string.notif_group_general)
        switchRow(R.string.notif_general_download, Prefs.notifyDownload) { Prefs.notifyDownload = it }
        switchRow(R.string.notif_general_update, Prefs.notifyUpdate) { Prefs.notifyUpdate = it }
        switchRow(R.string.notif_general_backup, Prefs.notifyBackup) { Prefs.notifyBackup = it }

        // ---- 5) القرآن والقراءة ----
        section(R.string.sec_quran)
        // SPEC: tajweed colouring is a reading setting, so it also lives here and not only in
        // the reader's own sheet — that is where people look for it.
        switchRow(R.string.sheet_tajweed_switch, Prefs.tajweed) {
            Prefs.tajweed = it
            build()
        }
        valueRow(R.string.continue_reading_title, continueLabel()) {
            Prefs.continuePage = 0
            build()
        }

        // ---- 4) المظهر واللغة ----
        section(R.string.sec_theme)
        valueRow(R.string.theme_title, themeLabel()) { chooseTheme() }
        valueRow(R.string.language_title, languageLabel()) {
            // SPEC: the interface speaks the eight languages the app ships, and the list says
            // each one in its own script, never in the language of the screen it is listed on.
            choose(getString(R.string.language_title), com.gprayer.app.core.LocaleHelper.DISPLAY,
                Prefs.language) { lang ->
                Prefs.language = lang
                com.gprayer.app.core.TranslationRepository.followLanguage(this)
                // The widget is drawn once and then sits on the launcher: nothing else would
                // redraw it in the new language before the next prayer.
                com.gprayer.app.widget.Widgets.refreshAll(this)
                com.gprayer.app.widget.ContinueWidgetProvider.refreshAll(this)
                com.gprayer.app.widget.AyahWidgetProvider.refreshAll(this)
                com.gprayer.app.widget.WidgetScheduler.ensureTick(this)
                recreate()
            }
        }

        // ---- 5) البيانات والمساحة ----
        section(R.string.sec_data)
        actionRow(R.string.backup_export) { createBackup() }
        actionRow(R.string.backup_import) { restoreBackup() }
        // SPEC: settings → space and downloads — one screen for every downloaded pack.
        actionRow(R.string.space_title) { startActivity(Intent(this, SpaceActivity::class.java)) }
        actionRow(R.string.downloads_title) { startActivity(Intent(this, DownloadsActivity::class.java)) }
        // SPEC: recitations are megabytes; the default is to wait for Wi-Fi.
        switchRow(R.string.downloads_wifi_only, Prefs.wifiOnlyDownloads) { Prefs.wifiOnlyDownloads = it }

        // ---- 6) عن التطبيق ----
        section(R.string.sec_about)
        // SPEC: the readiness screen is a real diagnostic that was declared in the manifest with
        // no way in at all. One quiet row here, not a banner on the home screen.
        actionRow(R.string.readiness_title) {
            startActivity(Intent(this, AdhanReadinessActivity::class.java))
        }
        // SPEC: the user's decision (19 Dec) - the build fingerprint is a diagnostic, not a
        // line for the screen: it stays behind a long press on the version row.
        infoRow(getString(R.string.about_app_name) + " · " + getString(R.string.about_version, versionName()))
            .setOnLongClickListener {
                showBuildFingerprint()
                true
            }
        infoRow(getString(R.string.about_installed_version, versionName(), versionCode().toString()))
        actionRow(R.string.update_check) { runUpdateCheck() }
        // SPEC: the user's decision (19 Dec) - no rating prompt and no rating row anywhere.
        valueRow(R.string.alarms_title, getString(R.string.alarms_row_sub)) {
            startActivity(Intent(this, AlarmsActivity::class.java))
        }
        valueRow(R.string.about_licenses, getString(R.string.licences_count, licenseCount())) { showLicenses() }
        // SPEC: Tanzil's terms ask for a link back because we ship more than three translations.
        // The URL is printed in the line itself, so the attribution reads without a tap; the row
        // opens the page for anyone who wants the terms.
        val tanzil = infoRow(getString(R.string.about_quran_tanzil))
        tanzil.setTextColor(palette.gold)
        tanzil.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://tanzil.net/trans/")))
            } catch (e: Exception) {
                // A phone with no browser keeps the line, which already carries the address.
            }
        }
        infoRow(getString(R.string.about_privacy_net))
    }

    /** Manual city search over the bundled GeoNames list - Arabic or English, offline. */
    private fun searchCity() {
        val density = resources.displayMetrics.density
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((18 * density).toInt(), (8 * density).toInt(), (18 * density).toInt(), (4 * density).toInt())
        }
        val input = android.widget.EditText(this).apply {
            hint = getString(R.string.city_search_hint)
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            Fonts.body(this, this@SettingsActivity)
        }
        wrapper.addView(input)
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrapper.addView(results)
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.city_search_title)
            .setView(android.widget.ScrollView(this).apply { addView(wrapper) })
            .setNegativeButton(R.string.close, null)
            .create()
        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                results.removeAllViews()
                val hits = com.gprayer.app.core.CityLookup.search(this@SettingsActivity, s?.toString().orEmpty())
                for (hit in hits) {
                    val row = TextView(this@SettingsActivity).apply {
                        text = hit.name + " · " + hit.latin
                        textSize = 14.5f
                        setTextColor(palette.text)
                        setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())
                    }
                    row.setOnClickListener {
                        Prefs.lat = hit.lat
                        Prefs.lon = hit.lon
                        Prefs.city = hit.name
                        Prefs.cityManual = true
                        Prefs.hasLocation = false
                        CalcMethod.applyForPlace(this@SettingsActivity, hit.lat, hit.lon)
                        com.gprayer.app.core.TimesRepository.resetCache()
                        PrayerAlarmScheduler.reschedule(this@SettingsActivity)
                        PrayerWidgetProvider.refreshAll(this@SettingsActivity)
                        dialog.dismiss()
                        build()
                    }
                    results.addView(row)
                }
            }
        })
        dialog.show()
        dialog.window?.setBackgroundDrawable(panelBackground())
    }

    private fun panelBackground(): android.graphics.drawable.GradientDrawable {
        val density = resources.displayMetrics.density
        return android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 18 * density
            setColor(palette.card)
            setStroke((1 * density).toInt(), palette.stroke)
        }
    }

    /** "صفحة ١٢٣" or "مفيش" - the place the reader asked to carry on from. */
    private fun continueLabel(): String {
        val page = Prefs.continuePage
        return if (page <= 0) getString(R.string.continue_none) else getString(R.string.page_label, page)
    }

    private fun preAlertLabelFor(minutes: Int): String =
        if (minutes <= 0) getString(R.string.pre_alert_off)
        else resources.getQuantityString(R.plurals.pre_alert_minutes, minutes, minutes)


    private fun fontScaleLabel(): String = when {
        Prefs.fontScale <= 0.95f -> getString(R.string.font_small)
        Prefs.fontScale <= 1.05f -> getString(R.string.font_normal)
        Prefs.fontScale <= 1.2f -> getString(R.string.font_large)
        else -> getString(R.string.font_xlarge)
    }

    private fun createBackup() {
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "gprayer-backup.json")
            startActivityForResult(intent, REQUEST_BACKUP_OUT)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.backup_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun restoreBackup() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
            startActivityForResult(intent, REQUEST_BACKUP_IN)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.backup_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun runUpdateCheck() {
        if (checkingUpdate) return
        checkingUpdate = true
        Toast.makeText(this, R.string.update_checking, Toast.LENGTH_SHORT).show()
        UpdateChecker.fetch(this) { remote ->
            checkingUpdate = false
            if (remote == null) {
                // The check could not run: still take the user where the releases live.
                openUpdatePage()
                return@fetch
            }
            showUpdateResult(remote)
        }
    }

    /** Opens the store page, or the releases page until the store page exists. */
    private fun openUpdatePage() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(com.gprayer.app.core.UpdateLinks.target())))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.update_no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showUpdateResult(remote: UpdateChecker.Remote) {
        val current = UpdateChecker.currentVersionCode(this)
        if (remote.versionCode > current) {
            startUpdate(remote)
        } else {
            Toast.makeText(this, R.string.update_current, Toast.LENGTH_SHORT).show()
        }
    }

    /** Downloads the new APK in-app and installs it over this one, keeping user data. */
    private fun startUpdate(remote: UpdateChecker.Remote) {
        if (!com.gprayer.app.core.UpdateInstaller.canInstall(this)) {
            val dialog = AlertDialog.Builder(this)
                .setTitle(R.string.update_install_title)
                .setMessage(R.string.update_install_body)
                .setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.update_install_open) { _, _ ->
                    try {
                        startActivity(
                            Intent(
                                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:$packageName")
                            )
                        )
                    } catch (e: Exception) {
                        openUpdatePage()
                    }
                }
                .create()
            tintDialog(dialog)
            dialog.show()
            return
        }
        if (remote.downloadUrl.isBlank()) {
            openUpdatePage()
            return
        }
        val progress = android.app.ProgressDialog(this)
        progress.setMessage(getString(R.string.update_downloading))
        progress.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL)
        progress.max = 100
        progress.setCancelable(false)
        progress.setButton(android.content.DialogInterface.BUTTON_NEGATIVE, getString(R.string.cancel)) { d, _ ->
            com.gprayer.app.core.UpdateInstaller.cancel()
            d.dismiss()
        }
        progress.show()
        com.gprayer.app.core.UpdateInstaller.download(
            this,
            remote.downloadUrl,
            remote.sha256,
            { percent -> runOnUiThread { progress.progress = percent } },
            { file ->
                runOnUiThread {
                    progress.dismiss()
                    if (!com.gprayer.app.core.UpdateInstaller.install(this, file)) {
                        Toast.makeText(this, R.string.update_failed, Toast.LENGTH_SHORT).show()
                        openUpdatePage()
                    }
                }
            },
            { reason ->
                runOnUiThread {
                    progress.dismiss()
                    if (reason != "cancelled") {
                        Toast.makeText(this, R.string.update_failed, Toast.LENGTH_SHORT).show()
                        openUpdatePage()
                    }
                }
            }
        )
    }

    private fun tintDialog(dialog: AlertDialog) {
        val density = resources.displayMetrics.density
        val bg = GradientDrawable()
        bg.cornerRadius = 18 * density
        bg.setColor(palette.card)
        bg.setStroke((1 * density).toInt(), palette.stroke)
        dialog.window?.setBackgroundDrawable(bg)
    }

    private fun preAlertLabel(): String {
        val minutes = Prefs.preAlertMinutes
        return if (minutes == 0) getString(R.string.pre_alert_off)
        else resources.getQuantityString(R.plurals.pre_alert_minutes, minutes, minutes)
    }

    private fun preAlertOption(minutes: Int): String =
        if (minutes == 0) getString(R.string.pre_alert_off)
        else resources.getQuantityString(R.plurals.pre_alert_minutes, minutes, minutes)

    private fun offsetSummary(): String {
        val changed = Prayer.all.count { Prefs.minuteOffset(it) != 0 }
        return if (changed == 0) getString(R.string.offset_none) else getString(R.string.offset_summary, changed)
    }

    private fun modeSummary(): String {
        val modes = Prayer.five.map { Prefs.prayerMode(it) }
        return if (modes.all { it == PrayerMode.ADHAN }) getString(R.string.mode_adhan)
        else Prayer.five.count { Prefs.prayerMode(it) != PrayerMode.ADHAN }.toString() + " / " + Prayer.five.size
    }

    /** ± minutes per prayer, applied on top of the calculation. */
    private fun editOffsets() {
        val density = resources.displayMetrics.density
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding((18 * density).toInt(), (8 * density).toInt(), (18 * density).toInt(), (8 * density).toInt())

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.prayer_times_adjust)
            .setView(content)
            .setNegativeButton(R.string.close, null)
            .create()

        val labels = HashMap<Prayer, TextView>()
        fun refreshLabels() {
            for ((prayer, view) in labels) {
                val offset = Prefs.minuteOffset(prayer)
                view.text = if (offset == 0) getString(R.string.offset_none)
                else resources.getQuantityString(R.plurals.offset_minutes, offset, offset)
                view.setTextColor(if (offset == 0) palette.muted else palette.gold)
            }
        }

        for (prayer in Prayer.all) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())

            val name = TextView(this)
            name.text = getString(prayer.labelRes)
            name.textSize = 15f
            name.setTextColor(palette.text)
            name.typeface = Fonts.bold(this)
            name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            row.addView(name)

            val minus = TextView(this)
            minus.text = "−"
            minus.textSize = 18f
            minus.gravity = Gravity.CENTER
            minus.setTextColor(palette.text)
            minus.setBackgroundResource(R.drawable.chip_bg)
            minus.layoutParams = LinearLayout.LayoutParams((38 * density).toInt(), (38 * density).toInt())
            minus.setOnClickListener {
                Prefs.setMinuteOffset(prayer, Prefs.minuteOffset(prayer) - 1)
                refreshLabels()
                refreshEverything()
            }
            row.addView(minus)

            val value = TextView(this)
            value.textSize = 12.5f
            value.gravity = Gravity.CENTER
            value.typeface = Fonts.regular(this)
            value.layoutParams = LinearLayout.LayoutParams((86 * density).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
            row.addView(value)
            labels[prayer] = value

            val plus = TextView(this)
            plus.text = "+"
            plus.textSize = 18f
            plus.gravity = Gravity.CENTER
            plus.setTextColor(palette.text)
            plus.setBackgroundResource(R.drawable.chip_bg)
            plus.layoutParams = LinearLayout.LayoutParams((38 * density).toInt(), (38 * density).toInt())
            plus.setOnClickListener {
                Prefs.setMinuteOffset(prayer, Prefs.minuteOffset(prayer) + 1)
                refreshLabels()
                refreshEverything()
            }
            row.addView(plus)

            content.addView(row)
        }
        refreshLabels()
        dialog.setOnDismissListener { build() }
        dialog.show()
        tintDialog(dialog)
    }

    /** Adhan / vibrate / silent, per prayer. */
    private fun editModes() {
        val density = resources.displayMetrics.density
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding((18 * density).toInt(), (8 * density).toInt(), (18 * density).toInt(), (8 * density).toInt())

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.prayer_mode_title)
            .setView(content)
            .setNegativeButton(R.string.close, null)
            .create()

        val chips = HashMap<Prayer, MutableMap<PrayerMode, TextView>>()

        fun refreshChips() {
            for ((prayer, map) in chips) {
                val current = Prefs.prayerMode(prayer)
                for ((mode, view) in map) {
                    view.setTextColor(if (mode == current) palette.gold else palette.muted)
                    view.typeface = if (mode == current) Fonts.bold(this) else Fonts.regular(this)
                }
            }
        }

        for (prayer in Prayer.five) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())

            val name = TextView(this)
            name.text = getString(prayer.labelRes)
            name.textSize = 15f
            name.setTextColor(palette.text)
            name.typeface = Fonts.bold(this)
            name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            row.addView(name)

            val map = HashMap<PrayerMode, TextView>()
            for (mode in PrayerMode.values()) {
                val chip = TextView(this)
                chip.text = when (mode) {
                    PrayerMode.ADHAN -> getString(R.string.mode_adhan)
                    PrayerMode.VIBRATE -> getString(R.string.mode_vibrate)
                    PrayerMode.SILENT -> getString(R.string.mode_silent)
                }
                chip.textSize = 12f
                chip.gravity = Gravity.CENTER
                chip.setBackgroundResource(R.drawable.chip_bg)
                chip.setPadding((10 * density).toInt(), (6 * density).toInt(), (10 * density).toInt(), (6 * density).toInt())
                chip.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (6 * density).toInt() }
                chip.setOnClickListener {
                    Prefs.setPrayerMode(prayer, mode)
                    PrayerAlarmScheduler.reschedule(this)
                    refreshChips()
                }
                row.addView(chip)
                map[mode] = chip
            }
            chips[prayer] = map
            content.addView(row)
        }
        refreshChips()
        dialog.setOnDismissListener { build() }
        dialog.show()
        tintDialog(dialog)
    }

    /** A small caption inside a section, so one long section still reads as four groups. */
    private fun groupLabel(titleRes: Int) {
        val caption = TextView(this).apply {
            text = getString(titleRes)
            textSize = 12f
            setTextColor(palette.muted)
            setPadding(dp(20f), dp(14f), dp(20f), dp(4f))
            Fonts.body(this, this@SettingsActivity, isBold = true)
        }
        container.addView(caption)
    }

    private fun section(titleRes: Int) {
        val tv = TextView(this)
        tv.text = getString(titleRes)
        tv.textSize = 12.5f
        tv.setTextColor(palette.gold)
        Fonts.body(tv, this, isBold = true)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(20f)
        lp.bottomMargin = dp(6f)
        lp.marginStart = dp(4f)
        container.addView(tv, lp)
    }

    private fun baseRow(): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        // SPEC: design v19 screen 06 — rows are flat lines with a 1dp rule, never cards.
        row.minimumHeight = dp(46f)
        row.setPadding(dp(2f), dp(12f), dp(2f), dp(12f))
        row.isClickable = true
        row.background = ContextCompat.getDrawable(this, R.drawable.row_bottom_border)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        container.addView(row, lp)
        return row
    }

    private fun rowTitle(row: LinearLayout, text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 15f
        tv.setTextColor(palette.text)
        Fonts.body(tv, this)
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return tv
    }

    private fun rowValue(row: LinearLayout, text: String, ltr: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = text
        // Phone numbers and addresses must keep their own direction inside an RTL row.
        if (ltr) tv.textDirection = View.TEXT_DIRECTION_LTR
        tv.textSize = 13.5f
        tv.gravity = Gravity.END
        tv.setTextColor(palette.muted)
        Fonts.body(tv, this)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.marginEnd = dp(6f)
        row.addView(tv, lp)
        return tv
    }

    private fun valueRow(titleRes: Int, valueRes: Int, onClick: () -> Unit) = valueRow(titleRes, getString(valueRes), onClick)

    private fun valueRow(titleRes: Int, value: String, onClick: () -> Unit) {
        val row = baseRow()
        rowTitle(row, getString(titleRes))
        rowValue(row, value)
        row.setOnClickListener { onClick() }
    }

    /**
     * A row whose value is an identifier - the chosen adhan file, the contact address. The value
     * is shown exactly as the device spells it: Latin letters, Latin digits, left to right.
     */
    private fun identifierRow(titleRes: Int, value: String, onClick: () -> Unit) {
        val row = baseRow()
        rowTitle(row, getString(titleRes))
        com.gprayer.app.core.Digits.keepAsIs(rowValue(row, value, ltr = true))
        row.setOnClickListener { onClick() }
    }

    private fun actionRow(titleRes: Int, onClick: () -> Unit) {
        val row = baseRow()
        val tv = rowTitle(row, getString(titleRes))
        tv.setTextColor(palette.gold)
        row.setOnClickListener { onClick() }
    }


    private fun modeLabel(mode: PrayerMode): String = getString(
        when (mode) {
            PrayerMode.ADHAN -> R.string.mode_adhan
            PrayerMode.VIBRATE -> R.string.mode_vibrate
            PrayerMode.SILENT -> R.string.mode_silent
        }
    )

    private fun switchRow(titleRes: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
        val row = baseRow()
        rowTitle(row, getString(titleRes))
        val toggle = com.gprayer.app.ui.views.LampSwitchView(this)
        toggle.isChecked = checked
        toggle.onToggle = { value -> onChange(value) }
        row.addView(toggle)
        row.setOnClickListener { toggle.performClick() }
    }

    /** The address is tappable: one tap copies it, which is all a widget app needs. */
    private fun emailRow(email: String) {
        val row = baseRow()
        val title = rowTitle(row, getString(R.string.contact_email_label))
        title.setTextColor(palette.gold)
        com.gprayer.app.core.Digits.keepAsIs(rowValue(row, email, ltr = true))
        row.setOnClickListener {
            val clipboard = getSystemService(android.content.ClipboardManager::class.java)
            clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("email", email))
            Toast.makeText(this, R.string.email_copied, Toast.LENGTH_SHORT).show()
        }
    }

    /** Tapping the number opens the dialer; long press copies it. */
    private fun phoneRow(phone: String) {
        val row = baseRow()
        val title = rowTitle(row, getString(R.string.contact_phone_label))
        title.setTextColor(palette.gold)
        rowValue(row, phone, ltr = true)
        row.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$phone")))
            } catch (e: Exception) {
                copyToClipboard(phone)
            }
        }
        row.setOnLongClickListener {
            copyToClipboard(phone)
            true
        }
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("contact", text))
        Toast.makeText(this, R.string.email_copied, Toast.LENGTH_SHORT).show()
    }

    private fun infoRow(text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 13f
        tv.setTextColor(palette.muted)
        tv.setLineSpacing(dp(3f).toFloat(), 1f)
        Fonts.body(tv, this)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8f)
        lp.marginStart = dp(10f)
        lp.marginEnd = dp(10f)
        container.addView(tv, lp)
        return tv
    }

    /** The build fingerprint, for a diagnosis - never on the screen itself. */
    private fun showBuildFingerprint() {
        val text = getString(
            R.string.about_build_fingerprint,
            com.gprayer.app.BuildConfig.GIT_COMMIT,
            com.gprayer.app.BuildConfig.GIT_BRANCH,
            com.gprayer.app.BuildConfig.BUILD_TIME
        )
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setMessage(text)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ------------------------------------------------------------------ dialogs

    private fun <T> choose(title: String, items: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
        val labels = items.map { it.second }.toTypedArray()
        val index = items.indexOfFirst { it.first == selected }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(labels, index) { dialog, which ->
                onPick(items[which].first)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun textInput(title: String, initial: String, numeric: Boolean, onSave: (String) -> Unit) {
        val input = EditText(this)
        input.setText(initial)
        if (numeric) input.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        val wrapper = LinearLayout(this)
        wrapper.setPadding(dp(20f), dp(8f), dp(20f), dp(0f))
        wrapper.addView(input)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrapper)
            .setPositiveButton(R.string.save) { _, _ -> onSave(input.text.toString().trim()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** The time the ayah of the day arrives: one clock, kept in the prefs beside the hour. */
    private fun pickDailyTime() {
        android.app.TimePickerDialog(
            this,
            { _, hour, minute ->
                Prefs.dailyHour = hour
                Prefs.dailyMinute = minute
                DailyScheduler.reschedule(this)
                build()
            },
            Prefs.dailyHour,
            Prefs.dailyMinute,
            Formats.uses24HourClock(this)
        ).show()
    }

    private fun editCoordinates() {
        val wrapper = LinearLayout(this)
        wrapper.orientation = LinearLayout.VERTICAL
        wrapper.setPadding(dp(20f), dp(8f), dp(20f), dp(0f))

        fun field(hintRes: Int, initial: String): EditText {
            val et = EditText(this)
            et.hint = getString(hintRes)
            et.setText(initial)
            et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
            wrapper.addView(et)
            return et
        }

        val cityField = EditText(this)
        cityField.hint = getString(R.string.city_label)
        cityField.setText(Prefs.city)
        wrapper.addView(cityField)
        val latField = field(R.string.latitude_label, String.format(Locale.US, "%.4f", Prefs.lat))
        val lonField = field(R.string.longitude_label, String.format(Locale.US, "%.4f", Prefs.lon))

        AlertDialog.Builder(this)
            .setTitle(R.string.enter_manually)
            .setView(wrapper)
            .setPositiveButton(R.string.save) { _, _ ->
                val lat = latField.text.toString().trim().toDoubleOrNull()
                val lon = lonField.text.toString().trim().toDoubleOrNull()
                if (lat == null || lon == null || lat < -90 || lat > 90 || lon < -180 || lon > 180) {
                    Toast.makeText(this, R.string.invalid_coordinates, Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                Prefs.lat = lat
                Prefs.lon = lon
                Prefs.hasLocation = false
                CalcMethod.applyForPlace(this@SettingsActivity, lat, lon)
                val city = cityField.text.toString().trim()
                if (city.isNotEmpty()) Prefs.city = city
                TimesRepository.resetCache()
                refreshEverything()
                Toast.makeText(this, R.string.coords_saved, Toast.LENGTH_SHORT).show()
                build()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
    private fun hijriOffsetLabel(): String =
        if (Prefs.hijriOffset == 0) getString(R.string.hijri_offset_none)
        else getString(R.string.hijri_offset_value, Prefs.hijriOffset)

    private fun hijriOffsetOption(days: Int): String = when {
        days == 0 -> getString(R.string.hijri_offset_none)
        days > 0 -> "+" + getString(R.string.hijri_offset_value, days)
        else -> getString(R.string.hijri_offset_value, days)
    }

    private fun soundLabel(sound: AdhanSound): String = when (sound) {
        AdhanSound.None -> getString(R.string.adhan_sound_none)
        is AdhanSound.Bundled -> getString(R.string.adhan_sound_1)
        is AdhanSound.DeviceFile -> {
            // The name is what the row must say. If an older install stored only the uri,
            // the name is recovered from it once and kept from then on.
            var name = Prefs.adhanDeviceName
            if (name.isBlank()) {
                name = nameFromUri(sound.uri)
                if (name.isNotBlank()) Prefs.adhanDeviceName = name
            }
            if (name.isNotBlank()) getString(R.string.adhan_current_file, name)
            else getString(R.string.adhan_sound_device)
        }
    }

    /** A readable file name out of a picked uri, when the provider gives us nothing better. */
    private fun nameFromUri(uri: String): String {
        val tail = uri.substringAfterLast('/').substringAfterLast(':')
        val decoded = try {
            android.net.Uri.decode(tail)
        } catch (e: Exception) {
            tail
        }
        return decoded.trim()
    }

    /**
     * The bundled Madinah recording plus the user's own file. Both can be heard
     * before one is picked, on the alarm stream so the preview matches playback.
     */
    private fun chooseSound() {
        val density = resources.displayMetrics.density
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding((16 * density).toInt(), (8 * density).toInt(), (16 * density).toInt(), (8 * density).toInt())

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.adhan_sound)
            .setView(content)
            .setNegativeButton(R.string.close) { _, _ -> stopPreview() }
            .create()

        fun addRow(title: String, sound: AdhanSound, resId: Int?) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())

            val name = TextView(this)
            name.text = title
            name.textSize = 15f
            name.setTextColor(if (Prefs.adhanSound.encode() == sound.encode()) palette.gold else palette.text)
            name.typeface = Fonts.bold(this)
            name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            name.setOnClickListener {
                setSound(sound)
                dialog.dismiss()
            }
            row.addView(name)

            if (resId != null) {
                val listen = TextView(this)
                listen.text = getString(R.string.adhan_listen)
                listen.textSize = 12f
                listen.setTextColor(palette.gold)
                listen.typeface = Fonts.regular(this)
                listen.setBackgroundResource(R.drawable.chip_bg)
                listen.gravity = Gravity.CENTER
                listen.setPadding((12 * density).toInt(), (6 * density).toInt(), (12 * density).toInt(), (6 * density).toInt())
                listen.setOnClickListener { playPreview(resId) }
                row.addView(listen)
            }
            content.addView(row)
        }

        addRow(getString(R.string.adhan_sound_1), AdhanSound.Bundled(1), AdhanSound.resId(1))
        // SPEC: the Mecca recording, approved by the user; licence line lives in the licences screen.
        addRow(getString(R.string.adhan_sound_mecca), AdhanSound.Bundled(2), AdhanSound.resId(2))
        val deviceSound = AdhanSound.DeviceFile(
            (Prefs.adhanSound as? AdhanSound.DeviceFile)?.uri.orEmpty()
        )
        addRow(getString(R.string.adhan_sound_device), deviceSound, null)
        if (deviceSound.uri.isNotEmpty()) {
            val previewRow = LinearLayout(this)
            previewRow.orientation = LinearLayout.HORIZONTAL
            previewRow.gravity = Gravity.CENTER_VERTICAL
            val preview = TextView(this)
            preview.text = getString(R.string.adhan_sound_preview)
            preview.textSize = 12f
            preview.setTextColor(palette.gold)
            preview.typeface = Fonts.regular(this)
            preview.setBackgroundResource(R.drawable.chip_bg)
            preview.gravity = Gravity.CENTER
            preview.setPadding((12 * density).toInt(), (6 * density).toInt(), (12 * density).toInt(), (6 * density).toInt())
            preview.setOnClickListener { playPreviewUri(Uri.parse(deviceSound.uri)) }
            previewRow.addView(preview)
            content.addView(previewRow)
        }

        dialog.setOnDismissListener { stopPreview() }
        dialog.show()
        tintDialog(dialog)
    }

    private var previewPlayer: MediaPlayer? = null

    private fun stopPreview() {
        try {
            previewPlayer?.stop()
        } catch (e: Exception) {
            // Already finished.
        }
        previewPlayer?.release()
        previewPlayer = null
    }

    private fun playPreviewUri(uri: Uri) {
        stopPreview()
        try {
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setDataSource(this, uri)
            player.setOnCompletionListener { stopPreview() }
            player.setOnErrorListener { _, _, _ ->
                stopPreview()
                Toast.makeText(this, R.string.adhan_sound_unreadable, Toast.LENGTH_LONG).show()
                true
            }
            player.prepare()
            player.start()
            previewPlayer = player
        } catch (e: Exception) {
            Toast.makeText(this, R.string.adhan_sound_unreadable, Toast.LENGTH_LONG).show()
        }
    }

    private fun playPreview(resId: Int) {
        stopPreview()
        try {
            val player = MediaPlayer()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setDataSource(this, Uri.parse("android.resource://" + packageName + "/" + resId))
            player.setOnCompletionListener { stopPreview() }
            player.prepare()
            player.start()
            previewPlayer = player
        } catch (e: Exception) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }

    private fun setSound(sound: AdhanSound) {
        if (sound is AdhanSound.DeviceFile && sound.uri.isEmpty()) {
            pickAudioFile()
            return
        }
        Prefs.adhanSound = sound
        NotificationHelper.ensureChannels(this)
        PrayerAlarmScheduler.reschedule(this)
        build()
    }

    /** SPEC: settings v19 — "3 minutes early for Fajr, 2 late for Maghrib" is a real need. */
    private fun offsetsLabel(): String {
        val changed = Prayer.all.count { Prefs.minuteOffset(it) != 0 }
        return if (changed == 0) getString(R.string.offsets_none)
        else getString(R.string.offsets_changed, changed.toString())
    }

    /** How many sources the licences screen lists; kept next to it so the row never lies. */
    private fun licenseCount(): Int = com.gprayer.app.core.Sources.count(this)

    private fun dndAllowed(): Boolean {
        val manager = getSystemService(NotificationManager::class.java) ?: return false
        return manager.isNotificationPolicyAccessGranted
    }

    private fun openDndSettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openNotificationSettings() {
        try {
            val intent = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }

    private fun themeLabel(): String = when {
        Prefs.autoNight -> getString(R.string.theme_auto)
        Prefs.theme == AppTheme.WHITE -> getString(R.string.theme_white)
        Prefs.theme == AppTheme.SEPIA -> getString(R.string.theme_sepia)
        else -> getString(R.string.theme_dark)
    }

    /** Two live previews; tapping one applies it straight away. */
    private fun chooseTheme() {
        val density = resources.displayMetrics.density
        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding((16 * density).toInt(), (12 * density).toInt(), (16 * density).toInt(), (12 * density).toInt())

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.theme_preview_title)
            .setView(content)
            .setNegativeButton(R.string.close, null)
            .create()

        for (theme in AppTheme.values()) {
            val preview = Palette.of(this, theme)
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
            val bg = GradientDrawable()
            bg.cornerRadius = 14 * density
            bg.setColor(preview.card)
            // SPEC: the theme in use is marked by the card's own rule, not by a ✓ character: the
            // app's fonts carry no check glyph, and a character would come from the phone's font.
            val chosen = theme == Prefs.theme
            bg.setStroke(
                ((if (chosen) 2 else 1) * density).toInt(),
                if (chosen) preview.gold else preview.stroke
            )
            card.background = bg
            card.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * density).toInt() }

            val name = TextView(this)
            name.text = when (theme) {
                AppTheme.WHITE -> getString(R.string.theme_white)
                AppTheme.DARK -> getString(R.string.theme_dark)
                AppTheme.SEPIA -> getString(R.string.theme_sepia)
            }
            name.textSize = 15f
            name.setTextColor(preview.gold)
            name.typeface = ResourcesCompat.getFont(this, R.font.amiri_bold) ?: Fonts.bold(this)
            card.addView(name)

            val sample = TextView(this)
            sample.text = getString(R.string.theme_preview_sample)
            sample.textSize = 16f
            sample.setTextColor(preview.text)
            sample.typeface = if (theme.amiriBody) ResourcesCompat.getFont(this, R.font.amiri_regular)
            else ResourcesCompat.getFont(this, R.font.tajawal_regular)
            sample.setPadding(0, (8 * density).toInt(), 0, (4 * density).toInt())
            card.addView(sample)

            val note = TextView(this)
            note.text = getString(R.string.theme_preview_note)
            note.textSize = 11f
            note.setTextColor(preview.muted)
            card.addView(note)

            card.setOnClickListener {
                Prefs.theme = theme
                // SPEC: a theme picked by hand wins; «تلقائي» is the only thing that flips by clock.
                Prefs.autoNight = false
                dialog.dismiss()
                NotificationHelper.ensureChannels(this)
                PrayerWidgetProvider.refreshAll(this)
                com.gprayer.app.widget.ContinueWidgetProvider.refreshAll(this)
                com.gprayer.app.widget.AyahWidgetProvider.refreshAll(this)
                startActivity(Intent(this, SettingsActivity::class.java))
                finish()
                overridePendingTransition(0, 0)
            }
            content.addView(card)
        }

        // SPEC: the third choice — the app flips itself at maghrib and back at fajr.
        val auto = LinearLayout(this)
        auto.orientation = LinearLayout.VERTICAL
        auto.setPadding((16 * density).toInt(), (14 * density).toInt(), (16 * density).toInt(), (14 * density).toInt())
        val autoBg = GradientDrawable()
        autoBg.cornerRadius = 14 * density
        autoBg.setColor(palette.card)
        autoBg.setStroke(
            ((if (Prefs.autoNight) 2 else 1) * density).toInt(),
            if (Prefs.autoNight) palette.gold else palette.stroke
        )
        auto.background = autoBg
        auto.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = (12 * density).toInt() }
        auto.addView(TextView(this).apply {
            text = getString(R.string.theme_auto)
            textSize = 15f
            setTextColor(palette.gold)
            typeface = ResourcesCompat.getFont(this@SettingsActivity, R.font.amiri_bold)
                ?: Fonts.bold(this@SettingsActivity)
        })
        auto.addView(TextView(this).apply {
            text = getString(R.string.theme_auto_note)
            textSize = 11f
            setTextColor(palette.muted)
            setPadding(0, (8 * density).toInt(), 0, 0)
            Fonts.body(this, this@SettingsActivity)
        })
        auto.setOnClickListener {
            Prefs.autoNight = true
            dialog.dismiss()
            NotificationHelper.ensureChannels(this)
            PrayerWidgetProvider.refreshAll(this)
            com.gprayer.app.widget.ContinueWidgetProvider.refreshAll(this)
            startActivity(Intent(this, SettingsActivity::class.java))
            finish()
            overridePendingTransition(0, 0)
        }
        content.addView(auto)
        dialog.show()
        tintDialog(dialog)
    }

    private fun pickAudioFile() {
        // SPEC: the system ringtone picker, and the choice must survive a restart.
        val current = (Prefs.adhanSound as? AdhanSound.DeviceFile)?.uri?.let { Uri.parse(it) }
        val intent = Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).apply {
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALARM)
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, getString(R.string.adhan_sound_device))
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current)
        }
        try {
            startActivityForResult(intent, REQ_PICK_AUDIO)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.error_generic, Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode == RESULT_OK && (requestCode == REQUEST_BACKUP_OUT || requestCode == REQUEST_BACKUP_IN)) {
            val uri = data?.data ?: return
            if (requestCode == REQUEST_BACKUP_OUT) {
                try {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(Backup.exportJson(this).toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(this, R.string.backup_done, Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, R.string.backup_failed, Toast.LENGTH_SHORT).show()
                }
            } else {
                try {
                    val body = contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    }.orEmpty()
                    val applied = Backup.importJson(this, body)
                    if (applied < 0) {
                        Toast.makeText(this, R.string.backup_wrong_file, Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, R.string.backup_restored, Toast.LENGTH_SHORT).show()
                        PrayerWidgetProvider.refreshAll(this)
                        PrayerAlarmScheduler.reschedule(this)
                        KhatmaScheduler.reschedule(this)
                        DailyScheduler.reschedule(this)
                        recreate()
                    }
                } catch (e: Exception) {
                    Toast.makeText(this, R.string.backup_failed, Toast.LENGTH_SHORT).show()
                }
            }
            return
        }
        if (requestCode == REQ_PICK_AUDIO && resultCode == RESULT_OK) {
            val pickedUri = data?.getParcelableExtra<Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            val uri: Uri = pickedUri ?: data?.data ?: return
            val flags = (data?.flags ?: 0) and
                (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    flags or Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (e: Exception) {
                // Some providers hand out no persistable grant; we check readability below.
            }
            val readable = try {
                contentResolver.openInputStream(uri)?.use { true } ?: false
            } catch (e: Exception) {
                false
            }
            if (!readable) {
                Toast.makeText(this, R.string.adhan_sound_unreadable, Toast.LENGTH_LONG).show()
                return
            }
            // The name first: setSound rebuilds the screen, and the row must already say it.
            val picked = nameOf(uri)
            Prefs.adhanDeviceName = if (picked.isNotBlank()) picked else nameFromUri(uri.toString())
            setSound(AdhanSound.DeviceFile(uri.toString()))
            playPreviewUri(uri)
            Toast.makeText(this, R.string.adhan_sound_saved, Toast.LENGTH_SHORT).show()
        }
    }

    /** The file name to show in settings, so the choice is visible after a restart. */
    private fun nameOf(uri: android.net.Uri): String {
        val fromProvider = try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) cursor.getString(index) else null
                } else null
            }
        } catch (e: Exception) {
            null
        }
        return fromProvider?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment.orEmpty()
    }

    private fun languageLabel(): String =
        com.gprayer.app.core.LocaleHelper.DISPLAY
            .firstOrNull { it.first == com.gprayer.app.core.LocaleHelper.tag() }?.second
            ?: getString(R.string.language_arabic)

    /** The public label the user sees: V001, from the build's version code. */
    private fun publicVersion(): String = try {
        val info = packageManager.getPackageInfo(packageName, 0)
        val code = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) info.longVersionCode
        else @Suppress("DEPRECATION") info.versionCode.toLong()
        com.gprayer.app.core.Formats.publicVersion(code)
    } catch (e: Exception) {
        "V001"
    }

    private fun versionCode(): Long = try {
        val info = packageManager.getPackageInfo(packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    } catch (e: Exception) {
        0L
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0"
    } catch (e: Exception) {
        "1.0.0"
    }

    /** The full feature list, shipped as text so it can be long without XML escaping games. */
    private fun aboutText(): String = try {
        val english = resources.configuration.locales.get(0)?.language == "en"
        assets.open(if (english) "about/about_en.txt" else "about/about_ar.txt")
            .use { it.readBytes().toString(Charsets.UTF_8) }
    } catch (e: Exception) {
        getString(R.string.about_body)
    }

    private fun showAboutFeatures() {
        val scroll = android.widget.ScrollView(this)
        val text = TextView(this).apply {
            this.text = aboutText()
            textSize = 14f
            setTextColor(palette.text)
            setPadding(dp(20f), dp(12f), dp(20f), dp(12f))
            setLineSpacing(dp(3f).toFloat(), 1.15f)
        }
        Fonts.body(text, this)
        scroll.addView(text)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.about_features_title)
            .setView(scroll)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    /**
     * Only what the app actually ships: the libraries in the APK, the bundled fonts,
     * the text and data files, the adhan recordings and the icon set.
     */
    private fun showLicenses() {
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val palette = com.gprayer.app.core.Palette.of(this)
        val column = android.widget.LinearLayout(this)
        column.orientation = android.widget.LinearLayout.VERTICAL
        column.setPadding(dp(18), dp(4), dp(18), dp(14))

        fun header(text: String) {
            val t = TextView(this)
            t.text = text
            t.textSize = 13f
            t.setTextColor(palette.gold)
            t.typeface = com.gprayer.app.core.Fonts.bold(this)
            t.setPadding(0, dp(14), 0, dp(4))
            column.addView(t)
        }

        fun entry(name: String, licence: String, url: String) {
            val t = TextView(this)
            t.text = name + " — " + licence
            t.textSize = 12.5f
            t.setTextColor(palette.text)
            t.typeface = com.gprayer.app.core.Fonts.regular(this)
            t.setPadding(0, dp(7), 0, 0)
            column.addView(t)
            if (url.isBlank()) return
            // SPEC: the link is an identifier and often carries a file name; its digits are the
            // device's own, so it is drawn as its own line and never converted.
            val u = TextView(this)
            u.text = url
            u.textSize = 12.5f
            u.setTextColor(palette.muted)
            u.textDirection = View.TEXT_DIRECTION_LTR
            u.typeface = com.gprayer.app.core.Fonts.regular(this)
            u.setPadding(0, dp(2), 0, 0)
            com.gprayer.app.core.Digits.keepAsIs(u)
            column.addView(u)
        }

        for (group in com.gprayer.app.core.Sources.groups(this)) {
            header(group.title)
            for (source in group.rows) entry(source.name, source.licence, source.url)
        }

        val scroll = android.widget.ScrollView(this)
        scroll.addView(column)
        AlertDialog.Builder(this)
            .setTitle(R.string.about_licenses)
            .setView(scroll)
            .setPositiveButton(R.string.ok, null)
            .show()
    }

    // ------------------------------------------------------------------ location

    private fun requestLocation() {
        if (!LocationHelper.hasPermission(this)) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                REQ_LOCATION
            )
            return
        }
        Toast.makeText(this, R.string.locating, Toast.LENGTH_SHORT).show()
        LocationHelper.requestOnce(this) { location ->
            if (location == null) {
                Toast.makeText(this, R.string.location_failed, Toast.LENGTH_LONG).show()
                return@requestOnce
            }
            Prefs.lat = location.latitude
            Prefs.lon = location.longitude
            Prefs.hasLocation = true
            TimesRepository.resetCache()
            refreshEverything()
            Toast.makeText(this, R.string.location_saved, Toast.LENGTH_SHORT).show()
            build()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_LOCATION) {
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (granted) {
                requestLocation()
            } else {
                Toast.makeText(this, R.string.location_permission_denied, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onDestroy() {
        stopPreview()
        super.onDestroy()
    }

    private fun refreshEverything() {
        TimesRepository.resetCache()
        PrayerAlarmScheduler.reschedule(this)
        PrayerWidgetProvider.refreshAll(this)
    }
}
