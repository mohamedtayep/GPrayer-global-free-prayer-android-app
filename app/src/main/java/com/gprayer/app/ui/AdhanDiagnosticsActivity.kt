package com.gprayer.app.ui

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Formats
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.Readiness
import com.gprayer.app.core.RecentLog
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import java.time.Duration
import java.time.ZonedDateTime

/**
 * «ليه الأذان مش رنّ؟» — شاشة واحدة تجيب على السؤال ده بدل التخمين.
 *
 * بلاغ محمد (٣١ ديسمبر): «الصوت شغال بس مش بيأذن في وقته». الصوت نفسه سليم، فالمشكلة
 * في حاجة من سبع: إذن الإشعارات، المنبهات الدقيقة، استثناء البطارية، التشغيل التلقائي
 * (شاومي/MIUI)، تجاوز عدم الإزعاج، صوت المنبّه، أو قناة الأذان نفسها. الشاشة بتعرض
 * السبع بحالتهم، وبتفتح شاشة النظام الصح لكل واحدة، وبتقول الأذان الجاي إمتى.
 */
class AdhanDiagnosticsActivity : BaseActivity() {

    override val showsBackArrow: Boolean = true

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), dp(88f))
        }
        scroll.addView(container)
        setContentView(scroll)
        build()
    }

    override fun onResume() {
        super.onResume()
        // رجع من إعدادات النظام؟ نعيد تسليح كل المنبهات ونثبّت وقت التسليح.
        runCatching { PrayerAlarmScheduler.reschedule(this) }
        if (::container.isInitialized) build()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun build() {
        container.removeAllViews()
        container.addView(TextView(this).apply {
            text = getString(R.string.adhan_why_title)
            textSize = 22f
            setTextColor(palette.text)
            typeface = Fonts.display(this@AdhanDiagnosticsActivity)
        })
        container.addView(TextView(this).apply {
            text = getString(R.string.adhan_why_sub)
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(0, dp(6f), 0, dp(14f))
            Fonts.body(this, this@AdhanDiagnosticsActivity)
        })

        // ---- الأذان الجاي ووقته: أول حاجة المستخدم عايز يعرفها
        val now = ZonedDateTime.now(Prefs.zone())
        val next = TimesRepository.next(now)
        val today = TimesRepository.day(now.toLocalDate())
        val at = today.atOrNull(next.prayer)
        val card = card()
        card.addView(TextView(this).apply {
            text = getString(R.string.adhan_why_next, getString(next.prayer.labelRes))
            textSize = 15f
            setTextColor(palette.gold)
            Fonts.body(this, this@AdhanDiagnosticsActivity, isBold = true)
        })
        card.addView(TextView(this).apply {
            text = if (at != null) Formats.time(at, this@AdhanDiagnosticsActivity) else getString(R.string.time_unavailable)
            textSize = 28f
            setTextColor(palette.text)
            typeface = Fonts.display(this@AdhanDiagnosticsActivity)
        })
        card.addView(TextView(this).apply {
            val remaining = next.remainingAt(now)
            val minutes = remaining.toMinutes().coerceAtLeast(0)
            text = getString(
                R.string.adhan_why_remaining,
                Digits.of(String.format(java.util.Locale.US, "%d:%02d", minutes / 60, minutes % 60))
            )
            textSize = 13f
            setTextColor(palette.muted)
            Fonts.body(this, this@AdhanDiagnosticsActivity)
        })
        container.addView(card)

        // ---- الفحوصات السبعة
        val checks = card()
        val notifications = Readiness.notificationsOk(this)
        val exact = Readiness.exactAlarmsOk(this)
        val dnd = NotificationHelper.canBypassDnd(this)
        val sound = Readiness.alarmSound(this)
        val channelOn = channelEnabled()
        val miui = com.gprayer.app.core.Readiness.isAggressivePowerManager()

        checkRow(checks, R.string.readiness_notifications, notifications,
            getString(if (notifications) R.string.adhan_why_ok else R.string.adhan_why_missing)) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                )
            }
        }
        checkRow(checks, R.string.readiness_exact, exact,
            getString(if (exact) R.string.adhan_why_ok else R.string.adhan_why_missing)) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                        .setData(Uri.parse("package:$packageName"))
                )
            }
        }
        // بلاغ محمد (٣١ ديسمبر): «مستثني» والتطبيق بيقول محتاج تدخّل — إعداد أندرويد
        // القياسي مابيقراش استثناء شاومي، فبنقول «غير معروف» بدل تحذير كدّاب.
        when (Readiness.batteryState(this)) {
            Readiness.BatteryState.OK -> checkRow(checks, R.string.readiness_battery, true, getString(R.string.adhan_why_ok)) {
                runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }
            Readiness.BatteryState.UNKNOWN_MIUI -> checkRow(checks, R.string.readiness_battery, true, getString(R.string.adhan_why_unknown_miui)) {
                runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }
            Readiness.BatteryState.RESTRICTED -> checkRow(checks, R.string.readiness_battery, false, getString(R.string.adhan_why_missing)) {
                runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }
        }
        if (miui) {
            // شاومي بتقتل التطبيق من نفسها لو «التشغيل التلقائي» مقفول — مش علاقة بالبطارية.
            checkRow(checks, R.string.adhan_why_autostart, false, getString(R.string.adhan_why_autostart_hint)) {
                openMiuiAutostart()
            }
        }
        // قرار محمد (١ يناير): شرح عدم الإزعاج هنا بس، من غير طلب صلاحية policy access.
        checkRow(checks, R.string.readiness_dnd, dnd,
            getString(if (dnd) R.string.adhan_why_ok else R.string.adhan_why_dnd_hint)) {
            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        }
        checkRow(checks, R.string.readiness_volume, sound.audible,
            getString(R.string.adhan_why_volume_value, Digits.of(sound.level), Digits.of(sound.max))) {
            runCatching { startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }
        }
        checkRow(checks, R.string.adhan_why_channel, channelOn,
            getString(if (channelOn) R.string.adhan_why_ok else R.string.adhan_why_missing)) {
            openChannel()
        }
        container.addView(checks)

        // ---- آخر أذانات: هل الأذان رنّ فعلاً في معاده؟
        val logCard = card()
        logCard.addView(TextView(this).apply {
            text = getString(R.string.adhan_why_log_title)
            textSize = 13.5f
            setTextColor(palette.gold)
            Fonts.body(this, this@AdhanDiagnosticsActivity, isBold = true)
        })
        val alarms = RecentLog.all(this).filter { it.kind == RecentLog.KIND_ALARM }.take(6)
        if (alarms.isEmpty()) {
            logCard.addView(TextView(this).apply {
                text = getString(R.string.adhan_why_log_empty)
                textSize = 12.5f
                setTextColor(palette.muted)
                setPadding(0, dp(8f), 0, 0)
                Fonts.body(this, this@AdhanDiagnosticsActivity)
            })
        } else {
            alarms.forEach { entry ->
                logCard.addView(TextView(this).apply {
                    text = entry.title + " · " + entry.subtitle
                    textSize = 12.5f
                    setTextColor(palette.text)
                    setPadding(0, dp(6f), 0, 0)
                    Fonts.body(this, this@AdhanDiagnosticsActivity)
                })
            }
        }
        container.addView(logCard)

        // ---- تصدير السجل (نفس ملف الجاهزية) — عشان محمد يبعته لو لسه مش راضي يرنّ
        container.addView(actionButton(getString(R.string.readiness_export)) {
            runCatching {
                val file = Readiness.exportLog(this@AdhanDiagnosticsActivity)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, androidx.core.content.FileProvider.getUriForFile(
                        this@AdhanDiagnosticsActivity, "$packageName.files", file
                    ))
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(send, getString(R.string.readiness_export)))
            }.onFailure {
                Toast.makeText(this@AdhanDiagnosticsActivity, R.string.adhan_why_export_failed, Toast.LENGTH_SHORT).show()
            }
        })

        container.addView(TextView(this).apply {
            text = getString(R.string.adhan_why_alarms_scheduled, Digits.of(PrayerAlarmScheduler.plannedCount(this@AdhanDiagnosticsActivity).toString()))
            textSize = 12f
            setTextColor(palette.muted)
            setPadding(0, dp(12f), 0, 0)
            Fonts.body(this, this@AdhanDiagnosticsActivity)
        })
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(18f).toFloat()
            setColor(palette.card)
            setStroke(Math.max(1, dp(1f)), palette.stroke)
        }
        setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12f) }
    }

    private fun checkRow(
        parent: LinearLayout,
        labelRes: Int,
        ok: Boolean,
        value: String,
        onTap: () -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(9f), 0, dp(9f))
            isClickable = true
            setOnClickListener { onTap() }
        }
        row.addView(TextView(this).apply {
            text = if (ok) "\u2705" else "\u26A0\uFE0F"
            textSize = 15f
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10f) })
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(TextView(this).apply {
            text = getString(labelRes)
            textSize = 14f
            setTextColor(palette.text)
            Fonts.body(this, this@AdhanDiagnosticsActivity)
        })
        labels.addView(TextView(this).apply {
            text = value
            textSize = 12f
            setTextColor(if (ok) palette.muted else palette.gold)
            Fonts.body(this, this@AdhanDiagnosticsActivity)
        })
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            text = "\u2039"
            textSize = 16f
            setTextColor(palette.muted)
        })
        parent.addView(row)
        parent.addView(View(this).apply { setBackgroundColor(palette.divider) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))))
    }

    private fun actionButton(label: String, onTap: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(palette.card)
        setPadding(0, dp(14f), 0, dp(14f))
        background = GradientDrawable().apply {
            cornerRadius = dp(14f).toFloat()
            setColor(palette.gold)
        }
        isClickable = true
        setOnClickListener { onTap() }
        Fonts.body(this, this@AdhanDiagnosticsActivity, isBold = true)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4f) }
    }

    /** هل قناة الأذان نفسها مفتوحة؟ القناة لو اتقفلت، الإشعار مش بيسمع حتى لو الإذن ممنوح. */
    private fun channelEnabled(): Boolean = runCatching {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = manager.getNotificationChannel(NotificationHelper.alertChannelId(Prefs.adhanSound))
        channel != null && channel.importance != NotificationManager.IMPORTANCE_NONE
    }.getOrDefault(false)

    private fun openChannel() {
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val id = NotificationHelper.alertChannelId(Prefs.adhanSound)
            val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, id)
            startActivity(intent)
        }
    }

    private fun isMiui(): Boolean {
        val maker = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        return maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco")
    }

    /** شاشة «التشغيل التلقائي» في MIUI، ولو مش موجودة نروح لصفحة التطبيق في النظام. */
    private fun openMiuiAutostart() {
        val intents = listOf(
            Intent().setComponent(
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
            ),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:$packageName"))
        )
        for (intent in intents) {
            val ok = runCatching { startActivity(intent) }.isSuccess
            if (ok) return
        }
        Toast.makeText(this, R.string.adhan_why_autostart_hint, Toast.LENGTH_LONG).show()
    }
}
