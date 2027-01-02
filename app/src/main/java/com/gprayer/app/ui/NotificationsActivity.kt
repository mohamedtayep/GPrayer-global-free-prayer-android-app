package com.gprayer.app.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.TimesRepository
import java.time.Duration
import java.time.ZonedDateTime

/**
 * صفحة الإشعارات الجديدة — من الأول، مش ترقيع للنظام القديم (قرار محمد، ٢ يناير).
 *
 * تلات أقسام بس، وكل صف فيها موجود في القايمة اللي طلبها بالحرف:
 * ١) تنبيهات صوتية وإشعارات: صوت الأذان · التنبيه قبل الأذان ٥/١٠/١٥ · عدّاد للصلاة الجاية.
 * ٢) إشعارات أخرى: أحد عشر مفتاحًا للمناسبات والختمة والورد.
 * ٣) أذونات النظام: تخطي عدم الإزعاج · استثناء البطارية — كل واحد بيفتح شاشة النظام
 *    الصح وبيقول متاح ولا لأ.
 *
 * مفيش أي صف زيادة: «دول فقط وبس وكفايه».
 */
class NotificationsActivity : BaseActivity(), BottomNav.Tabbed {

    override val showsBackArrow: Boolean = true
    override val tab = BottomNav.SETTINGS

    /** مفاتيح القسم التاني — نفس الترتيب اللي طلبه. */
    private val otherRows = listOf(
        "friday" to R.string.notif_row_friday,
        "white_days" to R.string.notif_row_white_days,
        "mon_thu" to R.string.notif_row_mon_thu,
        "ramadan" to R.string.notif_row_ramadan,
        "qadr" to R.string.notif_row_qadr,
        "eid_fitr" to R.string.notif_row_eid_fitr,
        "eid_adha" to R.string.notif_row_eid_adha,
        "arafah" to R.string.notif_row_arafah,
        "ten_days" to R.string.notif_row_ten_days,
        "hijri_new_year" to R.string.notif_row_hijri_new_year,
        "khatma_ward" to R.string.notif_row_khatma_ward,
        // أضافه محمد (٢ يناير): إشعار أذكار ما بعد الصلاة — كان شغال في النظام القديم
        // وماكانش في القايمة، فمكانه هنا.
        "post_prayer_adhkar" to R.string.notif_row_post_prayer_adhkar
    )

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(8f), dp(18f), dp(28f))
        }
        scroll.addView(container)
        setContentView(scroll)
        build()
    }

    private fun build() {
        container.removeAllViews()
        container.addView(TextView(this).apply {
            text = getString(R.string.notif_page_title)
            textSize = 24f
            typeface = Fonts.display(this@NotificationsActivity)
            setTextColor(palette.text)
            gravity = Gravity.CENTER
            setPadding(0, dp(8f), 0, dp(4f))
        })

        // ---- ١) تنبيهات صوتية وإشعارات ----
        section(R.string.notif_sec_sound)
        val soundCard = card()
        soundCard.addView(row(
            getString(R.string.notif_row_adhan_sound),
            adhanSoundLabel()
        ) { pickAdhanSound() })
        soundCard.addView(row(
            getString(R.string.notif_row_pre_lead),
            minutesLabel(Prefs.preAlertMinutes)
        ) { pickPreLead() })
        soundCard.addView(row(
            getString(R.string.notif_row_countdown),
            countdownLabel()
        ) { })
        container.addView(soundCard)

        // ---- ٢) إشعارات أخرى ----
        section(R.string.notif_sec_other)
        val otherCard = card()
        otherRows.forEachIndexed { index, (key, label) ->
            // «أذكار ما بعد الصلاة» ليها مفتاحها القديم الشغال — بنوصّل الجديد بيه بدل
            // ما يبقى فيه إعدادين لنفس الحاجة.
            val on = if (key == "post_prayer_adhkar") Prefs.adhkarAfterPrayer else Prefs.reminderOn(key)
            otherCard.addView(switchRow(getString(label), on, { value ->
                if (key == "post_prayer_adhkar") {
                    Prefs.adhkarAfterPrayer = value
                    runCatching {
                        if (value) com.gprayer.app.core.AdhkarReminder.schedule(this)
                        else com.gprayer.app.core.AdhkarReminder.cancel(this)
                    }
                } else {
                    Prefs.setReminderOn(key, value)
                }
                build()
            }))
            if (index < otherRows.size - 1) otherCard.addView(divider())
        }
        container.addView(otherCard)

        // ---- ٣) أذونات النظام ----
        section(R.string.notif_sec_permissions)
        val permCard = card()
        permCard.addView(row(
            getString(R.string.notif_row_dnd),
            if (dndAllowed()) getString(R.string.notif_granted) else getString(R.string.notif_not_granted)
        ) { openDnd() })
        permCard.addView(divider())
        permCard.addView(row(
            getString(R.string.notif_row_battery),
            if (batteryExempt()) getString(R.string.notif_granted) else getString(R.string.notif_not_granted)
        ) { openBattery() })
        container.addView(permCard)
    }

    // ---- rows and cards -----------------------------------------------------

    private fun section(titleRes: Int) {
        container.addView(TextView(this).apply {
            text = getString(titleRes)
            textSize = 12.5f
            typeface = Fonts.bold(this@NotificationsActivity)
            setTextColor(palette.muted)
            setPadding(dp(4f), dp(18f), dp(4f), dp(8f))
        })
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = Ui.rounded(this@NotificationsActivity, palette.card, 16f, palette.stroke)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    private fun divider(): android.view.View = android.view.View(this).apply {
        setBackgroundColor(palette.divider)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(1f))
        ).apply { marginStart = dp(14f); marginEnd = dp(14f) }
    }

    private fun row(label: String, value: String, onTap: () -> Unit): LinearLayout {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(15f), dp(14f), dp(15f))
            isClickable = true
            isFocusable = true
            setOnClickListener { onTap() }
        }
        line.addView(TextView(this).apply {
            text = label
            textSize = 14.5f
            typeface = Fonts.regular(this@NotificationsActivity)
            setTextColor(palette.text)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        line.addView(TextView(this).apply {
            text = value
            textSize = 13f
            typeface = Fonts.regular(this@NotificationsActivity)
            setTextColor(palette.gold)
            setPadding(dp(8f), 0, 0, 0)
        })
        return line
    }

    /** صف بمفتاح: الاسم على اليمين، والمفتاح على الشمال. */
    private fun switchRow(label: String, on: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(13f), dp(14f), dp(13f))
            isClickable = true
            isFocusable = true
            setOnClickListener { onChange(!on) }
        }
        line.addView(TextView(this).apply {
            text = label
            textSize = 14.5f
            typeface = Fonts.regular(this@NotificationsActivity)
            setTextColor(palette.text)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        val track = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (on) Gravity.END else Gravity.START
            setPadding(dp(3f), dp(3f), dp(3f), dp(3f))
            background = Ui.rounded(
                this@NotificationsActivity,
                if (on) palette.gold else palette.divider,
                14f
            )
        }
        track.addView(android.view.View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(if (on) 0xFFFFFFFF.toInt() else palette.muted)
            }
        }, LinearLayout.LayoutParams(dp(18f), dp(18f)))
        line.addView(track, LinearLayout.LayoutParams(dp(44f), dp(24f)))
        return line
    }

    // ---- section 1 ----------------------------------------------------------

    private fun adhanSoundLabel(): String = when (val sound = Prefs.adhanSound) {
        is com.gprayer.app.core.AdhanSound.Bundled ->
            if (sound.id == 2) getString(R.string.notif_adhan_short) else getString(R.string.notif_adhan_full)
        is com.gprayer.app.core.AdhanSound.DeviceFile -> getString(R.string.adhan_sound_device)
        else -> getString(R.string.adhan_sound_device)
    }

    /** التلاتة اللي طلبها: كامل إسلام صبحي · قصير إسلام صبحي · ملف من التليفون. */
    private fun pickAdhanSound() {
        val options = listOf(
            com.gprayer.app.core.AdhanSound.Bundled(1) to getString(R.string.notif_adhan_full),
            com.gprayer.app.core.AdhanSound.Bundled(2) to getString(R.string.notif_adhan_short),
            com.gprayer.app.core.AdhanSound.DeviceFile("") to getString(R.string.adhan_sound_device)
        )
        val labels = options.map { it.second }.toTypedArray()
        val index = when (val sound = Prefs.adhanSound) {
            is com.gprayer.app.core.AdhanSound.Bundled -> if (sound.id == 2) 1 else 0
            is com.gprayer.app.core.AdhanSound.DeviceFile -> 2
            else -> 0
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.notif_row_adhan_sound)
            .setSingleChoiceItems(labels, index) { dialog, which ->
                val picked = options[which].first
                if (picked is com.gprayer.app.core.AdhanSound.DeviceFile) {
                    pickDeviceFile()
                } else {
                    Prefs.adhanSound = picked
                }
                dialog.dismiss()
                build()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    /** ملف صوت من التليفون — نفس مسار اختيار الملف اللي التطبيق بيستخدمه. */
    private fun pickDeviceFile() {
        runCatching {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
            }
            startActivityForResult(intent, REQ_PICK_AUDIO)
        }
    }

    private fun minutesLabel(minutes: Int): String =
        Digits.of(minutes.toString()) + " " + getString(R.string.unit_minute_short)

    private fun pickPreLead() {
        val options = Prefs.PRE_ALERT_OPTIONS.toList()
        val labels = options.map { minutesLabel(it) }.toTypedArray()
        val index = options.indexOf(Prefs.preAlertMinutes).coerceAtLeast(0)
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.notif_row_pre_lead)
            .setSingleChoiceItems(labels, index) { dialog, which ->
                Prefs.preAlertMinutes = options[which]
                dialog.dismiss()
                build()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    /** عدّاد للصلاة الجاية — من نفس مواقيت الرئيسية. */
    private fun countdownLabel(): String = runCatching {
        val now = ZonedDateTime.now(Prefs.zone())
        val day = TimesRepository.day(now.toLocalDate())
        var next: Pair<Prayer, ZonedDateTime>? = null
        for (prayer in Prayer.five) {
            val at = day.atOrNull(prayer) ?: continue
            if (at.isAfter(now)) { next = prayer to at; break }
        }
        // بعد آخر صلاة النهارده: العدّ يكمّل لبكرة الفجر بدل «الوقت خلص».
        val picked = next ?: run {
            val tomorrow = TimesRepository.day(now.toLocalDate().plusDays(1))
            val fajr = tomorrow.atOrNull(Prayer.FAJR) ?: return@runCatching getString(R.string.notif_countdown_soon)
            Prayer.FAJR to fajr
        }
        val (prayer, at) = picked
        val minutes = Duration.between(now, at).toMinutes().coerceAtLeast(0)
        getString(
            R.string.notif_countdown_value,
            getString(prayer.labelRes),
            Digits.of((minutes / 60).toString()),
            Digits.of((minutes % 60).toString())
        )
    }.getOrDefault(getString(R.string.notif_countdown_soon))

    // ---- section 3 ----------------------------------------------------------

    private fun dndAllowed(): Boolean = runCatching {
        val manager = getSystemService(android.app.NotificationManager::class.java)
        manager?.isNotificationPolicyAccessGranted == true
    }.getOrDefault(false)

    private fun openDnd() {
        runCatching {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
    }

    private fun batteryExempt(): Boolean = runCatching {
        val power = getSystemService(android.os.PowerManager::class.java)
        power?.isIgnoringBatteryOptimizations(packageName) == true
    }.getOrDefault(false)

    private fun openBattery() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                        .setData(android.net.Uri.parse("package:$packageName"))
                )
            } else {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::container.isInitialized) build()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_AUDIO || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Prefs.adhanSound = com.gprayer.app.core.AdhanSound.DeviceFile(uri.toString())
        build()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQ_PICK_AUDIO = 21
    }
}
