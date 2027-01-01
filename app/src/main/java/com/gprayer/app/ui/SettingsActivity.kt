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
        const val SECTION_ADHAN = 2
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
    private var adhanSample: android.media.MediaPlayer? = null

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
        // السبب اللي كان بيخلي تبويب «الإعدادات» يفتح الصفحة الطويلة: buildHub() كان مكتوب
        // ومش بيتنادى من أي مكان. دلوقتي: من غير قسم محدد = شبكة الست كروت، وبقسم = شاشته.
        // قرار محمد (٣٠ ديسمبر): شاشة تنبيهات واحدة. SECTION_REMINDERS / SECTION_IQAMA /
        // SECTION_OCCASIONS بقوا أقسام جواها، فمفيش شاشة تانية بتتبني منهم.
        if (section == 0) buildHub() else build()
    }

    /** كارت بالإسلوب المعتمد: زوايا ٢٤، حد رفيع، ظل ناعم. */
    private fun settingsCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(24f).toFloat()
            setColor(palette.card)
            setStroke(Math.max(1, dp(1f)), palette.stroke)
        }
        clipToOutline = true
        elevation = dp(3f).toFloat()
    }

    private fun cardParams(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply {
        marginStart = dp(12f)
        marginEnd = dp(12f)
        bottomMargin = dp(8f)
    }

    /**
     * صف بالإسلوب المعتمد: أيقونة دائرية ذهبية باهتة على اليمين، الاسم، القيمة على الشمال،
     * ومفتاح لو الصف مفتاح. الفاصل رفيع ومزاح من ناحية الأيقونة.
     */
    private fun settingsRow(
        iconRes: Int,
        label: String,
        value: String,
        divider: Boolean = true,
        valueIsSwitch: Boolean = false,
        switchOn: Boolean = false,
        onSwitch: ((Boolean) -> Unit)? = null,
        onTap: (() -> Unit)? = null
    ): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(13f), dp(14f), dp(13f))
            isClickable = true
            isFocusable = true
            setOnClickListener { onTap?.invoke() }
        }
        val badge = android.widget.FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor((0x1FFFFFFF and palette.gold) or 0x14000000)
            }
        }
        badge.addView(android.widget.ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(palette.gold)
            contentDescription = label
        }, android.widget.FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER))
        row.addView(badge, LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginStart = dp(4f) })
        row.addView(TextView(this).apply {
            text = label
            textSize = 14.5f
            setTextColor(palette.text)
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dp(10f), 0, dp(8f), 0)
            Fonts.body(this, this@SettingsActivity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (value.isNotEmpty()) row.addView(TextView(this).apply {
            text = value
            textSize = 13f
            setTextColor(palette.muted)
            gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL
            Fonts.body(this, this@SettingsActivity)
        })
        if (valueIsSwitch && onSwitch != null) {
            // سويتش واحد في التطبيق: نفس اللمبة المستخدمة في كل صفوف الضبط
            val toggle = com.gprayer.app.ui.views.LampSwitchView(this).apply {
                isChecked = switchOn
                onToggle = { checked -> onSwitch(checked) }
            }
            row.addView(toggle)
        }
        wrap.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        if (divider) wrap.addView(View(this).apply { setBackgroundColor(palette.divider) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))).apply {
                marginStart = dp(60f)
            })
        return wrap
    }

    /** «جرجا · سوهاج» — المدينة والمحافظة من المحفوظ. */
    private fun iqamaSoundLabel(): String = when (Prefs.iqamaTone) {
        "none" -> getString(R.string.settings_silent)
        com.gprayer.app.notify.NotificationHelper.IQAMA_CALL -> getString(R.string.settings_iqama_call)
        else -> getString(R.string.settings_iqama_call)
    }

    private fun cityLabel(): String {
        val city = Prefs.city.ifBlank { return getString(R.string.city_unknown) }
        val key = Prefs.lat.toString() + "," + Prefs.lon.toString()
        val cached = Prefs.regionCache
        val region = if (cached.startsWith(key + "|")) cached.removePrefix(key + "|") else null
        if (region == null && !regionLoading) {
            // مفيش نتيجة محفوظة للمكان الحالي: نجيبها مرة واحدة في الخلفية ونعيد الرسم.
            regionLoading = true
            val lat = Prefs.lat
            val lon = Prefs.lon
            Thread {
                val found = runCatching {
                    android.location.Geocoder(this, java.util.Locale("ar"))
                        .getFromLocation(lat, lon, 1)?.firstOrNull()?.adminArea
                }.getOrNull().orEmpty()
                runOnUiThread {
                    regionLoading = false
                    if (found.isNotBlank()) {
                        Prefs.regionCache = lat.toString() + "," + lon.toString() + "|" + found
                        build()
                    }
                }
            }.apply { isDaemon = true }.start()
        }
        return if (region.isNullOrBlank() || region == city) city else city + " · " + region
    }

    private var regionLoading = false

    private fun iqamaSummary(): String =
        (0..4).joinToString(" · ") { com.gprayer.app.core.Digits.of(Prefs.iqamaFor(it).toString()) }

    /**
     * لوحة الإقامة: المدد الخمس قابلة للتعديل (بند ٢٣ من المراجعة) — كانت للقراءة فقط،
     * والمستخدم كان لازم يدور على مكان تاني يعدّل منه مدد الإقامة. دوسة على الصلاة تفتح
     * المدد، والاختيار بيتحفظ وبيتعاد جدولة الأذان على طول.
     */
    private fun showIqamaPanel() {
        val names = listOf(
            getString(R.string.prayer_fajr), getString(R.string.prayer_dhuhr), getString(R.string.prayer_asr),
            getString(R.string.prayer_maghrib), getString(R.string.prayer_isha)
        )
        val minutes = { value: Int ->
            com.gprayer.app.core.Digits.of(value.toString()) + " " +
                getString(R.string.unit_minute_short)
        }
        val rows = names.mapIndexed { i, name -> i to (name + " — " + minutes(Prefs.iqamaFor(i))) }
        chooseCompact(getString(R.string.iqama_title), rows, -1) { index ->
            val options = listOf(5, 10, 15, 20, 25, 30).map { it to minutes(it) }
            chooseCompact(names[index], options, Prefs.iqamaFor(index)) { picked ->
                Prefs.setIqamaFor(index, picked)
                com.gprayer.app.notify.PrayerAlarmScheduler.reschedule(this)
                build()
                showIqamaPanel()
            }
        }
    }

    /** مشاركة سجل أخطاء الأذان — الوظيفة اللي كانت في AlarmsActivity. */
    private fun shareReadinessLog() {
        try {
            val file = com.gprayer.app.core.Readiness.exportLog(this)
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this, "$packageName.files", file
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.readiness_export_subject))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, getString(R.string.readiness_export)))
        } catch (e: Exception) {
            // مفيش ملف ولا تطبيق يشارك: مفيش حاجة تانية ممكن نعملها هنا.
        }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ UI kit

    private var advancedOpen = false
    private var checkingUpdate = false

    // SPEC (2.0.0): الضبط صفحة واحدة بالسكرول — كل الأقسام ظاهرة، لا يوجد شاشة لكل قسم.
    // كانت `true` دايمًا، فكل قسم كان بيترسم مع بعضه: كارت «البيانات والمساحة» كان بيفتح
    // صفحة الموقع والمواقيت فوق بياناته. دلوقتي بيعرض القسم المطلوب بس.
    private fun want(part: Int): Boolean = section == part

    private fun partTitle(part: Int): String = when (part) {
        SECTION_PRAYER -> getString(R.string.sec_place_times)
        SECTION_ADHAN -> getString(R.string.settings_sec_notifications)
        SECTION_LOOK -> getString(R.string.sec_theme)
        SECTION_MUSHAF -> getString(R.string.sec_quran)
        SECTION_DATA -> getString(R.string.sec_data)
        else -> getString(R.string.sec_about)
    }

    /** The six doors, each one a short name and a line saying what is behind it. */
    private class Hub(val name: String, val sub: String, val part: Int, val icon: Int, val accent: Int)

    /** الضبط بقى شبكة ٦ كروت، ٣ في الصف، من غير تمرير — زي المعتمد. */

    /** شاشة المناسبات: ثمانية صفوف بتاريخ هجري ووقت ٨:٠٠ م ومفتاح لكل واحد. */
    /** شاشة الإقامة: خمسة صفوف ثابتة + سطر رمضان، للقراءة بس. */
    /** صف بسيط مستقل عن `card`: عنوان + قيمة، والدوس بينفّذ. */
    private fun plainRow(title: String, value: String, onTap: (() -> Unit)? = null): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            // الصف اللي بيعرض قيمة بس (زي «المساحة المستخدمة») مابيبقاش زرار: مفيش ضغط
            // ولا إحساس كدب إن فيه حاجة هتحصل.
            isClickable = onTap != null
            isFocusable = onTap != null
            onTap?.let { action -> setOnClickListener { action() } }
        }
        row.addView(TextView(this).apply {
            text = title
            textSize = 13.5f
            setTextColor(palette.text)
            Fonts.body(this, this@SettingsActivity, true)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = value
            textSize = 12.5f
            setTextColor(palette.gold)
            Fonts.body(this, this@SettingsActivity)
        })
        row.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_left)
            setColorFilter(palette.muted)
        }, LinearLayout.LayoutParams(dp(12f), dp(12f)).apply { marginStart = dp(6f) })
        return row
    }

    /**
     * قرار محمد (٢٨ ديسمبر): صفوف الإقامة الخمسة **نص عادي للقراءة** — من غير سهم ومن غير
     * شكل زرار، لأن الدقايق ثابتة ومش قابلة للتعديل. الشكل نفسه شكل plainRow بدون السهم.
     */

    private fun plainRowRed(title: String, value: String, onTap: () -> Unit): LinearLayout {
        val row = plainRow(title, value, onTap)
        // بند ٤ (3.0.0): اللون من معجم المعنى الواحد، مش أحمر مكتوب في مكانه
        (row.getChildAt(0) as? TextView)?.setTextColor(palette.meaningBad)
        return row
    }

    private fun onOff(on: Boolean): String = if (on) getString(R.string.on) else getString(R.string.off)

    private fun clock(hour: Int, minute: Int): String = clockLabel(hour, minute)

    /**
     * (قرار محمد ٣٠ ديسمبر) حوار «المناسبات» اتشال مع الصف اللي كان بيفتحه: مفاتيح المناسبات
     * الثمانية ليها صفوفها في الكارت، والحوار كان بيرمي ClassCastException أصلًا
     * (`occasionLabel` بيرجّع Int وبيتحوّل لـCharSequence) فماكانش بيفتح.
     */
    private fun buildHub() {
        // قرار محمد (١١:٢٠): الضبط أربع مجموعات بعناوين صغيرة، وكل صف: أيقونة دائرية ذهبية
        // باهتة + الاسم + سطر فرعي **بالقيمة الحالية** + سهم ‹، فواصل رفيعة، كروت زوايا ٢٤.
        fun open(part: Int) {
            startActivity(
                Intent(this@SettingsActivity, SettingsActivity::class.java).putExtra(EXTRA_SECTION, part)
            )
        }
        fun row(icon: Int, name: String, value: String, onTap: () -> Unit): View =
            hubRow(icon, name, value, onTap)

        // بند هـ (٣١ ديسمبر): ٨٨dp مساحة سفلية، فآخر كارت في الشاشة الرئيسية للضبط
        // مبيتقطعش تحت شريط التنقل. باقي أقسام الضبط على نفس المقاس.
        container.setPadding(container.paddingLeft, 0, container.paddingRight, dp(88f))
        container.addView(hubGroupTitle(R.string.settings_list_worship))
        container.addView(hubCard(listOf(
            row(R.drawable.ds_prayer_times, getString(R.string.settings_hub_place), cityLabel()) { open(SECTION_PRAYER) },
            row(R.drawable.ds_bell, getString(R.string.settings_hub_notif),
                if (Prefs.notifMaster) getString(R.string.on) else getString(R.string.off)) { open(SECTION_ADHAN) },
            row(R.drawable.ds_quran, getString(R.string.sec_quran),
                if (Prefs.mushafTextMode) getString(R.string.mushaf_mode_text) else getString(R.string.mushaf_mode_image)) { open(SECTION_MUSHAF) }
        )))

        container.addView(hubGroupTitle(R.string.settings_list_appearance))
        container.addView(hubCard(listOf(
            // توجيه محمد (٣١ ديسمبر): كل وظيفة ليها مدخل واحد. المظهر واللغة شاشة واحدة،
            // فبقى صف واحد يعرض الاتنين بدل صفين بيفتحوا نفس المكان.
            row(R.drawable.ds_moon, getString(R.string.sec_theme), themeLabel() + " · " + languageLabel()) {
                open(SECTION_LOOK)
            }
        )))

        container.addView(hubGroupTitle(R.string.settings_list_data))
        container.addView(hubCard(listOf(
            // توجيه محمد (١ يناير): التنزيلات مدخل واحد بس، جوه «البيانات والمساحة».
            // الصف اللي كان هنا بيفتح نفس الشاشة من الرئيسية كمان، فاتشال.
            row(R.drawable.ds_storage, getString(R.string.settings_hub_data), usedSpaceLabel()) { open(SECTION_DATA) }
        )))

        container.addView(hubGroupTitle(R.string.settings_list_about))
        container.addView(hubCard(listOf(
            // «المصادر والتراخيص» موجودة جوه «عن التطبيق» — مدخل واحد بس (توجيه ٣١ ديسمبر).
            row(R.drawable.ic_m_info, getString(R.string.settings_hub_about), versionName()) { open(SECTION_ABOUT) }
        )))
    }

    /** عنوان مجموعة صغير رمادي فوق الكارت. */
    private fun hubGroupTitle(titleRes: Int): TextView = TextView(this).apply {
        text = getString(titleRes)
        textSize = 11.5f
        setTextColor(palette.muted)
        gravity = Gravity.START
        setPadding(dp(18f), dp(12f), dp(18f), dp(6f))
        Fonts.body(this, this@SettingsActivity, isBold = true)
    }

    /** كارت المجموعة: زوايا ٢٤، حد رفيع، ظل ناعم. */
    private fun hubCard(rows: List<View>): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(24f).toFloat()
                setColor(palette.card)
                setStroke(Math.max(1, dp(1f)), palette.stroke)
            }
            clipToOutline = true
            elevation = dp(3f).toFloat()
        }
        rows.forEachIndexed { index, view ->
            card.addView(view, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
            if (index < rows.size - 1) {
                card.addView(View(this).apply { setBackgroundColor(palette.divider) },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))).apply {
                        marginStart = dp(60f)
                    })
            }
        }
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(card, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            marginStart = dp(12f)
            marginEnd = dp(12f)
        })
        return wrap
    }

    /** صف بالإسلوب المعتمد: أيقونة دائرية ذهبية باهتة، الاسم، القيمة على الشمال، وسهم ‹. */
    private fun hubRow(iconRes: Int, name: String, value: String, onTap: () -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(13f), dp(14f), dp(13f))
            isClickable = true
            isFocusable = true
            setOnClickListener { onTap() }
        }
        val badge = android.widget.FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor((0x1FFFFFFF and palette.gold) or 0x14000000)
            }
        }
        badge.addView(android.widget.ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(palette.gold)
            contentDescription = name
        }, android.widget.FrameLayout.LayoutParams(dp(18f), dp(18f), Gravity.CENTER))
        row.addView(badge, LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginStart = dp(4f) })
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10f), 0, dp(8f), 0)
        }
        column.addView(TextView(this).apply {
            text = name
            textSize = 14.5f
            setTextColor(palette.text)
            gravity = Gravity.START
            Fonts.body(this, this@SettingsActivity, isBold = true)
        })
        if (value.isNotBlank()) column.addView(TextView(this).apply {
            text = value
            textSize = 11.5f
            setTextColor(palette.muted)
            gravity = Gravity.START
            setPadding(0, dp(2f), 0, 0)
            Fonts.body(this, this@SettingsActivity)
        })
        row.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "\u2039"
            textSize = 16f
            setTextColor(palette.muted)
        })
        return row
    }

    /** أقسام الضبط في كارت واحد مجمّع: عنوان + وصف صغير + أيقونة + سهم */

    /** مجموع حجم كل الحزم المنزّلة على الجهاز، مقروء بالميجا. */
    /** نسبة المساحة المستخدمة من مساحة التطبيق، ٠–١٠٠ للشريط. */
    private fun nightModeLabel(): String = when (Prefs.themeMode) {
        "night" -> getString(R.string.on)
        "day" -> getString(R.string.off)
        else -> getString(R.string.settings_auto)
    }

    /**
     * المساحة المستخدمة = اللي المستخدم نزّله + المحتوى المدمج في التطبيق (٢٣٫٧٧ ميجا).
     * قبل كده كان بيعدّ التنزيلات بس، فالشاشة كانت بتقول ١٫٠٩ ميجا والتطبيق شايل ٢٤ (بند ١٠٠).
     */
    private fun usedSpaceBytes(): Long = runCatching {
        val bundled = com.gprayer.app.core.Storage.bundled(this).sumOf { it.bytes }
        bundled + com.gprayer.app.core.Storage.packsBytes(this)
    }.getOrDefault(0L)

    /**
     * بلاغ محمد (٣١ ديسمبر): «الضبط بتفتح متأخر». السبب: حساب المساحة بيعدّي على مجلدات
     * التنزيلات ويجمع أحجامها **على الـmain thread** وقت بناء الشاشة — وبيتنادى أكتر من
     * مرة. دلوقتي الشاشة بتعرض آخر قيمة محفوظة فورًا، والحساب بيمشي في الخلفية وبيحدّث
     * الرقم لما يخلص (مرة واحدة بس في المرة).
     */
    private fun usedSpaceLabel(): String {
        val cached = Prefs.usedSpaceBytes
        refreshUsedSpaceAsync()
        return if (cached > 0) formatBytes(cached) else getString(R.string.settings_calculating)
    }

    private var spaceJob: Thread? = null

    private fun refreshUsedSpaceAsync() {
        if (spaceJob != null) return
        spaceJob = Thread {
            val bytes = usedSpaceBytes()
            if (bytes > 0 && bytes != Prefs.usedSpaceBytes) {
                Prefs.usedSpaceBytes = bytes
                runOnUiThread { if (!isFinishing) build() }
            }
            spaceJob = null
        }.apply { isDaemon = true }
        spaceJob?.start()
    }

    /** عدد الحزم اللي المستخدم نزّلها — الرقم اللي بيفرّق صف «التنزيلات» عن صف المساحة. */
    private fun downloadsCountLabel(): String = runCatching {
        val count = com.gprayer.app.core.Storage.packs(this).count { it.deletable }
        if (count == 0) getString(R.string.settings_no_downloads)
        else getString(R.string.settings_downloads_count, com.gprayer.app.core.Digits.of(count))
    }.getOrDefault(getString(R.string.settings_no_downloads))

    /**
     * بند د (٣١ ديسمبر): الأرقام بتتعرض عربي هندي في الواجهة العربية زي باقي الشاشات.
     * كان الحجم بيطلع «٢٣.٨ MB» باللاتيني جوه شاشة كل أرقامها عربية.
     */
    private fun formatBytes(bytes: Long): String = com.gprayer.app.core.Digits.of(when {
        bytes >= 1L shl 30 -> getString(R.string.settings_gb, String.format(java.util.Locale.US, "%.1f", bytes / (1L shl 30).toDouble()))
        bytes >= 1L shl 20 -> getString(R.string.settings_mb, String.format(java.util.Locale.US, "%.1f", bytes / (1L shl 20).toDouble()))
        bytes >= 1024 -> getString(R.string.settings_kb, (bytes / 1024).toString())
        else -> getString(R.string.settings_bytes_unit, bytes.toString())
    })

    /** مسح التنزيلات: بيحذف الحزم القابلة للحذف بس، وبيسيب صفحات المصحف المدمجة. */
    private fun confirmClearDownloads() {
        val packs = runCatching { com.gprayer.app.core.Storage.packs(this) }.getOrDefault(emptyList())
            .filter { it.deletable }
        val total = formatBytes(packs.sumOf { it.bytes })
        if (packs.isEmpty()) {
            toast(getString(R.string.settings_no_downloads))
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.settings_clear_downloads))
            .setMessage(getString(R.string.settings_clear_downloads_body, total, packs.size.toString()))
            .setNegativeButton(getString(R.string.settings_cancel), null)
            .setPositiveButton(getString(R.string.settings_erase)) { _, _ ->
                packs.forEach { pack -> pack.roots.forEach { runCatching { it.deleteRecursively() } } }
                toast(getString(R.string.settings_erased, total))
                build()
            }
            .show()
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun build() {
        container.removeAllViews()
        // بلاغ محمد (٣١ ديسمبر): شاشة الضبط طلعت فاضية. السبب: `build()` بتفضّي الحاوية
        // الأول، وبعد كده بتبني الأقسام اللي `want()` بيوافق عليها — وعلى الشاشة الرئيسية
        // مفيش أي قسم بيوافق، فالحاوية تفضل فاضية. أي نداء لـbuild() من الشاشة الرئيسية
        // (تحديث قيمة، رجوع من قسم، أي شيء) كان بيمسح الشاشة كلها.
        if (section == 0) {
            buildHub()
            return
        }

        if (want(SECTION_PRAYER)) run {
        // ---- 1) الموقع والمواقيت — ثمانية صفوف في كارت واحد، بنفس عائلة صفوف التذكيرات ----
        section(R.string.sec_place_times)
        val placeCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.card_bg)
            elevation = dp(3f).toFloat()
            clipToOutline = true
            setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE)
            dividerDrawable = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.card_divider)
            dividerPadding = dp(14f)
        }
        // مدخل واحد لاختيار المدينة: الصف بيعرض الاسم الحالي وبيفتح شاشة اختيار المدينة.
        placeCard.addView(plainRow(getString(R.string.settings_city_name), cityLabel()) {
            startActivity(Intent(this, CityPickerActivity::class.java))
        })
        placeCard.addView(plainRow(getString(R.string.settings_location_method),
            getString(if (Prefs.hasLocation) R.string.location_mode_gps else R.string.location_mode_manual)) {
            choose(getString(R.string.location_mode), listOf(
                true to getString(R.string.location_mode_gps),
                false to getString(R.string.location_mode_manual)
            ), Prefs.hasLocation) { gps ->
                Prefs.hasLocation = gps
                if (gps) requestLocation() else editCoordinates()
                build()
            }
        })
        // بند ١١: اللي معروض هو الميثود اللي الحساب بيمشي بيها فعلًا (ميثود البلد لو
        // المستخدم ماختارش بيده) — قبل كده كان بيعرض اختيار مخزّن مش مستخدم.
        val shownMethod = runCatching {
            com.gprayer.app.core.TimesRepository.effectiveMethod()
        }.getOrDefault(Prefs.method)
        placeCard.addView(plainRow(getString(R.string.settings_calc_method), getString(shownMethod.labelRes)) {
            choose(getString(R.string.method_title), CalcMethod.values().map { it to getString(it.labelRes) }, Prefs.method) {
                Prefs.method = it
                Prefs.methodPickedByHand = true
                refreshEverything()
                build()
            }
        })
        // بند ٢١: نظام الوقت (١٢/٢٤) — كان بيُقرأ ومحدش بيكتبه، فمكانش ليه واجهة
        placeCard.addView(plainRow(getString(R.string.time_format_title), timeFormatLabel()) {
            choose(getString(R.string.time_format_title), listOf(
                false to getString(R.string.time_format_12),
                true to getString(R.string.time_format_24)
            ), Prefs.use24Hour) { on ->
                Prefs.use24Hour = on
                refreshEverything()
                build()
            }
        })
        // بند ٢٢: تعديل التاريخ الهجري ±يومين — نفس الحكاية، الإعداد كان ميت
        placeCard.addView(plainRow(getString(R.string.hijri_offset_title), hijriOffsetLabel()) {
            choose(getString(R.string.hijri_offset_title), listOf(-2, -1, 0, 1, 2).map { it to hijriOffsetOption(it) },
                Prefs.hijriOffset) { days ->
                Prefs.hijriOffset = days
                refreshEverything()
                build()
            }
        })
        placeCard.addView(plainRow(getString(R.string.settings_follow_city), if (Prefs.methodPickedByHand) getString(R.string.state_stopped) else getString(R.string.state_enabled)) {
            Prefs.methodPickedByHand = !Prefs.methodPickedByHand
            if (!Prefs.methodPickedByHand) {
                com.gprayer.app.core.CalcMethod.applyForPlace(this, Prefs.lat, Prefs.lon)
            }
            com.gprayer.app.core.TimesRepository.resetCache()
            refreshEverything()
            build()
        })
        placeCard.addView(plainRow(getString(R.string.settings_adjust_minutes), offsetsLabel()) { editOffsets() })
        placeCard.addView(plainRow(getString(R.string.settings_high_lat), getString(Prefs.highLat.labelRes)) {
            choose(
                getString(R.string.highlat_title),
                com.gprayer.app.core.HighLat.values().map { it to getString(it.labelRes) },
                Prefs.highLat
            ) {
                Prefs.highLat = it
                com.gprayer.app.core.TimesRepository.resetCache()
                refreshEverything()
                build()
            }
        })
        placeCard.addView(plainRow(getString(R.string.settings_asr_madhab), getString(Prefs.madhab.labelRes)) {
            choose(getString(R.string.madhab_title), AsrMadhab.values().map { it to getString(it.labelRes) }, Prefs.madhab) {
                Prefs.madhab = it
                refreshEverything()
                build()
            }
        })
        container.setPadding(container.paddingLeft, 0, container.paddingRight, dp(88f))
        container.addView(placeCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12f) })

        }
        if (want(SECTION_ADHAN)) run {
        // ---- الإشعارات: كارت واحد، ٢٥ سطر في ٦ مجموعات + مفتاح رئيسي، كله inline ----
        container.setPadding(container.paddingLeft, dp(8f), container.paddingRight, dp(88f))
        section(R.string.sec_adhan)
        // بلاغ ٣١ ديسمبر: «التنبيه والأذان والإقامة مشتغلوش». السطر ده بيشغّل الأذان فورًا
        // عشان المستخدم يتأكد من الصوت في ثانية بدل ما يستنى صلاة.
        // شاشة «ليه الأذان مش رنّ؟» — أول صف في الإشعارات، قبل زرار التجربة.
        container.addView(plainRow(
            getString(R.string.adhan_why_entry),
            getString(R.string.adhan_why_entry_sub)
        ) {
            startActivity(Intent(this@SettingsActivity, AdhanDiagnosticsActivity::class.java))
        })
        container.addView(plainRow(
            getString(R.string.settings_test_adhan),
            getString(R.string.settings_test_adhan_sub)
        ) {
            // بند ٩: المسار الحقيقي هو الريسيفر (نفس اللي المنبّه بيرميه) مش نداء الخدمة
            // من الشاشة — الخدمة ممكن تتقبل هنا وتترفض في الخلفية.
            runCatching {
                sendBroadcast(
                    android.content.Intent(
                        this, com.gprayer.app.notify.PrayerAlarmReceiver::class.java
                    ).apply {
                        action = com.gprayer.app.notify.PrayerAlarmScheduler.ACTION_PRAYER_ALARM
                        putExtra(
                            com.gprayer.app.notify.PrayerAlarmScheduler.EXTRA_PRAYER,
                            com.gprayer.app.core.Prayer.FAJR.key
                        )
                        putExtra(
                            com.gprayer.app.notify.PrayerAlarmScheduler.EXTRA_TIME,
                            System.currentTimeMillis()
                        )
                    }
                )
            }
        })
        // «جرّب الإقامة»: نفس مسار الإقامة الحقيقي (الريسيفر) بنغمة الإقامة ووقتها الحالي.
        container.addView(plainRow(
            getString(R.string.settings_test_iqama),
            getString(R.string.settings_test_iqama_sub)
        ) {
            runCatching {
                sendBroadcast(
                    android.content.Intent(
                        this, com.gprayer.app.notify.PrayerAlarmReceiver::class.java
                    ).apply {
                        action = com.gprayer.app.notify.PrayerAlarmScheduler.ACTION_PRAYER_ALARM
                        putExtra(
                            com.gprayer.app.notify.PrayerAlarmScheduler.EXTRA_PRAYER,
                            com.gprayer.app.core.Prayer.FAJR.key
                        )
                        putExtra(
                            com.gprayer.app.notify.PrayerAlarmScheduler.EXTRA_TIME,
                            System.currentTimeMillis()
                        )
                        putExtra(com.gprayer.app.notify.PrayerAlarmScheduler.EXTRA_IQAMA, true)
                    }
                )
            }
        })
        // اختبار التلاتة مع بعض بمواعيد قريبة: تنبيه مسبق بعد دقيقة، أذان بعد دقيقتين،
        // إقامة بعد ٣ دقايق — على نفس منبّهات الإنتاج بالظبط.
        container.addView(plainRow(
            getString(R.string.settings_test_chain),
            getString(R.string.settings_test_chain_sub)
        ) {
            runCatching { com.gprayer.app.notify.PrayerAlarmScheduler.scheduleSelfTest(this) }
            android.widget.Toast.makeText(
                this, R.string.settings_test_chain_toast, android.widget.Toast.LENGTH_LONG
            ).show()
        })

        val rescheduleAll = {
            com.gprayer.app.notify.ReminderScheduler.reschedule(this)
            com.gprayer.app.notify.PrayerAlarmScheduler.reschedule(this)
            com.gprayer.app.core.AdhkarReminder.schedule(this)
        }

        val masterOn = Prefs.notifMaster
        /**
         * بند ٢٨ (من المراجعة): بعض الصفوف حالتها في النظام مش في التطبيق (تجاوز عدم الإزعاج،
         * الجدولة الدقيقة). اللمبة في الحالة دي مؤشر بس — مش مفتاح. `readOnlyLamp = true`
         * بيخليها تعرض الحالة وما تستقبلش لمس، والصف كله بيفتح إعدادات النظام.
         */
        fun switchLine(label: String, on: Boolean, value: String? = null,
                       onRowTap: (() -> Unit)? = null, readOnlyLamp: Boolean = false,
                       onToggle: (Boolean) -> Unit) {
            val row = baseRow()
            rowTitle(row, label)
            if (!value.isNullOrEmpty()) rowValue(row, value)
            // مراجعة محمد: قيمة زي «١٠ دقايق» كانت بتتغير من غير أي علامة إن الصف بيتضغط.
            // سهم صغير جنب القيمة بيقول إن فيه اختيار تاني ورا الصف (٥/١٠/١٥).
            if (onRowTap != null && !readOnlyLamp) addChevron(row)
            val t = com.gprayer.app.ui.views.LampSwitchView(this)
            t.isChecked = on
            if (readOnlyLamp) {
                t.isClickable = false
                t.isFocusable = false
                t.alpha = 0.45f
                t.contentDescription = if (on) "on" else "off"
            }
            t.onToggle = { v -> onToggle(v) }
            row.addView(t, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(12f) })
            val isMaster = label == getString(R.string.settings_all_notifications)
            if (!masterOn && !isMaster) {
                row.alpha = 0.4f
                t.isEnabled = false
                row.setOnClickListener { }
            } else {
                row.setOnClickListener { if (onRowTap != null) onRowTap() else t.performClick() }
            }
        }
        fun actionLine(label: String, value: String, onClick: () -> Unit) {
            val row = baseRow()
            rowTitle(row, label)
            rowValue(row, value)
            addChevron(row)
            row.setOnClickListener { onClick() }
        }
        fun bodyNote(text: String) {
            val holder = card ?: hubCard ?: container
            holder.addView(TextView(this).apply {
                this.text = text
                textSize = 11.5f
                setTextColor(palette.muted)
                setPadding(dp(16f), dp(4f), dp(16f), dp(8f))
                Fonts.body(this, this@SettingsActivity)
            })
        }
        fun groupLabel(text: String) {
            val holder = card ?: hubCard ?: container
            holder.addView(TextView(this).apply {
                this.text = text
                textSize = 11.5f
                setTextColor(palette.gold)
                setPadding(dp(14f), dp(14f), dp(14f), dp(2f))
                Fonts.body(this, this@SettingsActivity, isBold = true)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        fun minutesLabel(minutes: Int): String = getString(R.string.settings_minutes_unit, com.gprayer.app.core.Digits.of(minutes.toString()))
        /**
         * بند ٤ (مراجعة ٢ يناير): المفتاح الرئيسي كان بيكتب فوق اختيارات المستخدم —
         * تشغيله بيرجّع كل الصلوات والإقامة والأذكار والمناسبات ON حتى اللي المستخدم
         * قافله بنفسه. المفتاح بقى **بوابة** بس: بيقفل/بيفتح الإشعارات كلها من غير ما
         * يغيّر القيم المحفوظة. الدالة دي بتتنادى مرة واحدة بس، أول ما المفتاح يتفتح
         * على جهاز لسه ما اظبطش فيه حاجة.
         */
        fun applyNotificationDefaultsOnce() {
            Prefs.adhanEnabled = true
            Prefs.notificationsEnabled = true
            for (pr in com.gprayer.app.core.Prayer.five) Prefs.setNotifyFor(pr, true)
            Prefs.iqamaTone = com.gprayer.app.notify.NotificationHelper.IQAMA_CALL
            Prefs.preAlertMinutes = 10
            Prefs.adhkarAfterPrayer = true
            Prefs.khatmaReminderOn = true
            Prefs.adhkarRemindersOn = true
            Prefs.fridayReminderOn = true
            Prefs.whiteDaysReminderOn = true
            Prefs.mondayThursdayOn = true
            for (occ in com.gprayer.app.notify.OccasionScheduler.ALL) Prefs.setOccasion(occ, true)
            com.gprayer.app.notify.OccasionScheduler.reschedule(this)
        }
        fun switchOffEveryNotification() {
            Prefs.adhanEnabled = false
            for (pr in com.gprayer.app.core.Prayer.five) Prefs.setNotifyFor(pr, false)
            Prefs.iqamaTone = "none"
            Prefs.preAlertMinutes = 0
            Prefs.adhkarAfterPrayer = false
            Prefs.khatmaReminderOn = false
            Prefs.adhkarRemindersOn = false
            Prefs.fridayReminderOn = false
            Prefs.whiteDaysReminderOn = false
            Prefs.mondayThursdayOn = false
            for (occ in com.gprayer.app.notify.OccasionScheduler.ALL) Prefs.setOccasion(occ, false)
            com.gprayer.app.notify.OccasionScheduler.reschedule(this)
        }

        // المفتاح الرئيسي: بيقفل/بيفتح كل مفاتيح الكارت
        switchLine(
            getString(R.string.settings_all_notifications),
            Prefs.notifMaster,
            if (Prefs.notifMaster) getString(R.string.settings_notif_on) else getString(R.string.settings_notif_off)
        ) { on ->
            Prefs.notifMaster = on
            // بوابة، مش «شغّل الكل»: القيم اللي المستخدم ظبطها بتفضل زي ما هي، وترجع
            // شغالة زي ما كانت لما يفتح المفتاح تاني.
            if (on && !Prefs.notifDefaultsApplied) {
                Prefs.notifDefaultsApplied = true
                applyNotificationDefaultsOnce()
            }
            rescheduleAll()
            build()
        }

        // ---- مجموعة ١: الأذان والإقامة ----
        groupLabel(getString(R.string.settings_group_adhan_iqama))
        // قرار محمد (٢٩ ديسمبر): التلاتة الأساسية في مجموعة واحدة وبترتيب اليوم —
        // قبل الأذان، الأذان، الإقامة — قبل أي حاجة تانية.
        // ١ التنبيه قبل الأذان — سويتش + ٥/١٠/١٥ (١٠ افتراضي)
        switchLine(
            getString(R.string.settings_pre_adhan_alert),
            Prefs.preAlertMinutes > 0,
            if (Prefs.preAlertMinutes > 0) minutesLabel(Prefs.preAlertMinutes) else getString(R.string.off),
            onToggle = { on ->
                Prefs.preAlertMinutes = if (on) 10 else 0
                PrayerAlarmScheduler.reschedule(this)
                build()
            },
            onRowTap = {
                chooseCompact(
                    getString(R.string.settings_pre_adhan_alert),
                    listOf(5, 10, 15).map { it to minutesLabel(it) },
                    if (Prefs.preAlertMinutes == 0) 10 else Prefs.preAlertMinutes
                ) {
                    Prefs.preAlertMinutes = it
                    PrayerAlarmScheduler.reschedule(this)
                    build()
                }
            }
        )
        // ١ صوت الأذان
        // بند ١٠: المفتاح كان مدفون في الكود من غير واجهة. الصف بيستخدم اسم قناة الاهتزاز
        // الموجود أصلاً، فمفيش نص جديد محتاج ترجمة.
        switchLine(
            getString(R.string.notify_vibrate_channel_name),
            Prefs.vibrate,
            null,
            onToggle = { on ->
                Prefs.vibrate = on
                com.gprayer.app.notify.NotificationHelper.ensureChannels(this)
                build()
            }
        )
        actionLine(getString(R.string.settings_adhan_sound), soundLabel(Prefs.adhanSound)) { chooseSound() }
        // توجيه محمد (١ يناير): يسمع كل صوت من جوه التطبيق قبل الميعاد — بنفس مسار التشغيل
        // الحقيقي (نفس الملفات، ونفس USAGE_ALARM اللي المشغّل بيستخدمه).
        actionLine(getString(R.string.settings_sound_preview), "") { showSoundPreviewDialog() }
        // ٢ الأذان لكل صلاة — خمس سويتشات
        val prayerNames = listOf(getString(R.string.prayer_fajr), getString(R.string.prayer_dhuhr), getString(R.string.prayer_asr), getString(R.string.prayer_maghrib), getString(R.string.prayer_isha))
        // بند واحد لكل صلاة (عيب محمد ٣٠ ديسمبر): كان في صفين بنفس الاسم «الأذان لصلاة X» —
        // واحد للمفتاح وواحد لوضع الصلاة. بقوا صف واحد: المفتاح على الشمال، والدوسة على الصف
        // بتفتح وضع الصلاة (أذان / تنبيه / صامت). مفيش وظيفة اتشالت، التكرار بس.
        com.gprayer.app.core.Prayer.five.forEachIndexed { i, pr ->
            switchLine(
                getString(R.string.settings_adhan_for, prayerNames[i]),
                Prefs.notifyFor(pr),
                modeLabel(Prefs.prayerMode(pr)),
                onToggle = { on ->
                    Prefs.setNotifyFor(pr, on)
                    PrayerAlarmScheduler.reschedule(this)
                },
                onRowTap = {
                    choose(
                        getString(R.string.prayer_mode_title) + " — " + prayerNames[i],
                        PrayerMode.values().map { it to modeLabel(it) },
                        Prefs.prayerMode(pr)
                    ) { mode ->
                        Prefs.setPrayerMode(pr, mode)
                        build()
                    }
                }
            )
        }
        // ٣ الإقامة — بلوك واحد بكارت واحد (قرار محمد ١٠:٠٠): مفتاح الإشعار وتحته
        // دقائق الإقامة لكل صلاة، كلهم بنفس أسلوب الصف الجديد — مفيش عنصر بأسلوب قديم.
        groupLabel(getString(R.string.settings_sec_iqama))
        val iqamaCard = settingsCard()
        iqamaCard.addView(
            settingsRow(
                R.drawable.ds_bell,
                getString(R.string.settings_iqama_notification),
                if (Prefs.iqamaTone != "none") iqamaSoundLabel() else getString(R.string.settings_silent),
                valueIsSwitch = true,
                switchOn = Prefs.iqamaTone != "none",
                onSwitch = { on ->
                    Prefs.iqamaTone = if (on) com.gprayer.app.notify.NotificationHelper.IQAMA_CALL else "none"
                    com.gprayer.app.notify.PrayerAlarmScheduler.reschedule(this)
                    build()
                }
            )
        )
        for (i in 0..4) {
            val index = i
            iqamaCard.addView(
                settingsRow(
                    R.drawable.ic_tool_calendar,
                    prayerNames[i],
                    getString(
                        R.string.settings_minutes_unit,
                        com.gprayer.app.core.Digits.of(Prefs.iqamaFor(index).toString())
                    ),
                    divider = i < 4
                ) {
                    val options = (0..40).filter { it == 0 || it >= 5 }
                    choose(
                        getString(R.string.settings_sec_iqama) + " — " + prayerNames[i],
                        options.map {
                            it to if (it == 0) getString(R.string.state_stopped)
                            else getString(R.string.settings_minutes_unit, com.gprayer.app.core.Digits.of(it.toString()))
                        },
                        Prefs.iqamaFor(index)
                    ) { minutes ->
                        Prefs.setIqamaFor(index, minutes)
                        runCatching { com.gprayer.app.notify.PrayerAlarmScheduler.reschedule(this) }
                        build()
                    }
                }
            )
        }
        container.addView(iqamaCard, cardParams())

        // ---- مجموعة ٤: الأسبوع ----
        groupLabel(getString(R.string.settings_group_week))
        // ١١ تذكير الجمعة
        val fridayTime = Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.FRIDAY) ?: (10 to 0)
        switchLine(
            getString(R.string.settings_friday_reminder),
            Prefs.fridayReminderOn,
            clock(fridayTime.first, fridayTime.second),
            onToggle = { on ->
                Prefs.fridayReminderOn = on
                // أول ما يتفتح، الوقت المعروض هو اللي بيتحفظ في المُجدول — الصف ما يكدبش
                if (on && Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.FRIDAY) == null) {
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.FRIDAY, fridayTime.first, fridayTime.second)
                }
                rescheduleAll()
            },
            onRowTap = {
                chooseClock(fridayTime.first, fridayTime.second) { h, m ->
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.FRIDAY, h, m)
                    Prefs.fridayReminderOn = true
                    rescheduleAll(); build()
                }
            }
        )
        // ١٢ الأيام البيض — بند ٣٩: مفتاح + وقت يختاره المستخدم (كان ٨ م ثابت)
        val whiteTime = Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.WHITE_EVE) ?: (20 to 0)
        switchLine(
            getString(R.string.settings_white_days),
            Prefs.whiteDaysReminderOn,
            clock(whiteTime.first, whiteTime.second),
            onToggle = { on ->
                Prefs.whiteDaysReminderOn = on
                if (on && Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.WHITE_EVE) == null) {
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.WHITE_EVE, whiteTime.first, whiteTime.second)
                }
                rescheduleAll()
            },
            onRowTap = {
                chooseClock(whiteTime.first, whiteTime.second) { h, m ->
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.WHITE_EVE, h, m)
                    Prefs.whiteDaysReminderOn = true
                    rescheduleAll(); build()
                }
            }
        )
        // ١٣ الاثنين والخميس — نفس القاعدة: مفتاح + وقت
        val fastTime = Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.FAST_MONDAY) ?: (20 to 0)
        switchLine(
            getString(R.string.settings_mon_thu),
            Prefs.mondayThursdayOn,
            clock(fastTime.first, fastTime.second),
            onToggle = { on ->
                Prefs.mondayThursdayOn = on
                if (on && Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.FAST_MONDAY) == null) {
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.FAST_MONDAY, fastTime.first, fastTime.second)
                }
                rescheduleAll()
            },
            onRowTap = {
                chooseClock(fastTime.first, fastTime.second) { h, m ->
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.FAST_MONDAY, h, m)
                    Prefs.mondayThursdayOn = true
                    rescheduleAll(); build()
                }
            }
        )
        // قرار محمد (٣٠ ديسمبر): `AlarmsActivity` اتشالت كشاشة مستقلة. وظايفها بقت صفوف
        // هنا: الجدولة الدقيقة واستثناء البطارية وتجربة الأذان وسجل الأخطاء في المجموعة
        // الرابعة، ومفاتيح كل تنبيه في القايمة الواحدة.

        // ---- مجموعة ٥: المناسبات (٨ سويتشات، تنبيه قبلها بيوم ٨ م) ----
        groupLabel(getString(R.string.settings_sec_occasions))
        for (occasion in com.gprayer.app.notify.OccasionScheduler.ALL) {
            val label = getString(com.gprayer.app.notify.NotificationHelper.occasionLabel(occasion))
            switchLine(label, Prefs.occasionOn(occasion), getString(R.string.settings_day_before_8pm)) { on ->
                Prefs.setOccasion(occasion, on)
                com.gprayer.app.notify.OccasionScheduler.reschedule(this)
            }
        }

        // ---- مجموعة ٣: الأذكار والورد ----
        groupLabel(getString(R.string.settings_group_adhkar))
        // ٨ الختمة والورد اليومي
        val wardTime = Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.WARD) ?: (16 to 30)
        switchLine(
            getString(R.string.settings_khatma_daily),
            Prefs.khatmaReminderOn,
            clock(wardTime.first, wardTime.second),
            onToggle = { on ->
                Prefs.khatmaReminderOn = on
                // أول ما يتفتح، الوقت المعروض هو اللي بيتحفظ في المُجدول — الصف ما يكدبش
                if (on && Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.WARD) == null) {
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.WARD, wardTime.first, wardTime.second)
                }
                rescheduleAll()
            },
            onRowTap = {
                chooseClock(wardTime.first, wardTime.second) { h, m ->
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.WARD, h, m)
                    Prefs.khatmaReminderOn = true
                    rescheduleAll(); build()
                }
            }
        )
        // ٩ أذكار الصباح
        val morningTime = Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.MORNING) ?: (6 to 0)
        switchLine(
            getString(R.string.settings_adhkar_morning),
            Prefs.adhkarRemindersOn,
            clock(morningTime.first, morningTime.second),
            onToggle = { on ->
                Prefs.adhkarRemindersOn = on
                // أول ما يتفتح، الوقت المعروض هو اللي بيتحفظ في المُجدول — الصف ما يكدبش
                if (on && Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.MORNING) == null) {
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.MORNING, morningTime.first, morningTime.second)
                }
                rescheduleAll()
            },
            onRowTap = {
                chooseClock(morningTime.first, morningTime.second) { h, m ->
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.MORNING, h, m)
                    Prefs.adhkarRemindersOn = true
                    rescheduleAll(); build()
                }
            }
        )
        // ١٠ أذكار المساء
        val eveningTime = Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.EVENING) ?: (18 to 0)
        switchLine(
            getString(R.string.settings_adhkar_evening),
            Prefs.adhkarRemindersOn,
            clock(eveningTime.first, eveningTime.second),
            onToggle = { on ->
                Prefs.adhkarRemindersOn = on
                // أول ما يتفتح، الوقت المعروض هو اللي بيتحفظ في المُجدول — الصف ما يكدبش
                if (on && Prefs.reminderTimeOrNull(com.gprayer.app.notify.ReminderScheduler.EVENING) == null) {
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.EVENING, eveningTime.first, eveningTime.second)
                }
                rescheduleAll()
            },
            onRowTap = {
                chooseClock(eveningTime.first, eveningTime.second) { h, m ->
                    Prefs.setReminderTime(com.gprayer.app.notify.ReminderScheduler.EVENING, h, m)
                    Prefs.adhkarRemindersOn = true
                    rescheduleAll(); build()
                }
            }
        )

        // ---- مجموعة ٢: تنبيهات الصلاة ----
        // (عيب محمد ٣٠ ديسمبر) كان عنوان المجموعة «كل الإشعارات» — نفس نص المفتاح الرئيسي
        // اللي فوقه بالحرف، فالمستخدم يشوف بند مكرر. العنوان بقى «إشعارات عامة».
        groupLabel(getString(R.string.notif_group_general))
        // ٥ «صليت؟ اقرا أذكار بعد الصلاة» — سويتش + ٢٠/٢٥/٣٠ (٢٥ افتراضي)
        switchLine(
            getString(R.string.settings_prayed_read_adhkar),
            Prefs.adhkarAfterPrayer,
            minutesLabel(Prefs.adhkarAfterMinutes),
            onToggle = { on ->
                // إعداد واحد = مفتاح واحد: الإشعار بيتبعت من AdhkarReminderReceiver وحده.
                Prefs.adhkarAfterPrayer = on
                rescheduleAll()
            },
            onRowTap = {
                chooseCompact(
                    getString(R.string.settings_prayed_read_adhkar),
                    listOf(20, 25, 30).map { it to minutesLabel(it) },
                    Prefs.adhkarAfterMinutes
                ) {
                    Prefs.adhkarAfterMinutes = it
                    Prefs.adhkarAfterPrayer = true
                    rescheduleAll(); build()
                }
            }
        )
        // ٦ العد التنازلي
        switchLine(
            getString(R.string.settings_next_prayer_countdown),
            com.gprayer.app.core.CountdownNotification.enabled(this)
        ) { on -> com.gprayer.app.core.CountdownNotification.setEnabled(this, on) }
        // (قرار محمد ٣٠ ديسمبر) صف «المناسبات» اتشال نهائيًا: مفاتيح المناسبات الثمانية
        // موجودة فوق في مجموعتها، والصف كان بيفتح حوار `showOccasions` اللي كان بيرمي
        // ClassCastException (occasionLabel بيرجّع Int وبيتحوّل لـCharSequence) فماكانش بيفتح.
        // ٧ تجاوز عدم الإزعاج
        switchLine(
            getString(R.string.settings_dnd_bypass),
            dndAllowed(),
            onRowTap = { openDndSettings() },
            readOnlyLamp = true
        ) { }
        // مدخل «إعدادات إشعارات النظام»: المكان اللي بيوقف كل إشعارات التطبيق أو يظبّط قنواتها،
        // وكانت الدالة `openNotificationSettings` موجودة من غير أي زرار بيوصلها.
        textActionRow(getString(R.string.settings_system_notifications)) { openNotificationSettings() }
        // بند ٢٥ (من المراجعة): «آية/حديث اليوم» كان مبني بالكامل (DailyScheduler +
        // DailyReceiver) بس مفيش أي مكان بيكتب `dailyEnabled` — فالتنبيه ماكانش بيطلع أبدًا.
        // الصف ده هو المدخل، وهو الوحيد اللي بيكتب المفتاح.
        switchLine(
            getString(R.string.daily_ayah),
            Prefs.dailyEnabled,
            com.gprayer.app.core.Digits.of(Prefs.dailyHour.toString()) + ":00",
            onRowTap = {
                chooseClock(Prefs.dailyHour, 0) { h, _ ->
                    Prefs.dailyHour = h
                    Prefs.dailyEnabled = true
                    com.gprayer.app.core.DailyScheduler.reschedule(this)
                    build()
                }
            }
        ) { on ->
            Prefs.dailyEnabled = on
            com.gprayer.app.core.DailyScheduler.reschedule(this)
        }

        // ---- مجموعة ٦: جاهزية التنبيهات ----
        groupLabel(getString(R.string.settings_group_ready))
        // ٢٢ حالة الإشعارات
        // قرار محمد (٢٩ ديسمبر): صف «حالة الإشعارات» اتشال خلاص — ملهاش لازمة، وكان بيطبع
        // سطر جديد مع كل دوسة. لو الإذن مقفول، التطبيق بيطلبه عند أول تنبيه فعلي.
        // ٢٣ الجدولة الدقيقة
        switchLine(
            getString(R.string.settings_exact_scheduling),
            exactAlarmAllowed(),
            onRowTap = { openExactAlarmSettings() },
            readOnlyLamp = true
        ) { }
        // ٢٤ استثناء البطارية
        actionLine(getString(R.string.settings_battery_exemption), if (ignoringBattery()) getString(R.string.settings_exempt) else getString(R.string.settings_not_exempt)) {
            openBatterySettings()
        }
        // ٢٦ سجل أخطاء الأذان — كان في AlarmsActivity، ومكانه هنا بعد ما اتشالت.
        // زرار «جرّب الأذان» مكانه أول القسم بس — كان مكرر هنا كمان (توجيه ٣١ ديسمبر).
        }

        // ---- بند ١٨ (3.0.0): خيارات القراءة مكانها درج القارئ بس.
        //      الإعدادات فيها سطر واحد بيفتح نفس الدرج — مفيش تكرار بين الشاشتين.
        if (want(SECTION_MUSHAF)) run {
            section(R.string.sec_quran)
            val mode = when {
                Prefs.quranLargeReading -> 2
                Prefs.quranContinuous -> 1
                else -> 0
            }
            plainRow(
                getString(R.string.reading_mode_title),
                getString(
                    when (mode) {
                        2 -> R.string.reading_mode_large
                        1 -> R.string.reading_mode_continuous
                        else -> R.string.reading_mode_page
                    }
                )
            ) {
                startActivity(
                    Intent(this, QuranReaderActivity::class.java)
                        .putExtra(QuranReaderActivity.EXTRA_OPEN_PANEL, true)
                )
            }
        }

        if (want(SECTION_LOOK)) run {
        // ---- المظهر واللغة — صفوف صريحة في كارت واحد ----
        section(R.string.sec_theme)
        val lookCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.card_bg)
            elevation = dp(3f).toFloat()
            clipToOutline = true
            setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE)
            dividerDrawable = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.card_divider)
            dividerPadding = dp(14f)
        }
        lookCard.addView(plainRow(getString(R.string.settings_appearance), themeLabel()) { chooseTheme() })
        lookCard.addView(plainRow(getString(R.string.mushaf_night_mode), nightModeLabel()) {
            choose(getString(R.string.mushaf_night_mode), listOf("system" to getString(R.string.settings_auto), "night" to getString(R.string.on), "day" to getString(R.string.off)), Prefs.themeMode) {
                Prefs.themeMode = it
                recreate()
            }
        })
        // توجيه محمد (١ يناير): صف «حجم الخط» اتشال من الضبط نهائيًا — مكانه درج القارئ
        // النصي بس (QuranReaderActivity بيقدّر يزوّد/يصغّر، وMushafReaderActivity عنده اختيار
        // الدرجات). الإعداد نفسه لسه محفوظ في Prefs.fontScale وبيتطبّق على كل شاشة في
        // BaseActivity، فمفيش وظيفة ضاعت — بس المدخل بقى واحد.
        lookCard.addView(plainRow(getString(R.string.language_title), languageLabel()) {
            choose(getString(R.string.language_title), com.gprayer.app.core.LocaleHelper.OFFERED, Prefs.language) { lang ->
                Prefs.language = lang
                // قرار محمد (٢٨ ديسمبر): تغيير اللغة بيغيّر المصحف النصي كمان، مش الواجهة بس.
                // قبل كده الشاشة كانت بتتعاد باللغة الجديدة والمصحف النصي يفضل بنسخة اللغة
                // القديمة (أو عربي) لأن followLanguage مكانش بيتنادى من هنا — كان في شاشة
                // الترحيب بس. الدالة دي بتربط نسخة المصحف المدمجة بلغة الواجهة.
                com.gprayer.app.core.TranslationRepository.followLanguage(this@SettingsActivity)
                // اللغة تتطبّق على نظام الـlocales كمان، وده بيعيد بناء الشاشة لوحده
                com.gprayer.app.core.LocaleHelper.applyToApp()
                // الإشعار الدايم بيتعاد بناؤه باللغة الجديدة فورًا (مش مستني أول صلاة).
                runCatching { com.gprayer.app.core.CountdownNotification.refresh(this@SettingsActivity) }
                recreate()
            }
        })
        container.addView(lookCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12f) })
        }

        if (want(SECTION_DATA)) run {
        // ---- البيانات والمساحة — صفوف صريحة في كارت واحد ----
        section(R.string.sec_data)
        val dataCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.card_bg)
            elevation = dp(3f).toFloat()
            clipToOutline = true
            setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE)
            dividerDrawable = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.card_divider)
            dividerPadding = dp(14f)
        }
        // توجيه محمد (٣١ ديسمبر): أربع صفوف كانوا بيفتحوا نفس شاشة التنزيلات، و«المساحة
        // المستخدمة» كانت بتعيد نفس الرقم اللي في الشاشة الرئيسية. بقى صف واحد للتنزيلات
        // (بالمساحة الحالية)، والتفاصيل لكل نوع جوه شاشة التنزيلات نفسها.
        dataCard.addView(plainRow(getString(R.string.downloads_title), usedSpaceLabel()) {
            startActivity(Intent(this, DownloadsActivity::class.java))
        })
        dataCard.addView(plainRow(getString(R.string.settings_export), "") { createBackup() })
        dataCard.addView(plainRow(getString(R.string.settings_import), "") { restoreBackup() })
        dataCard.addView(plainRowRed(getString(R.string.settings_clear_downloads), "") { confirmClearDownloads() })
        container.addView(dataCard, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12f) })
        }

        if (want(SECTION_ABOUT)) run {
        // ---- 6) عن التطبيق — ستة صفوف زي set_about ----
        section(R.string.sec_about)
        infoRow(getString(R.string.about_installed_version, versionName(), versionCode().toString()))
        // بند ٨٦ (من المراجعة): بصمة البيلد كانت بتتولّد في `build.gradle` (BUILD_STAMP)
        // ومحدش بيعرضها، فـ«عن التطبيق» كان بيوري رقم النسخة بس — ومش ممكن تعرف أي كوميت
        // اتبنى منه الـAPK اللي في إيدك. دلوقتي بتتعرض زي ما هي: نسخة · كوميت · وقت البناء.
        infoRow(
            getString(
                R.string.about_build_fingerprint,
                com.gprayer.app.BuildConfig.BUILD_STAMP,
                com.gprayer.app.BuildConfig.GIT_COMMIT,
                com.gprayer.app.BuildConfig.GIT_BRANCH
            )
        )
        // بند ١٣ (مراجعة ٢ يناير): مجرد الضغط على «تحديث التطبيق» كان بيشغّل إشعارات
        // التحديث من نفسه (notifyUpdate = true) قبل الفحص — يعني الصف بيغيّر إعداد
        // المستخدم من غير ما يقول. بقى يفحص بس، والإشعار بيفضل قرار المستخدم من مفتاحه.
        actionRow(R.string.notif_general_update) { runUpdateCheck() }
        actionRow(R.string.rate_title) {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(com.gprayer.app.core.UpdateLinks.ratingTarget())))
        }
        actionRow(R.string.share_app_title) { shareApp() }
        actionRow(R.string.about_sources) { showLicenses() }
        textActionRow(getString(R.string.settings_privacy)) {
            infoRow(getString(R.string.about_privacy_net))
        }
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

    /** "صفحة ١٢٣" or "لا يوجد" - the place the reader asked to carry on from. */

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
            if (Prefs.notifyUpdate) com.gprayer.app.notify.UpdateNotice.post(this, remote.versionCode, remote.versionName)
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

    /** زي section(Int) بالظبط بس بعنوان نصّي: بتفتح كارت الصفوف، من غيرها الصفوف بتتوه. */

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
        // عنوان الشاشة فوق بيقول نفس اسم القسم — ما نكررش نفس الكلمة مرتين
        val screenName = if (section == SECTION_ADHAN) label.text.toString().trim() else partTitle(section).trim()
        if (screenName.isNotEmpty() && screenName == label.text.toString().trim()) {
            label.visibility = View.GONE
        }
        val mark = android.widget.ImageView(this)
        if (label.visibility == View.GONE) mark.visibility = View.GONE
        mark.setImageResource(sectionIconFor(titleRes))
        mark.setColorFilter(palette.muted)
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
        group.elevation = dp(3f).toFloat()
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
     * في التطبيق مكتوبة بالعامية وبال الفصحى مع بعض («تعديل الدقائق» · «طريقة الحساب»).
     * الترتيب مهم: الأخص قبل الأعم.
     */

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
        // الموك: كل إعداد صف كامل العرض في قايمة واحدة — مش بلاطتين في سطر
        val parent = card ?: hubCard ?: container
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(56f)
        row.setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        parent.addView(row, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        tileLine = null
        tileCount = 0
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
        // الموك: عنوان عريض على اليمين، من غير مربع أيقونة
        val labels = LinearLayout(this)
        labels.orientation = LinearLayout.VERTICAL
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 14.5f
        tv.setTextColor(palette.text)
        tv.gravity = Gravity.START
        Fonts.body(tv, this, true)
        labels.addView(tv)
        if (!subtitle.isNullOrBlank()) {
            val sub = TextView(this)
            sub.text = subtitle
            sub.textSize = 11.5f
            sub.setTextColor(palette.muted)
            sub.setPadding(0, dp(2f), 0, 0)
            Fonts.body(sub, this@SettingsActivity)
            labels.addView(sub)
        }
        row.addView(labels, LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ))
        return tv
    }

    private fun rowValue(row: LinearLayout, text: String, ltr: Boolean = false): TextView {
        val tv = TextView(this)
        tv.text = text
        if (ltr) tv.textDirection = View.TEXT_DIRECTION_LTR
        tv.textSize = 12.5f
        tv.gravity = Gravity.END
        tv.setTextColor(palette.gold)
        tv.maxLines = 1
        tv.includeFontPadding = false
        Fonts.body(tv, this)
        row.addView(tv, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dp(4f) })
        return tv
    }

    /** The hour the ward reminder comes at: a plain clock. */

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
        chevron.setColorFilter(palette.muted)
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
            // في صف أفقي، عرض MATCH_PARENT للـline بيكسر قياس الصف ويرفع ارتفاعه
            row.addView(line, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        } else {
            row.addView(chevron, lp)
        }
    }

    /** نفس سطر القيمة بس بعنوان نصّي جاهز — النصوص الجديدة بتتكتب في الكود مش في strings.xml. */

    /** نفس سطر الإجراء بس بلون تحذيري — زي «مسح التنزيلات» في الموك. */

    private fun textActionRow(title: String, onClick: () -> Unit) {
        val row = baseRow()
        rowTitle(row, title)
        addChevron(row)
        row.setOnClickListener { onClick() }
    }

    private fun actionRow(titleRes: Int, onClick: () -> Unit) {
        val row = baseRow()
        rowTitle(row, getString(titleRes))
        addChevron(row)
        row.setOnClickListener { onClick() }
    }


    private fun clockLabel(hour: Int, minute: Int): String =
        com.gprayer.app.core.Digits.of(String.format(java.util.Locale.US, "%02d:%02d", hour, minute))

    /** منتقي ساعة ودقيقة بسيط: ساعة ثم دقيقة، بقيم مبنية في الكود بلا موارد جديدة. */
    private fun chooseClock(hour: Int, minute: Int, onPick: (Int, Int) -> Unit) {
        val hours = (0..23).toList()
        chooseCompact(
            getString(R.string.unit_hour),
            hours.map { it to clockLabel(it, 0).substringBefore(':') },
            hour
        ) { pickedHour ->
            chooseCompact(
                getString(R.string.unit_minute),
                listOf(0, 5, 10, 15, 20, 25, 30, 35, 40, 45, 50, 55).map { it to clockLabel(pickedHour, it) },
                minute
            ) { pickedMinute -> onPick(pickedHour, pickedMinute) }
        }
    }

    private fun adhkarDelayLabelFor(minutes: Int): String =
        getString(R.string.pre_alert_minutes, Digits.of(minutes))

    private fun textSizeName(level: com.gprayer.app.core.TextLevel): String = getString(
        when (level) {
            com.gprayer.app.core.TextLevel.SMALL -> R.string.text_size_small
            com.gprayer.app.core.TextLevel.NORMAL -> R.string.text_size_normal
            com.gprayer.app.core.TextLevel.LARGE -> R.string.text_size_large
        }
    )

    private fun textSizeLabel(): String =
        textSizeName(com.gprayer.app.core.TextLevel.of(Prefs.fontScale))

    private fun modeLabel(mode: PrayerMode): String = getString(
        when (mode) {
            PrayerMode.ADHAN -> R.string.mode_adhan
            PrayerMode.VIBRATE -> R.string.mode_vibrate
            PrayerMode.SILENT -> R.string.mode_silent
        }
    )

    /** The address is tappable: one tap copies it, which is all a widget app needs. */

    /** Tapping the number opens the dialer; long press copies it. */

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

    private fun reciterLabel(): String =
        com.gprayer.app.core.QuranAudio.reciter(this, Prefs.quranReciter)?.arabic
            ?: com.gprayer.app.core.QuranAudio.DEFAULT

    private fun soundLabel(sound: AdhanSound): String = when (sound) {
        AdhanSound.None -> getString(R.string.adhan_sound_none)
        // The row must name the tone that is actually stored: the full adhan and the short
        // takbir are both Bundled, so the id decides the label. Before this, picking the short
        // one still showed "أذان كامل".
        is AdhanSound.Bundled -> getString(
            if (sound.id == 2) R.string.adhan_sound_mecca else R.string.adhan_sound_1
        )
        is AdhanSound.DeviceFile -> {
            // The name is what the row must say. If an older install stored only the uri,
            // the name is recovered from it once and kept from then on.
            var name = Prefs.adhanDeviceName
            if (name.isBlank()) {
                name = nameFromUri(sound.uri)
                if (name.isNotBlank()) Prefs.adhanDeviceName = name
            }
            // بند محمد (٢ يناير): لو الملف اتمسح من التليفون، الصف يقول كده بوضوح
            // بدل ما يعرض اسم ملف مش موجود والأذان يطلع صامت.
            if (!AdhanSound.readable(this, sound.uri)) {
                getString(R.string.adhan_file_missing)
            } else if (name.isNotBlank()) getString(R.string.adhan_current_file, name)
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
    /**
     * «معاينة الأصوات»: كل صوت بيسمعه المستخدم من هنا هو نفس الملف اللي هيتشغّل في الميعاد،
     * على نفس المسار (USAGE_ALARM) — ضغطة تانية على نفس الصف بتوقف.
     */
    private fun showSoundPreviewDialog() {
        val items = ArrayList<Pair<String, Uri>>()
        items.add(
            Pair(
                getString(R.string.settings_pre_alert_sound),
                Uri.parse("android.resource://" + packageName + "/" + R.raw.pre_adhan_fajr)
            )
        )
        items.add(
            getString(R.string.adhan_sound_mecca) to
                Uri.parse("android.resource://" + packageName + "/" + com.gprayer.app.core.AdhanSound.resId(2))
        )
        items.add(
            getString(R.string.adhan_sound_1) to
                Uri.parse("android.resource://" + packageName + "/" + com.gprayer.app.core.AdhanSound.resId(1))
        )
        val iqamaUri: Uri = com.gprayer.app.notify.NotificationHelper.iqamaSoundUri(this, Prefs.iqamaTone)
            ?: Uri.parse("android.resource://" + packageName + "/" + R.raw.iqama_call)
        items.add(Pair(getString(R.string.settings_iqama), iqamaUri))
        (Prefs.adhanSound as? com.gprayer.app.core.AdhanSound.DeviceFile)?.uri
            ?.takeIf { it.isNotEmpty() }
            ?.let { items.add(getString(R.string.adhan_sound_device) to Uri.parse(it)) }

        // عيب بصري (مراجعة محمد): القائمة القديمة كانت صفوف نص من غير زرار تشغيل،
        // ومفيش أي علامة بتقول أنهي صوت شغال دلوقتي. كل صف بقى فيه ▶ بيتحول ⏸ وهو شغال،
        // وعلامة 🔊 + خلفية مميزة على الصف الشغال.
        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val palette = com.gprayer.app.core.Palette.of(this)
        val accent = palette.accent
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(4))
        }

        val rows = ArrayList<Triple<TextView, TextView, View>>()
        var playingIndex = -1

        fun paint() {
            rows.forEachIndexed { index, (icon, marker, row) ->
                val on = index == playingIndex
                icon.text = if (on) "\u23F8" else "\u25B6"
                icon.setTextColor(if (on) accent else palette.muted)
                marker.visibility = if (on) View.VISIBLE else View.INVISIBLE
                row.setBackgroundColor(if (on) palette.highlight else android.graphics.Color.TRANSPARENT)
            }
        }

        items.forEachIndexed { index, (label, uri) ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(14), dp(10), dp(14))
                isClickable = true
                isFocusable = true
            }
            val icon = TextView(this).apply {
                text = "\u25B6"
                textSize = 18f
                setPadding(0, 0, dp(14), 0)
            }
            val labelView = TextView(this).apply {
                text = label
                textSize = 16f
                setTextColor(palette.text)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val marker = TextView(this).apply {
                text = "\uD83D\uDD0A"
                textSize = 16f
                visibility = View.INVISIBLE
                contentDescription = getString(R.string.settings_sound_playing)
                setPadding(dp(10), 0, 0, 0)
            }
            row.addView(icon)
            row.addView(labelView)
            row.addView(marker)
            row.setOnClickListener {
                if (playingIndex == index) {
                    stopPreview()
                    playingIndex = -1
                    paint()
                } else {
                    playPreviewUri(uri)
                    playingIndex = index
                    paint()
                }
            }
            rows.add(Triple(icon, marker, row))
            column.addView(row)
        }

        previewStateListener = { playing ->
            if (!playing) {
                playingIndex = -1
                paint()
            }
        }

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.settings_sound_preview)
            .setView(android.widget.ScrollView(this).apply { addView(column) })
            .setNegativeButton(R.string.close, null)
            .create()
        dialog.setOnDismissListener { previewStateListener = null; stopPreview() }
        dialog.show()
        tintDialog(dialog)
    }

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
    private var previewStateListener: ((Boolean) -> Unit)? = null

    private fun stopPreview() {
        previewStateListener?.invoke(false)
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
            previewStateListener?.invoke(true)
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


    /** الجدولة الدقيقة: النظام بيقول نقدر نجدد تنبيهات مضبوطة ولا لأ. */
    private fun exactAlarmAllowed(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return true
        val am = getSystemService(android.app.AlarmManager::class.java) ?: return false
        return am.canScheduleExactAlarms()
    }

    private fun openExactAlarmSettings() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return
        try {
            startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(android.net.Uri.parse("package:" + packageName)))
        } catch (e: Exception) {
            openAppSettings()
        }
    }

    private fun ignoringBattery(): Boolean {
        val pm = getSystemService(android.os.PowerManager::class.java) ?: return false
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    @android.annotation.SuppressLint("BatteryLife")
    private fun openBatterySettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData(android.net.Uri.parse("package:" + packageName)))
        } catch (e: Exception) {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e2: Exception) {
                openAppSettings()
            }
        }
    }

    private fun openAppSettings() {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.parse("package:" + packageName)))
        } catch (e: Exception) {
            // لا إعدادات نظام متاحة
        }
    }

    /** عيّنة ٥ ثواني من صوت الأذان المختار. */
    private fun playAdhanSample() {
        // بند ٩ (مراجعة ٣١ ديسمبر): الزرار كان بيعمل مشغّل خاص بيه في الواجهة، فكان
        // بيقول «شغال» والمسار الحقيقي (ريسيفر → خدمة → قناة) ممكن يكون مقفول.
        // دلوقتي بيرمي نفس الـbroadcast اللي المنبّه بيرميه.
        val player = adhanSample
        if (player != null && player.isPlaying) {
            player.stop(); player.release(); adhanSample = null
            runCatching {
                stopService(android.content.Intent(this, com.gprayer.app.notify.AdhanService::class.java))
            }
            return
        }
        val next = com.gprayer.app.core.Prayer.five.first()
        val intent = android.content.Intent(this, com.gprayer.app.notify.PrayerAlarmReceiver::class.java).apply {
            action = com.gprayer.app.notify.PrayerAlarmScheduler.ACTION_PRAYER_ALARM
            putExtra(com.gprayer.app.notify.PrayerAlarmScheduler.EXTRA_PRAYER, next.key)
            putExtra(com.gprayer.app.notify.PrayerAlarmScheduler.EXTRA_TIME, System.currentTimeMillis())
        }
        sendBroadcast(intent)
        toast(getString(R.string.settings_try_adhan))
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
            else Fonts.regular(this)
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
                // بند ٤٢: تغيير الثيم كان بيرجّع المستخدم لصفحة الضبط الرئيسية. الشاشة
                // بتتعاد بنفس القسم اللي هو فيه.
                startActivity(
                    Intent(this, SettingsActivity::class.java)
                        .putExtra(EXTRA_SECTION, intent.getIntExtra(EXTRA_SECTION, section))
                )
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
                        // بند ١٨: الاستعادة كانت بترجّع الإعدادات وتسيب التذكيرات على جدولها
                        // القديم — الأذكار والجمعة والورد والمناسبات ماكانوش بيتعاد جدولتهم.
                        com.gprayer.app.notify.ReminderScheduler.reschedule(this)
                        com.gprayer.app.core.AdhkarReminder.schedule(this)
                        com.gprayer.app.notify.OccasionScheduler.reschedule(this)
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
        com.gprayer.app.core.LocaleHelper.OFFERED.firstOrNull { it.first == Prefs.language }?.second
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

    /** بند د: رقم النسخة بيتعرض بأرقام الواجهة (٣.٠.٠ في العربية، 3.0.0 في الإنجليزية). */
    private fun versionName(): String = com.gprayer.app.core.Digits.of(try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0"
    } catch (e: Exception) {
        "1.0.0"
    })

    /** The full feature list, shipped as text so it can be long without XML escaping games. */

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
