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
import com.gprayer.app.core.QuranMeta
import com.gprayer.app.core.QuranPages
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.LocationHelper
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.PrayerMode
import com.gprayer.app.core.CalcMethod
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.PrayerWidgetProvider
import java.time.Duration
import java.time.ZonedDateTime
import java.util.Locale

class MainActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.PRAYER


    companion object {
        const val REQ_LOCATION = 11
        const val REQ_NOTIFICATIONS = 12

        /** Set when another screen opens the times tab; stops the home redirect. */
        const val EXTRA_STAY = "stay_on_times"
    }

    private lateinit var palette: Palette
    /** الثيم اللي الشاشة دي اتعرضت بيه — يتغيّر بس لما المستخدم يغيّره فعلًا. */
    private var appliedTheme: com.gprayer.app.core.AppTheme? = null
    private lateinit var nextTime: TextView
    private lateinit var nextName: TextView
    private lateinit var nextCountdown: TextView
    private lateinit var periodProgress: android.widget.ProgressBar
    private var prayerTrack: com.gprayer.app.ui.views.PrayerTrackView? = null
    private lateinit var metaText: TextView
    private lateinit var prayerList: LinearLayout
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
        com.gprayer.app.core.AyahTimings.preload(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        palette = Palette.of(this)
        appliedTheme = Prefs.theme
        applyPaletteToStatusBar()
        // بند ٢٧ (مراجعة ١ يناير): purgeLegacy بتمسح ملفات قديمة من التخزين — كانت على المين
        // ثريد في onCreate. بقت في ثريد خلفي؛ مفيش واجهة بتستنى نتيجتها.
        Thread { runCatching { com.gprayer.app.core.Storage.purgeLegacy(this) } }
            .apply { name = "purge-legacy"; isDaemon = true }.start()
        // بند ٢٩ (من المراجعة): فك ملف الأذكار (‏55 كيلو xz) كان بيحصل على المين ثريد أول
        // مرة حد يفتح شاشة الأذكار. بنسخّنه في الخلفية أول ما التطبيق يفتح، فالشاشة تلاقيه جاهز.
        Thread {
            runCatching { com.gprayer.app.core.AdhkarRepository.chapters(this) }
        }.apply { isDaemon = true }.start()

        nextTime = findViewById(R.id.nextTime)
        nextName = findViewById(R.id.nextName)
        // بند ١٣ و١٤ (3.0.0): زرارين في الهيدر — الراديو والقبلة
        findViewById<android.view.View?>(R.id.headerRadio)?.setOnClickListener {
            startActivity(Intent(this, RadioActivity::class.java))
        }
        findViewById<android.view.View?>(R.id.headerQibla)?.setOnClickListener {
            startActivity(Intent(this, QiblaActivity::class.java))
        }
        nextCountdown = findViewById(R.id.nextCountdown)
        periodProgress = findViewById(R.id.periodProgress)
        metaText = findViewById(R.id.metaText)
        prayerList = findViewById(R.id.prayerList)

        styleHeader()
        buildRows()
        paintDailyCards()
        wireUpdateBar()
        wireActions()
        // SPEC: design v19 — the four-destination bar lives on this screen too.
        findViewById<com.gprayer.app.ui.views.BottomTabsView>(R.id.bottomTabs).show(BottomNav.PRAYER)

        // SPEC: the launch is instant — the country the coordinates fall in is resolved after
        // the first frame, off the main thread, and the times are repainted once it lands.
        window.decorView.post {
            // SPEC: the times screen carries the five prayers and nothing else - the notes that
            // used to appear under them (location off, high latitude) are gone from this screen.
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
    /**
     * «توقيت المدينة»: المواقيت بتتحسب بتوقيت المدينة المختارة، مش بتوقيت الجهاز. السطر ده
     * بيقول التوقيت اللي الحساب ماشي بيه، ولو تليفون المسافر على توقيت تاني بيحذّره.
     */
    private fun paintZoneLine(zone: java.time.ZoneId, now: java.time.ZonedDateTime) {
        val view = findViewById<TextView>(R.id.zoneText) ?: return
        val citySeconds = now.offset.totalSeconds
        val deviceSeconds = java.time.ZoneId.systemDefault().rules
            .getOffset(java.time.Instant.now()).totalSeconds
        val city = com.gprayer.app.core.CityLookup.displayName(this, Prefs.city)
            .ifBlank { getString(R.string.city_unknown) }
        // بند ٨ (3.0.0): السطر الحسابي «توقيت المدينة: القاهرة +2:00» كان بيقعد تحت العنوان
        // دايمًا وهو كلام للمطوّر مش للمستخدم. بقى مخفي، وبيظهر بس لما يكون فيه فرق حقيقي
        // بين توقيت المدينة وتوقيت الجهاز — ساعتها تنبيه قصير واحد.
        if (citySeconds == deviceSeconds) {
            view.visibility = View.GONE
            return
        }
        view.text = getString(R.string.home_zone_warning, city)
        view.visibility = View.VISIBLE
    }

    /**
     * قرار محمد (٣١ ديسمبر، ٤:٥٥–٤:٥٦ ص): «ص/م» كانت بنفس حجم الرقم فبقت تقيلة. الرقم بيفضل
     * بحجمه، واللاحقة بتتصغّر بنسبة، والاتنين على نفس خط الأساس فبيتقروا كوحدة واحدة.
     */
    private fun timeWithSuffix(digits: String, suffix: String, scale: Float): CharSequence {
        if (suffix.isBlank()) return digits
        val text = "$digits $suffix"
        val span = android.text.SpannableString(text)
        span.setSpan(
            android.text.style.RelativeSizeSpan(scale),
            digits.length + 1, text.length,
            android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return span
    }

    /** +2:00 / -08:00 — الساعات والدقائق، مش رقم دقائق مطبوع. */
    private fun offsetText(totalSeconds: Int): String {
        val sign = if (totalSeconds < 0) "-" else "+"
        val abs = kotlin.math.abs(totalSeconds)
        return String.format(java.util.Locale.US, "%s%d:%02d", sign, abs / 3600, (abs % 3600) / 60)
    }

    private fun cityLabel(raw: String): String {
        // الاسم المعروض بيتعرب لو الواجهة عربية — «Cairo» كانت بتطلع لاتيني في واجهة عربية
        val name = com.gprayer.app.core.CityLookup.displayName(this, raw)
        if (name.isBlank()) return getString(R.string.city_unknown)
        // SPEC: the launch is instant — the governorate was resolved once and stored beside the
        // city, so drawing this line never opens the place table.
        val gov = Prefs.storedGovernorate()
        return if (gov.isBlank() || gov == name) name else "$name · $gov"
    }

    /**
     * إشعارات أندرويد ١٣+:
     * بند ٣٢ (من المراجعة) — كان الطلب بيتكرر مع كل `onResume`، والرد على الرفض ماكانش
     * موجود خالص: لا رسالة ولا طريق لإصلاحه. دلوقتي الطلب مرة واحدة في عمر التثبيت،
     * والرفض بيطلع حوار فيه زرار بيفتح إعدادات إشعارات التطبيق.
     */
    private fun askNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        if (askedForNotifications) return
        askedForNotifications = true
        val granted = checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) return
        // مطلبناه قبل كده؟ مفيش طلب تاني — النظام نفسه مش هيعرض الحوار تاني بعد الرفض.
        if (Prefs.notifPermissionAsked) return
        Prefs.notifPermissionAsked = true
        runCatching {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIFICATIONS)
        }
    }

    private var askedForNotifications = false

    /** الرفض مالوش سكوت: رسالة واضحة وزرار واحد يفتح إعدادات إشعارات التطبيق. */
    private fun showNotificationsOffDialog() {
        runCatching {
            AlertDialog.Builder(this)
                .setTitle(R.string.notif_off_title)
                .setMessage(R.string.notif_off_body)
                .setPositiveButton(R.string.settings_system_notifications) { _, _ ->
                    runCatching {
                        startActivity(
                            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                        )
                    }
                }
                .setNegativeButton(R.string.close, null)
                .show()
        }
    }

    private fun styleHeader() {
        // SPEC: design v19 — the screen title is Amiri 400, not the interface face.
        // بند ١٠ (3.0.0): كارت الصلاة القادمة سطح هادي + حد رفيع + ظل خفيف، مش نبيتي مشبع.
        findViewById<android.view.View>(R.id.nextCard)?.let { card ->
            val palette = com.gprayer.app.core.Palette.of(this)
            card.background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = (com.gprayer.app.core.Radius.card * resources.displayMetrics.density)
                setColor(palette.surface3)
                setStroke((1f * resources.displayMetrics.density).toInt(), palette.stroke)
            }
            card.elevation = com.gprayer.app.core.Elevation.card * resources.displayMetrics.density
        }
        findViewById<TextView>(R.id.appTitle).let { it.typeface = Fonts.displayLight(this) }
        Fonts.body(metaText, this)
        Fonts.body(findViewById(R.id.nextLabel), this)
        Fonts.body(nextName, this)
        // بند ب (٣١ ديسمبر): لون النص بياخده من كارت الصلاة القادمة نفسه (onSurface)،
        // مش أبيض مثبّت. الكارت بقى سطح هادي (surface3) في الوضعين، والأبيض المثبّت
        // كان بيخلي اسم الصلاة والوقت شبه مخفيين في الوضع النهاري.
        val cardText = palette.text
        for (id in intArrayOf(R.id.nextLabel, R.id.nextName, R.id.nextTime, R.id.nextCountdown)) {
            findViewById<TextView>(id)?.setTextColor(cardText)
        }
        findViewById<TextView>(R.id.nextLabel)?.alpha = 0.85f
        Fonts.headline(nextTime, this)
        Fonts.body(nextCountdown, this, isBold = true)
        nextCountdown.setTextColor(cardText)
    }

    /**
     * SPEC: the user's request (19 Dec) - «آية اليوم» and «وردك النهاردة» sit under the times.
     * The card that opens the reader at the verse is the one that used to close the app: the
     * reader is handed a surah and an ayah and checks them itself, so a bad verse can only
     * land on the first page, never on a crash. Both cards hide themselves when empty.
     */
    /**
     * بند ٤٠ (3.0.0) + بلاغ ٣١ ديسمبر: الأذان مش بيوصل لو الإشعارات أو المنبّهات الدقيقة أو
     * استثناء البطارية مقفولين — وكانت الحالة مقفولة ومحدش شايفها. سطر واحد على الشاشة،
     * وزرار بيفتح شاشة النظام الصح للحالة الأولى اللي محتاجة تدخّل.
     */
    private fun paintReadinessBar() {
        val bar = findViewById<View?>(R.id.readinessBar) ?: return
        // توجيه محمد (١ يناير): شريط الجاهزية (البطارية/التشغيل التلقائي) مكانه الضبط بس.
        // شاشة المواقيت مابقهاش بانر — الحالة كاملة وأزرار كل إعداد في الضبط ←
        // «ليه الأذان مش رنّ؟». بنخفي الشريط ونرجع.
        // بند ١٢ (مراجعة ٢ يناير): من غير مكان، القاهرة كانت بتتعرض كأنها مكان المستخدم.
        // دلوقتي الشريط بيقول «مكان افتراضي — اختار مدينتك» ويفتح منتقي المدن، ويختفي
        // أول ما المكان يتحدد.
        if (!com.gprayer.app.core.Prefs.isPlaceConfigured()) {
            val text = findViewById<TextView?>(R.id.readinessText)
            val action = findViewById<TextView?>(R.id.readinessAction)
            if (text != null && action != null) {
                bar.visibility = View.VISIBLE
                text.text = getString(R.string.place_default_hint)
                action.text = getString(R.string.pick_city_title)
                action.setOnClickListener {
                    runCatching { startActivity(Intent(this, CityPickerActivity::class.java)) }
                }
                return
            }
        }
        bar.visibility = View.GONE
        return
        val text = findViewById<TextView?>(R.id.readinessText) ?: return
        val action = findViewById<TextView?>(R.id.readinessAction) ?: return
        val notificationsOk = com.gprayer.app.notify.NotificationHelper.canNotify(this)
        val exactOk = com.gprayer.app.core.Readiness.exactAlarmsOk(this)

        val message: String
        val open: () -> Unit
        when {
            !notificationsOk -> {
                message = getString(R.string.readiness_notifications_missing)
                open = {
                    startActivity(
                        Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                    )
                }
            }
            !exactOk -> {
                message = getString(R.string.readiness_exact_missing)
                open = {
                    runCatching {
                        startActivity(
                            Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                .setData(android.net.Uri.parse("package:$packageName"))
                        )
                    }
                }
            }
            // بلاغ محمد (٣١ ديسمبر): على شاومي استثناء البطارية ممكن يبان مقفول وهو ممنوح،
            // والمشكلة الحقيقية هي «التشغيل التلقائي». السطر بيقول ده وبيودّي على شاشته.
            com.gprayer.app.core.Readiness.batteryState(this) != com.gprayer.app.core.Readiness.BatteryState.OK -> {
                message = getString(
                    if (com.gprayer.app.core.Readiness.isAggressivePowerManager()) R.string.readiness_miui_missing
                    else R.string.readiness_battery_missing
                )
                open = {
                    startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
            else -> {
                bar.visibility = View.GONE
                return
            }
        }
        text.text = message
        bar.visibility = View.VISIBLE
        // بلاغ ٣١ ديسمبر: الشريط بيفتح شاشة «ليه الأذان مش رنّ؟» — فيها الحالة كاملة
        // وأزرار كل إعداد، بدل ما يدوّر المستخدم على الإعداد الصح لوحده.
        val diagnose = {
            startActivity(Intent(this, AdhanDiagnosticsActivity::class.java))
        }
        bar.setOnClickListener { diagnose() }
        action.setOnClickListener { diagnose() }
    }

    /**
     * فحص الصلوات الفايتة (بلاغ محمد ٣١ ديسمبر): لو صلاة عدّت النهاردة من غير ما الأذان
     * يتسجّل، بنكتبها في سجل الأذان — فتظهر في «ليه الأذان مش رنّ؟» كدليل، ومحمد يقدر
     * يبعتها مع السجل بدل ما يقول «مش بيرنّ» من غير تفاصيل.
     */
    private fun logMissedAdhans() {
        runCatching {
            val zone = Prefs.zone()
            val now = java.time.ZonedDateTime.now(zone)
            val today = TimesRepository.day(now.toLocalDate())
            val fired = com.gprayer.app.core.RecentLog.all(this)
                .filter { it.kind == com.gprayer.app.core.RecentLog.KIND_ALARM }
            for (prayer in com.gprayer.app.core.Prayer.five) {
                val at = today.atOrNull(prayer) ?: continue
                // بند ١٣ (مراجعة ٣١ ديسمبر): الصلاة الصامتة أو المقفولة مش «فايتة» —
                // مفيش أذان متوقع فيها أصلاً، وتسجيلها missed بيدّي إنذار كدّاب.
                if (!com.gprayer.app.core.Prefs.notificationsEnabled) continue
                if (!com.gprayer.app.core.Prefs.notifyFor(prayer)) continue
                if (com.gprayer.app.core.Prefs.prayerMode(prayer) !=
                    com.gprayer.app.core.PrayerMode.ADHAN
                ) continue
                // بنعدّها فايتة بعد ٥ دقايق من وقتها، عشان الأذان اللي لسه بيتشغّل ميتحسبش فايت.
                if (now.isBefore(at.plusMinutes(5))) continue
                val millis = at.toInstant().toEpochMilli()
                // بلاغ ٣١ ديسمبر: أول تشغيل كان بيسجّل كل صلوات النهاردة «missed» وهي أصلاً
                // عدّت قبل ما التطبيق يتسطّب — ده كان بيوهم إن الأذان فشل وهو ملوش علاقة.
                // بنعدّ الصلاة فايتة بس لو كانت بعد آخر مرة المنبهات اتسلّحت.
                val armedAt = Prefs.alarmsArmedAt
                if (armedAt <= 0L || millis < armedAt) continue
                val logged = com.gprayer.app.core.RecentLog.playedAdhan(this, prayer.key, millis)
                if (!logged) {
                    com.gprayer.app.core.RecentLog.push(
                        this,
                        com.gprayer.app.core.RecentLog.Entry(
                            com.gprayer.app.core.RecentLog.KIND_ALARM,
                            prayer.key,
                            millis.toInt(),
                            prayer.key,
                            "missed"
                        )
                    )
                }
            }
        }
    }

    private fun paintDailyCards() {
        val ayahCard = findViewById<View?>(R.id.ayahCard) ?: return
        val body = findViewById<TextView>(R.id.ayahCardText)
        val ref = findViewById<TextView>(R.id.ayahCardRef)
        findViewById<TextView?>(R.id.ayahCardTitle)?.let { Fonts.body(it, this, isBold = true) }
        findViewById<TextView?>(R.id.wirdCardTitle)?.let { Fonts.body(it, this, isBold = true) }
        Fonts.headline(findViewById(R.id.wirdCardPage), this)
        Fonts.body(ref, this)
        body.typeface = Fonts.script(this)

        // الكارت بقى فيه سطرين: الآية، وتحته «خطة الختمة». الآية لو مالهاش نص بيتشال
        // سطرها بس، والكارت يفضل ظاهر عشان سطر الختمة مايختفيش معاه.
        val verse = com.gprayer.app.core.DailyContent.ayahOfDay(this)
        val titleRow = findViewById<TextView?>(R.id.ayahCardTitle)?.parent as? View
        if (verse == null || verse.text.isBlank()) {
            titleRow?.visibility = View.GONE
            body.visibility = View.GONE
            ref.visibility = View.GONE
            findViewById<View?>(R.id.wirdDivider)?.visibility = View.GONE
        } else {
            titleRow?.visibility = View.VISIBLE
            body.visibility = View.VISIBLE
            ref.visibility = View.VISIBLE
            body.text = verse.text
            ref.text = QuranMeta.name(verse.surah) + " · " + Digits.of(verse.number)
            body.setOnClickListener {
                val intent = Intent(this, MushafReaderActivity::class.java)
                intent.putExtra(MushafReaderActivity.EXTRA_SURAH, verse.surah)
                intent.putExtra(MushafReaderActivity.EXTRA_AYAH, verse.number)
                startActivity(intent)
            }
        }
        ayahCard.visibility = View.VISIBLE


        // «وردك النهاردة»: where the reader stopped, and the way back there.
        val wirdCard = findViewById<View?>(R.id.wirdCard) ?: return
        val wirdTitle = findViewById<TextView>(R.id.wirdCardTitle)
        val wirdDetail = findViewById<TextView>(R.id.wirdCardPage)
        wirdCard.visibility = View.VISIBLE
        // قرار محمد (٢٩ ديسمبر): الكارت بقى مربوط بخطة الختمة، مش بآخر صفحة محفوظة.
        if (!com.gprayer.app.core.KhatmaScheduler.hasPlan(this)) {
            wirdTitle.text = getString(R.string.khatma_title)
            wirdDetail.text = getString(R.string.log_khatma_row)
            wirdCard.setOnClickListener {
                startActivity(Intent(this, KhatmaActivity::class.java))
            }
        } else {
            val today = java.time.LocalDate.now().toEpochDay()
            val plan = com.gprayer.app.core.KhatmaScheduler.plan(this, today)
            val daily = com.gprayer.app.core.KhatmaScheduler.dailyAyahs(this, today)
            val done = if (plan.todayDay == today) plan.doneToday else 0
            wirdTitle.text = getString(R.string.khatma_daily, daily)
            val (status, amount) = com.gprayer.app.core.KhatmaScheduler.status(this, today)
            wirdDetail.text = when {
                daily > 0 && done >= daily -> getString(R.string.khatma_today_done)
                status == com.gprayer.app.core.KhatmaScheduler.Status.BEHIND ->
                    getString(R.string.khatma_behind, amount)
                else -> getString(R.string.khatma_done_today, done)
            }
            // الضغط بيفتح بداية ورد اليوم اللي لسه ما اتقراش — مش آخر صفحة عشوائية.
            val spot = com.gprayer.app.core.KhatmaScheduler.portionStart(this, today)
            wirdCard.setOnClickListener {
                val intent = Intent(this, MushafReaderActivity::class.java)
                intent.putExtra(MushafReaderActivity.EXTRA_SURAH, spot.first)
                intent.putExtra(MushafReaderActivity.EXTRA_AYAH, spot.second)
                startActivity(intent)
            }
        }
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
        // SPEC: design v19 — the header carries no buttons; every destination is on the
        // bottom bar, and the city is changed from the picker in Settings.
        metaText.setOnClickListener {
            PlaceDialogs.show(this, palette) {
                TimesRepository.resetCache()
                refresh()
            }
        }
    }

    /**
     * طلب واحد واضح لصلاحية تجاوز عدم الإزعاج. من غيرها الأذان بيتكتم في وضع عدم الإزعاج
     * حتى لو الصوت على مسار المنبّه. بتتسأل مرة واحدة، والسبب دايمًا ظاهر في شاشة
     * «ليه الأذان مش رنّ» مع زرار يفتح الإعداد.
     */
    private fun askDndAccessOnce() {
        if (!com.gprayer.app.core.Prefs.notificationsEnabled) return
        if (com.gprayer.app.notify.NotificationHelper.canBypassDnd(this)) return
        if (com.gprayer.app.core.Prefs.dndAsked) return
        com.gprayer.app.core.Prefs.dndAsked = true
        runCatching {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.readiness_dnd)
                .setMessage(R.string.adhan_why_dnd_hint)
                .setPositiveButton(R.string.readiness_open_settings) { _, _ ->
                    runCatching {
                        startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                    }
                }
                .setNegativeButton(R.string.close, null)
                .show()
        }
    }

    override fun onResume() {
        super.onResume()
        // فتح التطبيق = تصحيح فوري للإشعار الدائم لو كان واقف على صلاة عدّت
        runCatching { com.gprayer.app.core.CountdownNotification.refresh(this) }
        runCatching { paintReadinessBar() }
        runCatching { logMissedAdhans() }
        askNotificationPermissionOnce()
        // قاعدة محمد (٢ يناير): التلات تنبيهات لازم يرنّوا حتى في الوضع الصامت وعدم الإزعاج.
        // الصوت على STREAM_ALARM أصلاً، والناقص هو السماح بتجاوز DND على القنوات.
        askDndAccessOnce()
        // لو المستخدم رجع بعد ما سمح، القنوات بتتحدّث فورًا بتجاوز عدم الإزعاج.
        if (com.gprayer.app.notify.NotificationHelper.canBypassDnd(this)) {
            runCatching { com.gprayer.app.notify.NotificationHelper.ensureChannels(this) }
        }
        // الثيم اتغيّر من الإعدادات والشاشة دي كانت مفتوحة؟ نعيد بناءها مرة واحدة بالثيم الجديد.
        // المقارنة بالقيمة المخزّنة، مش بكائن جديد: Palette.of() بترجّع كائن جديد كل مرة،
        // والمقارنة بالهوية كانت بتعمل recreate في كل onResume = شاشة سودا.
        if (appliedTheme != null && appliedTheme != Prefs.theme) {
            appliedTheme = Prefs.theme
            recreate()
            return
        }
        appliedTheme = Prefs.theme
        maybeAutoCity()
        refreshCountryInBackground()
        refresh()
        // قرار محمد (٢٩ ديسمبر): كارت «وردك النهاردة» بيتزامن مع أي تغيير في خطة الختمة —
        // المدة/تاريخ النهاية، إعادة التوزيع، تسجيل قراءة، أو الرجوع من شاشة الختمة/القارئ.
        // الرسم بيقرا الخطة من جديد كل مرة، ومش متخزّن من onCreate.
        runCatching { paintDailyCards() }
        // الودجت بيتعاد رسمه مع كل فتح للتطبيق: صورة قديمة محفوظة في المشغّل كانت بتفضل
        // تعرض أرقام قبل آخر تغيير في الطريقة أو التوقيت، فتختلف دقيقة عن الشاشة.
        // وقبل الرسم: لو المكان متحدد (يدوي أو GPS) والمنطقة لسه مش مختومة، بنختمها هنا.
        // من غير السطرين دول كان `placeChosen` بيفضل false على أي تثبيت جديد، فالودجت
        // يفضل على «افتح التطبيق مرة واحدة» للأبد حتى بعد ما التطبيق يفتح.
        runCatching {
            if (Prefs.isPlaceConfigured() && Prefs.placeZone.isEmpty()) Prefs.rememberPlaceZone()
        }
        runCatching { com.gprayer.app.widget.PrayerWidgetProvider.refreshAll(this) }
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
        paintZoneLine(zone, now)
        val nextAt = today.atOrNull(next.prayer)
        // SPEC: design v19 prints the clock time alone — no ص/م suffix on this screen.
        // SPEC: the clock carries its own ص/م beside it, so 5:13 is never read as a 24-hour time.
        nextTime.text = nextAt?.let {
            val (digits, suffix) = Formats.timeParts(this, it)
            timeWithSuffix(digits, suffix, 0.55f)
        } ?: getString(R.string.time_unavailable)
        nextName.text = getString(next.prayer.labelRes)
        val remaining = next.remainingAt(now)
        nextCountdown.text = getString(R.string.next_countdown, shortCountdown(remaining))
        // بند ب: العدّاد بياخد لون الكارت (onSurface) زي باقي نصوصه، مش أبيض مثبّت.
        nextCountdown.setTextColor(com.gprayer.app.core.Palette.of(this).text)
        // v20: the period bar shows how much of the wait between the two prayers has passed.
        val total = Duration.between(next.previousAt, next.at).seconds.coerceAtLeast(1)
        val done = total - remaining.seconds
        periodProgress.progress = ((done * 1000) / total).coerceIn(0, 1000).toInt()
        prayerTrack?.set(current, next.prayer, done.toFloat() / total.toFloat())
        updateRows(today, current, next.prayer)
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
                Formats.timeParts(this, at).let { (digits, suffix) ->
                    timeWithSuffix(digits, suffix, 0.7f)
                }
            } else {
                getString(R.string.time_unavailable)
            }
            // SPEC: design v19 — the middle column says what this prayer will actually do.
            // Sunrise has no adhan, and a prayer the user switched off (or every prayer while
            // notifications are off) says so instead of claiming an adhan it will not give.
            // بند ١١ (3.0.0) + قرار محمد (٣١ ديسمبر، ١:٠٥ ص): «مواقيت الإقامة مش لازم تظهر
            // في الشاشة الرئيسية». العمود بيفضل فاضي للصلوات العادية (كان مكتوب فيه «أذان»
            // ست مرات)، وبيظهر بس لما يكون فيه حاجة حقيقية تتقال: الشروق (مفيش أذان)، أو
            // صلاة مقفولة/اهتزاز/صامت. الإقامة نفسها في الضبط والتنبيه بس.
            val statusText = when {
                // قرار محمد (٣١ ديسمبر، ٤:٥٧ ص): الشروق من غير شرطة — خانة فاضية
                prayer == Prayer.SUNRISE -> ""
                !Prefs.notificationsEnabled || !Prefs.notifyFor(prayer) -> getString(R.string.prayer_status_none)
                Prefs.prayerMode(prayer) == PrayerMode.VIBRATE -> getString(R.string.prayer_status_vibrate)
                Prefs.prayerMode(prayer) == PrayerMode.SILENT -> getString(R.string.prayer_status_silent)
                else -> ""
            }
            status.text = statusText
            status.visibility = if (statusText.isBlank()) View.GONE else View.VISIBLE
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
        // SPEC: the release page in the browser - the app never downloads or installs an APK
        val url = com.gprayer.app.core.UpdateLinks.target()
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
        // SPEC: مكان تلقائي بس لما المستخدم يشغّل وضع «تلقائي (GPS)» بنفسه. قبل كده التطبيق
        // كان بياخد أقرب مدينة من آخر إشارة GPS (مكان مشغّل المحاكي مثلًا) ويكتبها باسم
        // المستخدم، والودجت يعرضها قبل ما حد يختار حاجة.
        if (!Prefs.hasLocation) return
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
        LocationHelper.requestOnce(this, 12000) { location, _ ->
            if (location != null) applyAutoCityInBackground(location.latitude, location.longitude)
        }
    }

    /**
     * SPEC: the launch is instant — the place table and the alarm bookkeeping are the slow part
     * of finding the city, so they run off the main thread. The screen has already drawn with
     * the saved city by then; it is repainted only if the fix actually moved the place.
     */
    /** بلد الإحداثيات الحالية بيتظبط لو مش مطابق، فالطريقة الافتراضية تتبع المدينة. */
    private fun refreshCountryInBackground() {
        if (Prefs.methodPickedByHand) return
        val lat = Prefs.lat
        val lon = Prefs.lon
        Thread {
            val code = com.gprayer.app.core.CityLookup.countryAt(this, lat, lon) ?: return@Thread
            if (code == Prefs.storedCountry()) return@Thread
            Prefs.country = code
            Prefs.storeCountry(code)
            com.gprayer.app.core.TimesRepository.resetCache()
            runOnUiThread { if (!isFinishing) refresh() }
        }.apply { isDaemon = true }.start()
    }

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
                        // «بتوقيت المدينة مش توقيت الجهاز»: المنطقة بتتحسب من البلد + خط الطول
                        // وقت القراءة، فلا يوجد قيمة مخزّنة تقدر تقدم بعد تغيير المدينة
                    }
                    Prefs.lat = lat
                    Prefs.lon = lon
                    Prefs.hasLocation = true
                    com.gprayer.app.widget.Widgets.placeChanged(this)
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

    /**
     * SPEC: a phone whose location is off, or whose permission was refused, is told plainly and
     * given the one button that fixes it. The saved city keeps the times right meanwhile, and
     * the fix is asked for once per launch, never in a loop.
     */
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
        LocationHelper.requestOnce(this) { location, state ->
            when (state) {
                LocationHelper.FixState.PERMISSION_DENIED -> {
                    LocationPrompt.denied(this)
                    return@requestOnce
                }
                LocationHelper.FixState.LOCATION_OFF -> {
                    LocationPrompt.off(this) { resolveLocation() }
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
            // نفس قاعدة القبلة: الوضع التلقائي يتبنّى أي قراءة دقيقة، واليدوي مايتلمسش.
            if (!com.gprayer.app.core.PlaceUpdate.shouldAdopt(location.accuracy, Prefs.placeAccuracy)) {
                return@requestOnce
            }
            Prefs.placeAccuracy = location.accuracy
            Prefs.lat = location.latitude
            Prefs.lon = location.longitude
            Prefs.hasLocation = true
            com.gprayer.app.widget.Widgets.placeChanged(this)
            CalcMethod.applyForPlace(this, location.latitude, location.longitude)
            // SPEC: the display name and the country come from the bundled place table — the
            // calculation itself already uses the fix's own coordinates.
            CityLookup.nearestHit(this, location.latitude, location.longitude)?.let {
                Prefs.city = it.name
                Prefs.country = it.country
                Prefs.storeCountry(it.country)
            }
            TimesRepository.resetCache()
            PrayerAlarmScheduler.reschedule(this)
            PrayerWidgetProvider.refreshAll(this)
            Toast.makeText(this, R.string.location_saved, Toast.LENGTH_SHORT).show()
            refresh()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // بند ٣٢: كود واحد للطلبين، ورد فعل على الرفض في الحالتين.
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQ_LOCATION -> {
                if (granted) {
                    resolveLocation()
                } else {
                    Toast.makeText(this, R.string.location_permission_denied, Toast.LENGTH_LONG).show()
                }
            }
            REQ_NOTIFICATIONS -> {
                if (!granted) showNotificationsOffDialog()
            }
        }
    }

    /** Straight into the reader at the saved page: one bookmark, no list. */
}
