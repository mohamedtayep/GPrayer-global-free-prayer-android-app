package com.gprayer.app.core

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * SPEC: day 2 — the readiness screen. Four checks decide whether the adhan can actually be
 * heard: notifications, exact alarms, battery optimisation and Do Not Disturb access. The
 * same object writes the on-device log the user can export, so a missed adhan can be
 * reported without any analytics or network call.
 */
object Readiness {

    enum class Check { NOTIFICATIONS, EXACT_ALARMS, BATTERY, DND }

    data class Item(val check: Check, val ok: Boolean)

    /** SPEC: day 2 — the alarm stream is what the adhan plays on; zero means guaranteed silence. */
    data class AlarmSound(val level: Int, val max: Int, val silentMode: Boolean) {
        val audible: Boolean get() = level > 0 && !silentMode
    }

    fun items(context: Context): List<Item> = listOf(
        Item(Check.NOTIFICATIONS, notificationsOk(context)),
        Item(Check.EXACT_ALARMS, exactAlarmsOk(context)),
        Item(Check.BATTERY, batteryOk(context)),
        Item(Check.DND, NotificationHelper.canBypassDnd(context))
    )

    fun notificationsOk(context: Context): Boolean = NotificationHelper.canNotify(context)

    fun exactAlarmsOk(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return manager.canScheduleExactAlarms()
    }

    fun batteryOk(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    /** شاومي/ريدمي/بوكو: عندهم شاشة بطارية خاصة بيهم، وإعداد أندرويد القياسي بيقول «مقيد» حتى لو المستخدم مستثنى عندهم. */
    fun isMiui(): Boolean {
        val maker = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        return maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco")
    }

    /**
     * هواوي/هونر (EMUI): نفس الفئة — مدير بطارية بيقفل التطبيق في الخلفية وبيأخر أو بيلغي
     * منبّهات setExactAndAllowWhileIdle. بلاغ محمد (١ يناير): تليفونه هواوي، والتطبيق كان
     * بيتكلم عن شاومي بس.
     */
    fun isHuawei(): Boolean {
        val maker = (Build.MANUFACTURER + " " + Build.BRAND + " " + Build.MODEL).lowercase()
        return maker.contains("huawei") || maker.contains("honor")
    }

    /** جهاز بمدير بطارية عدواني (شاومي أو هواوي): الحالة مش موثوقة، وبنشرح الخطوات. */
    fun isAggressivePowerManager(): Boolean = isMiui() || isHuawei()

    /**
     * بلاغ محمد (٣١ ديسمبر): «مستثني» والتطبيق بيقول «محتاج تدخّل». إعداد أندرويد القياسي
     * مابيقراش استثناء شاومي، فالحالة على MIUI بقت **غير معروفة** مش تحذير — بنعرض
     * إيه اللي مطلوب عمله بدل ما نقول للمستخدم إنه مقفول وهو مش مقفول.
     */
    enum class BatteryState { OK, UNKNOWN_MIUI, RESTRICTED }

    fun batteryState(context: Context): BatteryState = when {
        batteryOk(context) -> BatteryState.OK
        isAggressivePowerManager() -> BatteryState.UNKNOWN_MIUI
        else -> BatteryState.RESTRICTED
    }

    /** SPEC: day 2 — warn when the alarm stream is at zero or the phone is on silent. */
    fun alarmSound(context: Context): AlarmSound {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return AlarmSound(1, 1, false)
        val level = try {
            audio.getStreamVolume(AudioManager.STREAM_ALARM)
        } catch (e: Exception) {
            1
        }
        val max = try {
            audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        } catch (e: Exception) {
            1
        }
        val silent = try {
            audio.ringerMode == AudioManager.RINGER_MODE_SILENT
        } catch (e: Exception) {
            false
        }
        return AlarmSound(level, max, silent)
    }

    /**
     * SPEC: day 2 — the exportable log. Everything a support question needs, on the device,
     * with no network call: build, checks, alarm state and the recorded failures.
     */
    fun exportLog(context: Context): File {
        Prefs.init(context)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val body = StringBuilder()
        body.appendLine("GPrayer readiness log")
        body.appendLine("time: $stamp")
        body.appendLine("package: ${context.packageName}")
        body.appendLine("version: ${versionName(context)} (${versionCode(context)})")
        body.appendLine("android: ${Build.VERSION.RELEASE} (sdk ${Build.VERSION.SDK_INT})")
        body.appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}")
        body.appendLine("zone: ${Prefs.zone().id}")
        body.appendLine("city: ${Prefs.city}")
        body.appendLine("notifications: ${onOff(notificationsOk(context))}")
        body.appendLine("exact_alarms: ${onOff(exactAlarmsOk(context))}")
        body.appendLine("battery_unrestricted: ${onOff(batteryOk(context))}")
        body.appendLine("dnd_access: ${onOff(NotificationHelper.canBypassDnd(context))}")
        val sound = alarmSound(context)
        body.appendLine("alarm_stream: ${sound.level}/${sound.max} silent_mode=${sound.silentMode}")
        body.appendLine("alarms_scheduled: ${PrayerAlarmScheduler.plannedCount(context)}")
        body.appendLine("--- on-device log ---")
        for (entry in RecentLog.all(context)) {
            body.appendLine("${entry.title} | ${entry.subtitle} | ${entry.a} | ${entry.b}")
        }
        val file = File(context.cacheDir, "gprayer-readiness.txt")
        file.writeText(body.toString())
        return file
    }

    private fun onOff(value: Boolean) = if (value) "ok" else "missing"

    private fun versionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    private fun versionCode(context: Context): Long = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
    } catch (e: Exception) {
        -1L
    }
}
