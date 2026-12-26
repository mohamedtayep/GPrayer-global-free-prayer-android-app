package com.gprayer.app.ui

import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.AdhanService
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.ReminderScheduler
import java.time.ZonedDateTime

/**
 * Everything that keeps the adhan and the reminders firing: the three permissions
 * each phone needs, a test button, and the list of alarms actually scheduled.
 */
class AlarmsActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.SETTINGS


    private lateinit var palette: Palette
    private lateinit var content: LinearLayout
    private var testPrayer: Prayer = Prayer.FAJR

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        scroll.setBackgroundColor(palette.bg)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(18f), dp(14f), dp(18f), dp(28f))
        scroll.addView(content)
        setContentView(scroll)
        build()
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        content.removeAllViews()
        content.addView(title(getString(R.string.alarms_title)))

        // SPEC: the adhan readiness check needs a way in. It is a diagnostic, so it belongs on
        // the alerts screen next to the other checks, not among the settings.
        content.addView(
            button(getString(R.string.alarms_readiness)) {
                startActivity(android.content.Intent(this, AdhanReadinessActivity::class.java))
            }
        )

        content.addView(sectionLabel(getString(R.string.alarms_perms_title)))

        val notificationsOn = NotificationHelper.canNotify(this)
        content.addView(
            permissionRow(
                getString(R.string.alarms_perm_notifications),
                getString(R.string.alarms_perm_notifications_why),
                notificationsOn
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    open(Uri.parse("package:$packageName"), Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                }
            }
        )

        val exactOn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
        } else true
        content.addView(
            permissionRow(
                getString(R.string.alarms_perm_exact),
                getString(R.string.alarms_perm_exact_why),
                exactOn
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    open(Uri.parse("package:$packageName"), Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                }
            }
        )

        val powerManager = getSystemService(POWER_SERVICE) as android.os.PowerManager
        val ignoringBattery = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            powerManager.isIgnoringBatteryOptimizations(packageName)
        } else true
        content.addView(
            permissionRow(
                getString(R.string.alarms_perm_battery),
                getString(R.string.alarms_perm_battery_why),
                ignoringBattery
            ) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    try {
                        open(Uri.parse("package:$packageName"), Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    } catch (e: Exception) {
                        open(null, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                    }
                }
            }
        )

        content.addView(sectionLabel(getString(R.string.alarms_test_title)))
        content.addView(
            body(
                getString(R.string.alarms_test_body, getString(testPrayer.labelRes))
            )
        )
        content.addView(
            button(getString(R.string.alarms_test_button)) {
                AdhanService.start(this, testPrayer, System.currentTimeMillis())
            }
        )

        content.addView(sectionLabel(getString(R.string.alarms_upcoming_title)))
        val now = ZonedDateTime.now(Prefs.zone())
        var shown = 0
        for (day in 0 until 3) {
            if (shown >= 8) break
            val date = now.toLocalDate().plusDays(day.toLong())
            val times = try {
                TimesRepository.day(date)
            } catch (e: Exception) {
                null
            } ?: continue
            for (prayer in Prayer.five) {
                if (shown >= 8) break
                if (!Prefs.notifyFor(prayer)) continue
                val at = times.at(prayer)
                if (!at.isAfter(now)) continue
                content.addView(alarmRow(prayer, at))
                shown++
            }
        }
        // كل التنبيهات، مش ٤ بس — الشاشة دي هي المكان الوحيد اللي المستخدم بيتحكم منه فيهم.
        for ((kind, at) in ReminderScheduler.upcoming(this)) {
            content.addView(reminderRow(kind, at))
        }
        if (shown == 0 && !Prefs.notificationsEnabled) {
            content.addView(body(getString(R.string.alarms_upcoming_none)))
        }
    }

    private fun alarmRow(prayer: Prayer, at: ZonedDateTime): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(9f), 0, dp(9f))

        val name = TextView(this)
        name.text = getString(prayer.labelRes)
        name.textSize = 15f
        name.setTextColor(palette.text)
        Fonts.body(name, this)
        name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(name)

        val time = TextView(this)
        time.text = Formats.time(at, this)
        time.textSize = 14f
        time.setTextColor(palette.gold)
        Fonts.body(time, this, true)
        row.addView(time)
        return row

    }

    private fun reminderRow(kind: Int, at: ZonedDateTime): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(9f), 0, dp(9f))

        val name = TextView(this)
        name.text = getString(
            when (kind) {
                ReminderScheduler.MORNING -> R.string.reminder_morning_title
                ReminderScheduler.EVENING -> R.string.reminder_evening_title
                ReminderScheduler.FRIDAY -> R.string.reminder_friday_title
                ReminderScheduler.FAST_MONDAY -> R.string.reminder_fast_monday_title
                ReminderScheduler.FAST_THURSDAY -> R.string.reminder_fast_thursday_title
                ReminderScheduler.WARD -> R.string.wird_reminder_title
                ReminderScheduler.WHITE_EVE -> R.string.reminder_white_eve_title
                ReminderScheduler.WHITE_DAY -> R.string.reminder_white_day_title
                else -> R.string.reminder_prayed_title
            }
        )
        name.textSize = 15f
        name.setTextColor(palette.muted)
        Fonts.body(name, this)
        name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        row.addView(name)

        val time = TextView(this)
        time.text = Formats.time(at, this)
        time.textSize = 14f
        time.setTextColor(palette.gold)
        Fonts.body(time, this, true)
        // الوقت في يد المستخدم: ضغطة تفتح منتقي الساعة، والاختيار يتجدول فورًا.
        time.setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
        time.setOnClickListener {
            val shown = Prefs.reminderTime(kind, ReminderScheduler.defaultHour(kind))
            android.app.TimePickerDialog(
                this,
                { _, hour, minute ->
                    Prefs.setReminderTime(kind, hour, minute)
                    ReminderScheduler.reschedule(this)
                    build()
                },
                shown.first,
                shown.second,
                true
            ).show()
        }
        row.addView(time)

        val toggle = com.gprayer.app.ui.views.LampSwitchView(this)
        toggle.isChecked = Prefs.reminderOn(kind, ReminderScheduler.defaultEnabled(kind))
        toggle.onToggle = { value ->
            Prefs.setReminderOn(kind, value)
            ReminderScheduler.reschedule(this)
            build()
        }
        row.addView(toggle)
        return row
    }

    private fun permissionRow(title: String, why: String, granted: Boolean, fix: () -> Unit): View {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundResource(R.drawable.card_bg)
        box.setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(10f)
        box.layoutParams = lp

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL

        val mark = TextView(this)
        mark.text = if (granted) "✓" else "✕"
        mark.textSize = 17f
        mark.setTextColor(if (granted) palette.gold else palette.muted)
        mark.setPaddingRelative(0, 0, dp(8f), 0)
        head.addView(mark)

        val name = TextView(this)
        name.text = " " + title
        name.textSize = 15f
        name.setTextColor(palette.text)
        Fonts.body(name, this, true)
        name.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        head.addView(name)
        box.addView(head)

        val note = TextView(this)
        note.text = why
        note.textSize = 12f
        note.setTextColor(palette.muted)
        note.setPadding(0, dp(4f), 0, dp(8f))
        Fonts.body(note, this)
        box.addView(note)

        if (!granted) box.addView(button(getString(R.string.alarms_open_settings)) { fix() })
        return box
    }

    private fun open(uri: Uri?, action: String) {
        try {
            val intent = Intent(action)
            if (uri != null) intent.data = uri
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (ignored: Exception) {
            }
        }
    }

    private fun title(text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 24f
        tv.setTextColor(palette.gold)
        tv.setPadding(0, dp(6f), 0, dp(14f))
        Fonts.headline(tv, this)
        return tv
    }

    private fun sectionLabel(text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 12f
        tv.setTextColor(palette.muted)
        tv.setPadding(0, dp(14f), 0, dp(8f))
        Fonts.body(tv, this, true)
        return tv
    }

    private fun body(text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 13f
        tv.setTextColor(palette.muted)
        tv.setLineSpacing(dp(4f).toFloat(), 1.3f)
        tv.setPadding(0, 0, 0, dp(10f))
        Fonts.body(tv, this)
        return tv
    }

    private fun button(text: String, action: () -> Unit): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 13.5f
        tv.gravity = Gravity.CENTER
        tv.setTextColor(palette.gold)
        tv.setBackgroundResource(R.drawable.chip_bg)
        tv.setPadding(dp(14f), dp(9f), dp(14f), dp(9f))
        Fonts.body(tv, this, true)
        tv.setOnClickListener { action() }
        return tv
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
