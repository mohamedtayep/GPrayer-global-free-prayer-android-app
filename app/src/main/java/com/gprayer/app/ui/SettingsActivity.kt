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

class SettingsActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.SETTINGS


    private companion object {
        /** Which part of the settings to open: 0 is the list of six, 1..6 are the parts. */
        const val EXTRA_SECTION = "settings_section"
        const val SECTION_PRAYER = 1
        const val SECTION_NOTIF = 2
        const val SECTION_LOOK = 3
        const val SECTION_MUSHAF = 4
        const val SECTION_DATA = 5
        const val SECTION_ABOUT = 6

        /** How many sources the licences screen lists; the settings row shows this number. */
        const val REQ_LOCATION = 21
        const val REQ_PICK_AUDIO = 22
        const val REQUEST_BACKUP_OUT = 9101
        const val REQUEST_BACKUP_IN = 9102
    }

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout

    /** 0 is the list of six parts; anything else is one part on its own screen. */
    private var section = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        section = intent.getIntExtra(EXTRA_SECTION, 0)
        container = findViewById(R.id.settingsContainer)

        // SPEC: design v19 screen 06 — this is a tab destination, so it carries no back arrow.
        Fonts.headline(findViewById(R.id.screenTitle), this)
        if (section != 0) {
            findViewById<TextView>(R.id.screenTitle).text = partTitle(section)
            findViewById<ImageButton?>(R.id.btnBack)?.apply {
                visibility = View.VISIBLE
                setColorFilter(palette.text)
                setOnClickListener { finish() }
            }
        }
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs)?.show(BottomNav.SETTINGS)
        build()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ UI kit

    private var advancedOpen = false
    private var checkingUpdate = false

    // SPEC (2.0.0): الضبط صفحة واحدة بالسكرول — كل الأقسام ظاهرة، مفيش شاشة لكل قسم.
    private fun want(part: Int): Boolean = true

    private fun partTitle(part: Int): String = when (part) {
        SECTION_PRAYER -> getString(R.string.sec_place_times)
        SECTION_NOTIF -> getString(R.string.notif_section_title)
        SECTION_LOOK -> getString(R.string.sec_theme)
        SECTION_MUSHAF -> getString(R.string.sec_quran)
        SECTION_DATA -> getString(R.string.sec_data)
        else -> getString(R.string.sec_about)
    }

    /** The six doors, each one a short name and a line saying what is behind it. */
    private fun buildHub() {
        hubRow(getString(R.string.hub_prayer), getString(R.string.hub_prayer_sub), SECTION_PRAYER, R.drawable.ds_prayer_times)
        hubRow(getString(R.string.hub_notif), getString(R.string.hub_notif_sub), SECTION_NOTIF, R.drawable.ds_bell)
        hubRow(getString(R.string.hub_look), getString(R.string.hub_look_sub), SECTION_LOOK, R.drawable.ds_moon)
        hubRow(getString(R.string.hub_mushaf), getString(R.string.hub_mushaf_sub), SECTION_MUSHAF, R.drawable.ds_quran)
        hubRow(getString(R.string.hub_data), getString(R.string.hub_data_sub), SECTION_DATA, R.drawable.ds_download)
        hubRow(getString(R.string.hub_about), getString(R.string.hub_about_sub), SECTION_ABOUT, R.drawable.ic_m_info)
    }

    /** أقسام الضبط في كارت واحد مجمّع: عنوان + وصف صغير + أيقونة + سهم */
    private fun hubRow(title: String, subtitle: String, part: Int, mark: Int) {
        if (hubCard == null) {
            val card = LinearLayout(this)
            card.orientation = LinearLayout.VERTICAL
            card.background = ContextCompat.getDrawable(this, R.drawable.card_bg)
            card.clipToOutline = true
            card.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE)
            card.dividerDrawable = ContextCompat.getDrawable(this, R.drawable.card_divider)
            card.dividerPadding = dp(14f)
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.bottomMargin = dp(12f)
            container.addView(card, lp)
            hubCard = card
        }
        val row = baseRow()
        // الصف جوه كارت الأقسام مالوش خلفية ولا زاوية: الكارت هو اللي بيرسم الشكل
        row.background = null
        rowTitle(row, title, subtitle = subtitle, mark = mark)
        // سهم في آخر الصف: يقول إنه بيفتح شاشة
        val chevron = android.widget.ImageView(this)
        chevron.setImageResource(R.drawable.ic_chevron_left)
        chevron.setColorFilter(palette.muted)
        row.addView(chevron, LinearLayout.LayoutParams(dp(16f), dp(16f)))
        row.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java).putExtra(EXTRA_SECTION, part))
        }
    }

    private fun build() {
        container.removeAllViews()

        if (want(SECTION_PRAYER)) run {
        // ---- 1) الموقع والمواقيت ----
        section(R.string.sec_place_times)
        groupLabel(R.string.group_place)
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

        groupLabel(R.string.group_calc)
        valueRow(R.string.method_title, getString(Prefs.method.labelRes)) {
            choose(getString(R.string.method_title), CalcMethod.values().map { it to getString(it.labelRes) }, Prefs.method) {
                Prefs.method = it
                // SPEC: a method chosen by hand wins over the city's own country from now on.
                Prefs.methodPickedByHand = true
                refreshEverything()
                build()
            }
        }
        // «اتبع طريقة المدينة»: بيرجّع السلوك التلقائي اللي بيتغيّر مع المدينة.
        // بيظهر بس لما يكون فيه اختيار يدوي محفوظ، عشان ميبقاش سطر ميت.
        // سويتش ظاهر بحالته: مفعّل = الطريقة تتبع المدينة (مفيش اختيار يدوي محفوظ)
        switchRow(R.string.method_follow_city, !Prefs.methodPickedByHand) { on ->
            Prefs.methodPickedByHand = !on
            if (on) {
                com.gprayer.app.core.CalcMethod.applyForPlace(this, Prefs.lat, Prefs.lon)
            }
            com.gprayer.app.core.TimesRepository.resetCache()
            refreshEverything()
            build()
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
        groupLabel(R.string.group_adhan)
        valueRow(R.string.adhan_sound, soundLabel(Prefs.adhanSound)) { chooseSound() }

        // SPEC: adhan, vibrate or silent, prayer by prayer. The chooser existed but nothing
        // opened it, so vibrate could not be chosen at all.
        groupLabel(R.string.group_adhan_prayers)
        // SPEC (136): «تحكم كل صلاة» كان بيكرر نفس الخمس صلوات اللي تحته.
        // الخمس صلوات بقوا هم التحكم: الصف بيقول الحالة والضغط عليه بيفتح الخيارات التلاتة.
        // Sunrise is a time, not a prayer: it has no adhan and no sound switch.
        // Each prayer says its own state in words, so a row of identical green circles never
        // leaves you guessing which prayer is on adhan and which is silent.
        // SPEC (2.0.0): الصلوات الخمس في كارت واحد لوحدهم — اسم + الحالة + اللمبة
        newTileLine()
        val prayersCard = LinearLayout(this)
        prayersCard.orientation = LinearLayout.VERTICAL
        prayersCard.background = ContextCompat.getDrawable(this, R.drawable.card_bg)
        prayersCard.clipToOutline = true
        prayersCard.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE)
        prayersCard.dividerDrawable = ContextCompat.getDrawable(this, R.drawable.card_divider)
        prayersCard.dividerPadding = dp(14f)
        container.addView(prayersCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4f); bottomMargin = dp(10f) })
        for (prayer in Prayer.five) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.minimumHeight = dp(56f)
            row.setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            row.isClickable = true
            val names = LinearLayout(this)
            names.orientation = LinearLayout.VERTICAL
            val name = TextView(this)
            name.text = getString(prayer.labelRes)
            name.textSize = 15f
            name.setTextColor(palette.text)
            Fonts.body(name, this)
            names.addView(name)
            val sub = TextView(this)
            sub.text = modeLabel(Prefs.prayerMode(prayer))
            sub.textSize = 11.5f
            sub.setTextColor(palette.muted)
            Fonts.body(sub, this)
            names.addView(sub)
            row.addView(names, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val toggle = com.gprayer.app.ui.views.LampSwitchView(this)
            toggle.isChecked = Prefs.prayerMode(prayer) == PrayerMode.ADHAN
            toggle.onToggle = { on ->
                Prefs.setPrayerMode(prayer, if (on) PrayerMode.ADHAN else PrayerMode.SILENT)
                NotificationHelper.ensureChannels(this)
                PrayerAlarmScheduler.reschedule(this)
            }
            row.addView(toggle)
            row.setOnClickListener { editModes() }
            prayersCard.addView(row)
        }
        newTileLine()
        }
        if (want(SECTION_NOTIF)) run {
        // ---- 4) الإشعارات والمناسبات ----
        // SPEC: one section for everything that can speak to the reader, with four group
        // headings inside it - prayer, daily reminders, occasions, general.
        section(R.string.notif_section_title)

        groupLabel(R.string.notif_group_prayer)
        // SPEC: every notification in the app lives here, under one switch. When the master is
        // off its branches are not shown at all, so there is nothing to wonder about.
        switchRow(R.string.notifications_enabled, Prefs.notificationsEnabled) {
            Prefs.notificationsEnabled = it
            PrayerAlarmScheduler.reschedule(this)
            com.gprayer.app.notify.ReminderScheduler.reschedule(this)
            com.gprayer.app.core.AdhkarReminder.schedule(this)
            build()
        }
        if (Prefs.notificationsEnabled) {
            // SPEC: the adhan, the early reminder, the iqama, the adhkar after a prayer and the
            // daily ward are all notifications, so they live here and nowhere else in the app.
            switchRow(R.string.adhan_enabled, Prefs.adhanEnabled) {
                Prefs.adhanEnabled = it
                PrayerAlarmScheduler.reschedule(this)
            }
            valueRow(R.string.iqama_title, getString(R.string.iqama_minutes, Prefs.iqamaMinutes)) {
                chooseCompact(
                    getString(R.string.iqama_title),
                    (10..25).map { it to getString(R.string.iqama_minutes, it) },
                    Prefs.iqamaMinutes
                ) {
                    Prefs.iqamaMinutes = it
                    com.gprayer.app.notify.PrayerAlarmScheduler.reschedule(this)
                    build()
                }
            }
            valueRow(R.string.pre_alert_row, preAlertLabel()) {
                chooseCompact(
                    getString(R.string.pre_alert_row),
                    com.gprayer.app.core.Prefs.PRE_ALERT_OPTIONS.map { it to preAlertLabelFor(it) },
                    Prefs.preAlertMinutes
                ) {
                    Prefs.preAlertMinutes = it
                    PrayerAlarmScheduler.reschedule(this)
                    build()
                }
            }
            switchRow(R.string.settings_adhkar_after, Prefs.adhkarAfterPrayer) {
                Prefs.adhkarAfterPrayer = it
                com.gprayer.app.core.AdhkarReminder.schedule(this)
                build()
            }
            if (Prefs.adhkarAfterPrayer) {
                valueRow(R.string.settings_adhkar_delay, adhkarDelayLabel()) {
                    chooseCompact(
                        getString(R.string.settings_adhkar_delay),
                        listOf(15, 20, 25, 30, 45, 60).map { it to adhkarDelayLabelFor(it) },
                        Prefs.adhkarAfterMinutes
                    ) {
                        Prefs.adhkarAfterMinutes = it
                        com.gprayer.app.core.AdhkarReminder.schedule(this)
                        build()
                    }
                }
            }
            // SPEC: one daily ward reminder - the duplicate "wird" switch is gone, and this one
            // is the reminder both schedulers follow.
            switchRow(R.string.settings_ward_reminder, Prefs.wardReminderOn) {
                Prefs.wardReminderOn = it
                Prefs.wirdReminderOn = it
                com.gprayer.app.notify.ReminderScheduler.reschedule(this)
                com.gprayer.app.notify.WirdScheduler.reschedule(this)
                build()
            }
            if (Prefs.wardReminderOn) {
                valueRow(
                    R.string.settings_ward_time,
                    com.gprayer.app.core.Digits.of(
                        String.format(java.util.Locale.US, "%02d:%02d", Prefs.wardReminderHour, Prefs.wardReminderMinute)
                    )
                ) {
                    pickWardTime(Prefs.wardReminderHour, Prefs.wardReminderMinute) { hour, minute ->
                        Prefs.wardReminderHour = hour
                        Prefs.wardReminderMinute = minute
                        com.gprayer.app.notify.ReminderScheduler.reschedule(this)
                        build()
                    }
                }
            }
            // SPEC: each kind of reminder is switched on its own, so turning the adhkar off never
        // silences the khatma, and the master switch still stops everything.
        switchRow(R.string.dnd_bypass, dndAllowed()) {
            // SPEC: the switch follows the system grant; refusing simply leaves it off.
            openDndSettings()
            build()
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
        switchRow(R.string.notif_prayed_switch, Prefs.prayedReminderOn) {
            Prefs.prayedReminderOn = it
            com.gprayer.app.notify.ReminderScheduler.reschedule(this)
            build()
        }
        if (Prefs.prayedReminderOn) {
            valueRow(
                R.string.notif_prayed_switch,
                getString(R.string.notif_prayed_after, Prefs.prayedMinutes)
            ) {
                chooseCompact(
                    getString(R.string.notif_prayed_switch),
                    listOf(10, 15, 20, 30, 45, 60).map { m ->
                        m to getString(R.string.notif_prayed_after, m)
                    },
                    Prefs.prayedMinutes
                ) {
                    Prefs.prayedMinutes = it
                    com.gprayer.app.notify.ReminderScheduler.reschedule(this)
                    build()
                }
            }
        }
        switchRow(R.string.notif_white_days_switch, Prefs.whiteDaysReminderOn) {
            Prefs.whiteDaysReminderOn = it
            com.gprayer.app.notify.ReminderScheduler.reschedule(this)
            build()
        }
        switchRow(R.string.notif_khatma_switch, Prefs.khatmaReminderOn) {
            Prefs.khatmaReminderOn = it
            // The khatma reminder re-arms itself daily; the switch alone decides if it shows.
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

        }
        valueRow(R.string.alarms_title, getString(R.string.alarms_row_sub)) {
            startActivity(Intent(this, AlarmsActivity::class.java))
        }
        // SPEC: only switches that switch something. «نتيجة التنزيل» and «النسخة الاحتياطية»
        // had no notification behind them at all - the download and the backup both finish on
        // their own screen - so they are gone rather than left as decoration. The update switch
        // stays: it is the one that drives the update notice.
        groupLabel(R.string.notif_group_general)
        switchRow(R.string.notif_general_update, Prefs.notifyUpdate) { Prefs.notifyUpdate = it }

        }
        if (want(SECTION_MUSHAF)) run {
        // ---- 5) القرآن والقراءة ----
        section(R.string.sec_quran)
        // SPEC: the reader's own settings live here too, not only inside the reader sheet -
        // this is where people look for them.
        valueRow(R.string.quran_text_size, quranSizeLabel()) {
            choose(
                getString(R.string.quran_text_size),
                listOf(0.85f to getString(R.string.size_small), 1f to getString(R.string.size_medium)),
                if (Prefs.quranLargeReading) -1f else Prefs.quranTextScale
            ) { picked ->
                if (picked > 0f) {
                    Prefs.quranLargeReading = false
                    Prefs.quranTextScale = picked
                }
                build()
            }
        }
        valueRow(R.string.listen_reciter, reciterLabel()) {
            val readers = com.gprayer.app.core.QuranAudio.reciters(this)
            choose(
                getString(R.string.listen_reciter),
                readers.map { it.code to it.arabic },
                Prefs.quranReciter
            ) { code ->
                Prefs.quranReciter = code
                build()
            }
        }
        // SPEC: the row opens the page the reader stopped on. It used to WIPE the mark on a
        // single tap, which read as «the setting deleted my bookmark» - the mark is the
        // reader's, and only the reader's own answer clears it.
        valueRow(R.string.continue_reading_title, continueLabel()) {
            val page = Prefs.continuePage
            if (page <= 0) {
                Toast.makeText(this, R.string.continue_none, Toast.LENGTH_SHORT).show()
            } else {
                startActivity(
                    Intent(this, MushafReaderActivity::class.java)
                        .putExtra(MushafReaderActivity.EXTRA_PAGE, page)
                )
            }
        }

        }
        if (want(SECTION_LOOK)) run {
        // ---- 4) المظهر واللغة ----
        section(R.string.sec_theme)
        valueRow(R.string.theme_title, themeLabel()) { chooseTheme() }
        // SPEC: the clock is the reader's: twelve hours with ص/م, or twenty-four.
        valueRow(R.string.time_format_title, timeFormatLabel()) {
            chooseCompact(
                getString(R.string.time_format_title),
                listOf(false to getString(R.string.time_format_12), true to getString(R.string.time_format_24)),
                Prefs.use24Hour
            ) { use24 ->
                Prefs.use24Hour = use24
                build()
            }
        }
        valueRow(R.string.language_title, languageLabel()) {
            // SPEC: the interface speaks the eight languages the app ships, and the list says
            // each one in its own script, never in the language of the screen it is listed on.
            choose(getString(R.string.language_title), com.gprayer.app.core.LocaleHelper.DISPLAY, Prefs.language) { lang ->
                Prefs.language = lang
                com.gprayer.app.core.TranslationRepository.followLanguage(this)
                recreate()
            }
        }

        }
        if (want(SECTION_DATA)) run {
        // ---- 5) البيانات والمساحة ----
        section(R.string.sec_data)
        actionRow(R.string.backup_export) { createBackup() }
        actionRow(R.string.backup_import) { restoreBackup() }
        // SPEC: settings → space and downloads — one screen for every downloaded pack.
        actionRow(R.string.downloads_title) { startActivity(Intent(this, DownloadsActivity::class.java)) }

        }
        if (want(SECTION_ABOUT)) run {
        // ---- 6) عن التطبيق ----
        section(R.string.sec_about)
        infoRow(getString(R.string.about_app_name) + " · " + getString(R.string.about_version, versionName()))
        infoRow(getString(R.string.about_installed_version, versionName(), versionCode().toString()))
        // SPEC: the build fingerprint, visible in the app — which commit, from which branch, when.
        infoRow(
            getString(
                R.string.about_build_fingerprint,
                com.gprayer.app.BuildConfig.GIT_COMMIT,
                versionName(),
                com.gprayer.app.BuildConfig.BUILD_TIME
            )
        )
        actionRow(R.string.update_search) { runUpdateCheck() }
        // SPEC (محمد): التقييم على صفحة تقييمات التطبيق نفسها — مفيش تقييم محلي ولا واتساب
        actionRow(R.string.rate_title) {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(com.gprayer.app.core.UpdateLinks.ratingTarget())))
        }
        // SPEC (136): مشاركة التطبيق مع الغير — نص جاهز ولينك ثابت
        actionRow(R.string.share_app_title) { shareApp() }
        actionRow(R.string.about_sources) { showLicenses() }
        valueRow(R.string.about_licenses, getString(R.string.licences_count, licenseCount())) { showLicenses() }
        infoRow(getString(R.string.about_privacy_net))
        // SPEC (محمد): سطر المصدر واضح في «عن التطبيق» — شرط استخدام صفحات المصحف.
        infoRow(getString(R.string.about_mushaf_pages))
        }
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
                        com.gprayer.app.widget.Widgets.placeChanged(this@SettingsActivity)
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
        if (minutes <= 0) getString(R.string.pre_alert_off) else getString(R.string.pre_alert_minutes, minutes)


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
            // SPEC: the switch «تحديث التطبيق متاح» now has a notice behind it - a local notice
            // that says a newer build exists and opens the release page. The app still downloads
            // and installs nothing by itself.
            if (Prefs.notifyUpdate) com.gprayer.app.notify.UpdateNotice.post(this, remote.versionName)
            startUpdate(remote)
        } else {
            Toast.makeText(this, R.string.update_current, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * SPEC: the app checks for a newer version and stops there. It never downloads or installs
     * anything itself - no REQUEST_INSTALL_PACKAGES, no installer session - it opens the release
     * page in the browser and the reader installs it.
     */
    private fun startUpdate(remote: UpdateChecker.Remote) {
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.update_available_title)
            .setMessage(getString(R.string.update_available_body, remote.versionName))
            .setNegativeButton(R.string.close, null)
            .setPositiveButton(R.string.update_open_page) { _, _ -> openUpdatePage() }
            .create()
        tintDialog(dialog)
        dialog.show()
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
        return if (minutes == 0) getString(R.string.pre_alert_off) else getString(R.string.pre_alert_minutes, minutes)
    }

    private fun preAlertOption(minutes: Int): String =
        if (minutes == 0) getString(R.string.pre_alert_off) else getString(R.string.pre_alert_minutes, minutes)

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
                view.text = if (offset == 0) getString(R.string.offset_none) else getString(R.string.offset_minutes, offset)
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
        // SPEC (2.0.0): العنوان الفرعي جوه الكارت سطر صغير بولد — مش عنوان قسم
        val caption = TextView(this).apply {
            text = getString(titleRes)
            textSize = 12.5f
            setTextColor(palette.text)
            setPadding(dp(12f), dp(12f), dp(12f), dp(4f))
            Fonts.body(this, this@SettingsActivity, isBold = true)
        }
        newTileLine()
        // الكارت بيتعمل في section() قبل أي صف، فالعنوان لازم يدخل جوه الكارت فوق صفوفه
        // (كان بيتضاف للـcontainer بعد الكارت فيطلع تحت المجموعة بدل ما يبقى عنوانها)
        (card ?: hubCard ?: container).addView(caption)
    }

    /** The card the next rows belong to: one rounded group per section, separated by space. */
    private var card: LinearLayout? = null

    /** The small mark each row of the current section carries. */
    private var sectionIcon: Int = R.drawable.ds_prayer_times
    /** كارت أقسام الضبط، بيتفتح مرة واحدة ويستقبل صفوفه */
    private var hubCard: LinearLayout? = null

    private fun section(titleRes: Int) {
        // SPEC: inside a part the screen title already says the section's name, so the heading is
        // printed once, not twice.
        // SPEC (2.0.0): عنوان القسم سطر ذهبي صغير + أيقونته على اليمين، وفوقه خط رفيع —
        // زي الموك المعتمد، وبعدهم كارت الصفوف.
        // العنوان على اليمين، والأيقونة على شماله بمسافة ٨dp، والخط الرفيع بيكمّل باقي العرض
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.setPadding(dp(10f), dp(10f), dp(10f), dp(6f))
        val label = TextView(this)
        label.text = getString(titleRes)
        label.textSize = 12.5f
        label.setTextColor(palette.gold)
        Fonts.body(label, this, isBold = true)
        head.addView(label, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val mark = android.widget.ImageView(this)
        mark.setImageResource(sectionIconFor(titleRes))
        mark.setColorFilter(palette.gold)
        head.addView(mark, LinearLayout.LayoutParams(dp(15f), dp(15f)).apply { marginStart = dp(8f) })
        val hair = View(this)
        hair.setBackgroundColor(palette.divider)
        head.addView(hair, LinearLayout.LayoutParams(0, Math.max(1, dp(0.6f)), 1f).apply {
            marginStart = dp(10f)
        })
        container.addView(head, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        // SPEC: rows are grouped in rounded cards, not separated by hairlines - the section
        // heading opens the card that holds its rows.
        val group = LinearLayout(this)
        group.orientation = LinearLayout.VERTICAL
        group.background = ContextCompat.getDrawable(this, R.drawable.card_bg)
        group.clipToOutline = true
        val cardLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        cardLp.bottomMargin = dp(12f)
        cardLp.marginStart = dp(2f)
        cardLp.marginEnd = dp(2f)
        // SPEC: rows inside one card are separated by a hairline, not by a gap.
        group.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE)
        group.dividerDrawable = ContextCompat.getDrawable(this, R.drawable.card_divider)
        group.dividerPadding = dp(14f)
        container.addView(group, cardLp)
        card = group
        sectionIcon = sectionIconFor(titleRes)
        when (titleRes) {
            // طقم الأيقونات الموحّد (٢٤dp) بدل أيقونات الشاشة القديمة
            R.string.sec_place_times -> R.drawable.ds_prayer_times
            R.string.sec_adhan -> R.drawable.ds_bell
            R.string.sec_about -> R.drawable.ic_m_info
            R.string.notif_section_title -> R.drawable.ds_bell
            R.string.sec_quran -> R.drawable.ds_quran
            R.string.sec_theme -> R.drawable.ds_moon
            R.string.sec_data -> R.drawable.ds_download
            else -> R.drawable.ds_settings
        }
    }

    /**
     * SPEC (2.0.0): كل إعداد له أيقونته المعبّرة عنه — مش أيقونة القسم لكل الصفوف.
     */
    /**
     * أيقونة كل صف من عنوانه. المطابقة على جذر الكلمة من غير «ال» التعريف، لأن العناوين
     * في التطبيق مكتوبة بالعامية وبال الفصحى مع بعض («تعديل الدقايق» · «طريقة الحساب»).
     * الترتيب مهم: الأخص قبل الأعم.
     */
    private fun rowIconFor(title: String): Int {
        val t = title.trim()
        fun has(vararg words: String) = words.any { t.contains(it) }
        return when {
            has("مدينة", "البلد") -> R.drawable.ic_onb_city
            has("الموقع", "موقع") -> R.drawable.ic_place_pin
            has("القبلة", "قبلة") -> R.drawable.ds_qibla
            has("خطوط العرض", "العرض العالية") -> R.drawable.ic_m_layers
            has("طريقة الحساب", "الحساب") -> R.drawable.ic_onb_method
            has("مذهب") -> R.drawable.ic_tool_book
            has("دقايق", "دقائق", "تعديل") -> R.drawable.ic_m_settings
            has("أذكار", "ذكر") -> R.drawable.ds_adhkar
            has("الإقامة", "إقامة") -> R.drawable.ic_tab_clock
            has("الأذان", "أذان") -> R.drawable.ds_bell
            has("إشعارات", "إشعار", "تنبيهات", "تنبيه") -> R.drawable.ds_bell
            has("ازعاج", "إزعاج") -> R.drawable.ds_moon
            has("صليت", "فريضة") -> R.drawable.ds_prayer_times
            has("البيض", "بيض") -> R.drawable.ds_calendar
            has("الختمة", "ختمة") -> R.drawable.ic_tool_khatma
            has("الورد", "ورد") -> R.drawable.ic_tool_calendar
            has("تنازلي", "الجاية") -> R.drawable.ic_tab_clock
            has("القارئ", "التلاوة", "قارئ") -> R.drawable.ic_reader_listen
            has("اللغة", "لغة") -> R.drawable.ic_m_translate
            has("المصحف", "القرآن", "حجم", "مقاس") -> R.drawable.ds_quran
            has("القراءة", "قراءة", "أكمل") -> R.drawable.ds_bookmark
            has("المظهر", "الليلي", "الثيم") -> R.drawable.ds_moon
            has("الوقت", "وقت") -> R.drawable.ic_tab_clock
            has("تصدير", "استيراد", "تنزيل") -> R.drawable.ds_download
            has("تحديث", "تحديثات") -> R.drawable.ic_m_info
            has("قيّم", "تقييم") -> R.drawable.ds_star
            has("شارك", "مشاركة") -> R.drawable.ds_share
            has("المصادر", "مصادر", "التراخيص", "تراخيص") -> R.drawable.ic_tool_book
            else -> sectionIcon
        }
    }

    /** أيقونة القسم — واحدة للعنوان ولأيقونة الصفوف */
    private fun sectionIconFor(titleRes: Int): Int = when (titleRes) {
        R.string.sec_place_times -> R.drawable.ds_prayer_times
        R.string.sec_adhan -> R.drawable.ds_bell
        R.string.sec_about -> R.drawable.ic_m_info
        R.string.notif_section_title -> R.drawable.ds_bell
        R.string.sec_quran -> R.drawable.ds_quran
        R.string.sec_theme -> R.drawable.ds_moon
        R.string.sec_data -> R.drawable.ds_download
        else -> R.drawable.ds_settings
    }

    /** آخر سطر بلاطات: البلاطات بتتراص اتنين في السطر */
    private var tileLine: LinearLayout? = null
    private var tileSpacer: View? = null
    private var tileCount = 0

    private fun baseRow(): LinearLayout {
        val parent = card ?: hubCard ?: container
        if (tileLine == null || tileCount >= 2 || tileLine?.parent !== parent) {
            val line = LinearLayout(this)
            line.orientation = LinearLayout.HORIZONTAL
            parent.addView(line, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            // فاضي في النص: البلاطة الوحيدة تاخد نص السطر مش السطر كله
            val spacer = View(this)
            line.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
            tileSpacer = spacer
            tileLine = line
            tileCount = 0
        }
        // لما تيجي البلاطة التانية نشيل الفراغ
        if (tileCount == 1) {
            tileSpacer?.let { tileLine?.removeView(it) }
            tileSpacer = null
        }
        // SPEC (2.0.0): كل إعداد بلاطة — أيقونة فوق، الاسم، والقيمة الحالية تحته
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        row.gravity = Gravity.START
        row.minimumHeight = dp(96f)
        row.setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
        row.isClickable = true
        row.background = ContextCompat.getDrawable(this, R.drawable.card_bg)
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        lp.marginStart = dp(4f)
        lp.marginEnd = dp(4f)
        lp.topMargin = dp(4f)
        lp.bottomMargin = dp(4f)
        tileLine?.addView(row, lp)
        tileCount++
        return row
    }

    /** بداية سطر بلاطات جديد (بعد كارت الصلوات أو أي عنصر مش بلاطة) */
    private fun newTileLine() {
        tileLine = null
        tileSpacer = null
        tileCount = 0
    }

    /**
     * SPEC: every row reads the same way - a small mark, a title with its description under it in
     * a smaller, quieter type, and the value, chevron or switch at the far end.
     */
    private fun rowTitle(row: LinearLayout, text: String, subtitle: String? = null, mark: Int? = null): TextView {
        // مربع أيقونة فاتح ٣٤dp بزاوية ١١، والأيقونة جواه ١٨dp ذهبية — فوق الاسم
        val iconBox = android.widget.FrameLayout(this)
        iconBox.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = dp(11f).toFloat()
            setColor((palette.gold and 0x00FFFFFF) or (0x14 shl 24))
        }
        val icon = android.widget.ImageView(this)
        icon.setImageResource(mark ?: rowIconFor(text))
        icon.setColorFilter(palette.gold)
        iconBox.addView(icon, android.widget.FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER))
        row.addView(iconBox, LinearLayout.LayoutParams(dp(34f), dp(34f)))

        val labels = LinearLayout(this)
        labels.orientation = LinearLayout.VERTICAL
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 14.5f
        tv.setTextColor(palette.text)
        Fonts.body(tv, this)
        labels.addView(tv)
        if (!subtitle.isNullOrBlank()) {
            val sub = TextView(this)
            sub.text = subtitle
            sub.textSize = 11.5f
            sub.setTextColor(palette.muted)
            sub.setPadding(0, dp(2f), 0, 0)
            Fonts.body(sub, this)
            labels.addView(sub)
        }
        row.addView(labels, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6f) })
        return tv
    }

    private fun rowValue(row: LinearLayout, text: String, ltr: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = text
        // Phone numbers and addresses must keep their own direction inside an RTL row.
        if (ltr) tv.textDirection = View.TEXT_DIRECTION_LTR
        tv.textSize = 11.5f
        tv.gravity = Gravity.START
        tv.setTextColor(palette.muted)
        Fonts.body(tv, this)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(2f)
        row.addView(tv, lp)
        return tv
    }

    /** The hour the ward reminder comes at: a plain clock. */
    private fun pickWardTime(hour: Int, minute: Int, onPicked: (Int, Int) -> Unit) {
        android.app.TimePickerDialog(this, { _, h, m -> onPicked(h, m) }, hour, minute, true).show()
    }

    private fun valueRow(titleRes: Int, valueRes: Int, onClick: () -> Unit) = valueRow(titleRes, getString(valueRes), onClick)

    private fun valueRow(titleRes: Int, value: String, onClick: () -> Unit) {
        val row = baseRow()
        // SPEC: a short value sits at the end of the row; a sentence is a description and belongs
        // under the title, in the smaller type - never crammed onto the same line.
        val long = value.length > 18
        rowTitle(row, getString(titleRes), subtitle = if (long) value else null)
        if (!long) rowValue(row, value)
        addChevron(row)
        row.setOnClickListener { onClick() }
    }

    /** The small mark that says a row opens something. */
    private fun addChevron(row: LinearLayout) {
        val chevron = android.widget.ImageView(this)
        chevron.setImageResource(R.drawable.ic_chevron_left)
        chevron.setColorFilter(palette.gold)
        val lp = LinearLayout.LayoutParams(dp(14f), dp(14f))
        lp.marginStart = dp(6f)
        // السهم على شمال القيمة في نفس السطر الأخير (مش سطر لوحده تحت)
        val last = if (row.childCount > 0) row.getChildAt(row.childCount - 1) else null
        if (last is TextView) {
            row.removeView(last)
            val line = LinearLayout(this)
            line.orientation = LinearLayout.HORIZONTAL
            line.gravity = Gravity.CENTER_VERTICAL
            line.addView(last, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            line.addView(chevron, lp)
            row.addView(line, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        } else {
            row.addView(chevron, lp)
        }
    }

    private fun actionRow(titleRes: Int, onClick: () -> Unit) {
        val row = baseRow()
        rowTitle(row, getString(titleRes))
        addChevron(row)
        row.setOnClickListener { onClick() }
    }


    private fun adhkarDelayLabel(): String = adhkarDelayLabelFor(Prefs.adhkarAfterMinutes)

    private fun adhkarDelayLabelFor(minutes: Int): String =
        getString(R.string.pre_alert_minutes, minutes)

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
        rowValue(row, email, ltr = true)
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

    private fun infoRow(text: String) {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 13f
        tv.setTextColor(palette.muted)
        tv.setLineSpacing(dp(3f).toFloat(), 1f)
        Fonts.body(tv, this)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(10f)
        lp.bottomMargin = dp(10f)
        lp.marginStart = dp(14f)
        lp.marginEnd = dp(14f)
        // SPEC: a plain line of text belongs to the card its section opened, not to the page.
        (card ?: container).addView(tv, lp)
    }

    // ------------------------------------------------------------------ dialogs

    /**
     * A chooser only as wide as its own words: four short values sit in a narrow column
     * instead of stretching a single-choice list across the whole screen.
     */
    private fun <T> chooseCompact(title: String, items: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
        }
        var dialog: AlertDialog? = null
        for ((value, label) in items) {
            val picked = value == selected
            column.addView(TextView(this).apply {
                text = label
                textSize = 15.5f
                setTextColor(if (picked) palette.gold else palette.text)
                setPadding(dp(18f), dp(13f), dp(18f), dp(13f))
                isClickable = true
                setOnClickListener {
                    onPick(value)
                    dialog?.dismiss()
                }
            })
        }
        val wrapper = android.widget.FrameLayout(this).apply {
            setPadding(dp(10f), 0, dp(10f), 0)
        }
        wrapper.addView(column, android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { gravity = android.view.Gravity.CENTER_HORIZONTAL })
        dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrapper)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.show()
    }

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

    private fun quranSizeLabel(): String =
        if (Prefs.quranLargeReading) getString(R.string.size_large)
        else if (Prefs.quranTextScale < 0.95f) getString(R.string.size_small)
        else getString(R.string.size_medium)

    private fun reciterLabel(): String =
        com.gprayer.app.core.QuranAudio.reciter(this, Prefs.quranReciter)?.arabic
            ?: com.gprayer.app.core.QuranAudio.DEFAULT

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

    private fun themeLabel(): String = when (Prefs.theme) {
        AppTheme.WHITE -> getString(R.string.theme_white)
        AppTheme.DARK -> getString(R.string.theme_dark)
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
            bg.setStroke((1 * density).toInt(), preview.stroke)
            card.background = bg
            card.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = (12 * density).toInt() }

            val name = TextView(this)
            name.text = when (theme) {
                AppTheme.WHITE -> getString(R.string.theme_white)
                AppTheme.DARK -> getString(R.string.theme_dark)
                                            } + if (theme == Prefs.theme) "  ✓" else ""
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
                dialog.dismiss()
                NotificationHelper.ensureChannels(this)
                PrayerWidgetProvider.refreshAll(this)
                startActivity(Intent(this, SettingsActivity::class.java))
                finish()
                overridePendingTransition(0, 0)
            }
            content.addView(card)
        }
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

    private fun timeFormatLabel(): String =
        if (Prefs.use24Hour) getString(R.string.time_format_24) else getString(R.string.time_format_12)

    private fun languageLabel(): String =
        com.gprayer.app.core.LocaleHelper.DISPLAY.firstOrNull { it.first == Prefs.language }?.second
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

    /** «شارك التطبيق»: نص قصير ولينك ثابت، من غير إنترنت ومن غير أي صلاحية. */
    private fun shareApp() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, getString(R.string.share_app_body))
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_app_title)))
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
            t.text = buildString {
                append(name)
                append(" — ")
                append(licence)
                if (url.isNotBlank()) {
                    append("\n")
                    append(url)
                }
            }
            t.textSize = 12.5f
            t.setTextColor(palette.text)
            t.typeface = com.gprayer.app.core.Fonts.regular(this)
            t.setPadding(0, dp(7), 0, 0)
            column.addView(t)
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
        LocationHelper.requestOnce(this) { location, state ->
            when (state) {
                LocationHelper.FixState.PERMISSION_DENIED -> {
                    LocationPrompt.denied(this)
                    return@requestOnce
                }
                LocationHelper.FixState.LOCATION_OFF -> {
                    LocationPrompt.off(this) { requestLocation() }
                    return@requestOnce
                }
                LocationHelper.FixState.TIMEOUT -> {
                    Toast.makeText(this, R.string.location_failed, Toast.LENGTH_LONG).show()
                    return@requestOnce
                }
                LocationHelper.FixState.OK -> Unit
            }
            if (location == null) {
                Toast.makeText(this, R.string.location_failed, Toast.LENGTH_LONG).show()
                return@requestOnce
            }
            Prefs.lat = location.latitude
            Prefs.lon = location.longitude
            Prefs.hasLocation = true
            com.gprayer.app.widget.Widgets.placeChanged(this)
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
