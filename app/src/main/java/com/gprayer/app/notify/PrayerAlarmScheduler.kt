package com.gprayer.app.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.gprayer.app.core.DailyScheduler
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.RecentLog
import com.gprayer.app.core.TimesRepository
import com.gprayer.app.ui.MainActivity
import java.time.ZonedDateTime

/**
 * Schedules local alarms for the next few days of prayers. Nothing leaves the device.
 * Everything is rebuilt on boot, on a time zone change, on the nightly renewal and
 * whenever settings change.
 */
object PrayerAlarmScheduler {

    const val ACTION_PRAYER_ALARM = "com.gprayer.app.action.PRAYER_ALARM"
    const val EXTRA_PRAYER = "prayer"
    const val EXTRA_TIME = "time"
    const val EXTRA_PRE = "pre"
    /**
     * The prayer's own clock time, carried on an early reminder. The reminder fires a few
     * minutes before the adhan, so the time it fires at is not the time the adhan is - the
     * notification said "the adhan is at 5:30" while the adhan was at 5:45.
     */
    const val EXTRA_ADHAN = "adhan"
    /** True when this alarm is the iqama call, not the adhan and not the early reminder. */
    const val EXTRA_IQAMA = "iqama"

    /**
     * منبّه الإنقاذ (بلاغ محمد ٣١ ديسمبر): نسخة تانية من أذان الصلاة بتتجدول على
     * setExactAndAllowWhileIdle بعد الأذان بدقيقتين، برقم طلب مستقل. تنبيه «اقتربت الصلاة»
     * بيوصل على جهاز محمد، والأذان مش بيوصل — يعني مسار setAlarmClock هو اللي بيضيع.
     * المنبّه ده بيمشي على نفس المسار اللي أثبت إنه شغال، وبيشتغل بس لو الأذان الأساسي
     * مااتسجلش.
     */
    const val EXTRA_RESCUE = "rescue"

    // SPEC: day 1 — a rolling week instead of a month: seven days of alarms, renewed
    // every night at 00:05 by DailyScheduler, keeps the system alarm table small.
    // توجيه محمد (١ يناير): ٧ أيام × ٥ صلوات × ٣ تنبيهات = ١٤٠ منبّه، وده رقم مرعب في
    // السجل ومش محتاجينه. أفق الجدولة ٣ أيام (≈٤٥ منبّه) — الهامش أهم من التوفير (قرار محمد)، والضمان بيجي من إعادة
    // التسليح: RenewReceiver كل يوم ٠٠:٠٥، وDailyReceiver، وBootReceiver بعد التشغيل،
    // وفتح التطبيق. لو الجهاز فضل مقفول أيام، أول ما يفتح أو يفك القفل الجدول يتبني تاني.
    private const val DAYS_AHEAD = 3

    // The month-long window older builds wrote. It is pruned once after the update so a
    // leftover day-8..day-30 alarm can never fire twice or survive a settings change.
    private const val LEGACY_DAYS_AHEAD = 30
    private const val KEY_PRUNED = "alarm_window_pruned_v2"

    private const val REQUEST_BASE = 100
    /**
     * The early reminders live in their own block, well clear of the rolling window. They used
     * to sit 50 codes above it, which put every one of them on the request code of a day-five
     * alarm: FLAG_UPDATE_CURRENT then replaced the reminder with that later alarm, so the
     * reminder was scheduled and immediately lost — the switch saved and nothing ever arrived.
     */
    private const val PRE_BASE = 2000

    /**
     * The iqama call ("قد قامت الصلاة") has its own block too: it fires after the adhan, and it
     * must never share a request code with a prayer alarm or a reminder.
     */
    private const val IQAMA_BASE = 3000

    /** أكواد منبّهات الاختبار السريع — مابتتصادمش مع نافذة الجدولة العادية. */
    private const val SELF_TEST_BASE = 7000

    /** كتلة أرقام مستقلة لمنبّه الإنقاذ — مستحيل تتصادم مع الأذان أو الإقامة أو التنبيه. */
    private const val RESCUE_BASE = 4000

    private fun alarmManager(context: Context): AlarmManager? =
        context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    private fun pendingIntent(
        context: Context,
        requestCode: Int,
        prayer: Prayer?,
        atMillis: Long,
        pre: Boolean = false,
        adhanMillis: Long = atMillis,
        iqama: Boolean = false,
        rescue: Boolean = false
    ): PendingIntent {
        val intent = Intent(context, PrayerAlarmReceiver::class.java).apply {
            action = ACTION_PRAYER_ALARM
            if (prayer != null) {
                putExtra(EXTRA_PRAYER, prayer.key)
                putExtra(EXTRA_TIME, atMillis)
                putExtra(EXTRA_PRE, pre)
                putExtra(EXTRA_ADHAN, adhanMillis)
                putExtra(EXTRA_IQAMA, iqama)
                putExtra(EXTRA_RESCUE, rescue)
            }
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, requestCode, intent, flags)
    }

    /** What the status-bar alarm icon opens when the user taps it. */
    private fun showIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(context, 4242, intent, flags)
    }

    /** One alarm the rolling window would set: the prayer itself or its early reminder. */
    private data class Plan(
        val requestCode: Int,
        val prayer: Prayer,
        val atMillis: Long,
        val pre: Boolean,
        val adhanMillis: Long = atMillis,
        val iqama: Boolean = false,
        val rescue: Boolean = false
    )

    /** One alarm the window would hold, with the clock supplied — so a test is not time-of-day. */
    internal data class PlannedAlarm(
        val requestCode: Int,
        val prayer: Prayer,
        val atMillis: Long,
        val pre: Boolean,
        val iqama: Boolean = false
    )

    internal fun planned(context: Context, now: java.time.ZonedDateTime): List<PlannedAlarm> {
        Prefs.init(context)
        return planAt(context, now).map {
            PlannedAlarm(it.requestCode, it.prayer, it.atMillis, it.pre, it.iqama)
        }
    }

    /**
     * SPEC: day 1 — the single source of truth for what gets scheduled. The scheduler and
     * the readiness log both read it, so the number the user sees cannot drift from reality.
     */
    private fun plan(context: Context): List<Plan> = planAt(context, ZonedDateTime.now(Prefs.zone()))

    private fun planAt(context: Context, now: ZonedDateTime): List<Plan> {
        if (!Prefs.notificationsEnabled) return emptyList()
        val preMinutes = Prefs.preAlertMinutes
        val out = ArrayList<Plan>()
        for (day in 0 until DAYS_AHEAD) {
            val date = now.toLocalDate().plusDays(day.toLong())
            val dayTimes = TimesRepository.day(date)
            for (prayer in Prayer.five) {
                if (!Prefs.notifyFor(prayer)) continue
                // SPEC: a prayer the sun never reaches at this latitude has no time at all -
                // the alarm is skipped instead of ringing at the fallback (Fajr) moment.
                if (prayer in dayTimes.missing) continue
                val at = dayTimes.atOrNull(prayer) ?: continue
                if (!at.isAfter(now)) continue
                val millis = at.toInstant().toEpochMilli()
                val rc = REQUEST_BASE + day * 10 + prayer.ordinal
                out.add(Plan(rc, prayer, millis, pre = false))
                // نسخة إنقاذ بعد دقيقتين على مسار exact — بتشتغل بس لو الأساسي مااتسجلش.
                // عيب حرج (مراجعة 3.0.66، بند ١): الإنقاذ كان بيتعمل من غير adhanMillis،
                // فـEXTRA_TIME بيبقى وقت الإنقاذ (T+٢د) والريسيفر بيسأل RecentLog بالوقت ده
                // بدل وقت الأذان الحقيقي — يعني الفحص بيرجّع «الأذان مش شغّال» دايمًا، وأي
                // تأخير في الجدولة معناه أذان تاني بعد دقيقتين. الإنقاذ دلوقتي شايل وقت
                // الأذان نفسه، والفحص بيقارن بيه.
                out.add(
                    Plan(
                        RESCUE_BASE + day * 10 + prayer.ordinal,
                        prayer,
                        millis + 120_000L,
                        pre = false,
                        adhanMillis = millis,
                        rescue = true
                    )
                )
                // The early reminder is only needed for the day in hand: the 00:05 renewal
                // re-arms it for every new day, which keeps the alarm table under 40 entries.
                // عيب محمد (٢٨ ديسمبر): تنبيه الفجر المجيء قبل الأذان ماكانش بييجي. السبب إن
                // التنبيه كان بيتخطّط ليوم النهارده بس: لو الخطة اتكتبت بعد وقت التنبيه
                // (مثلاً فتح التطبيق الساعة ٨ صباحًا)، تنبيه بكرة ماكانش بيتخطّط خالص،
                // والتجديد الساعة ٠٠:٠٥ مش مضمون مع Doze. دلوقتي بيتخطّط لكل أيام النافذة.
                if (preMinutes > 0) {
                    val preAt = at.minusMinutes(preMinutes.toLong())
                    if (preAt.isAfter(now)) {
                        val preRc = PRE_BASE + day * 10 + prayer.ordinal
                        out.add(
                            Plan(
                                preRc, prayer, preAt.toInstant().toEpochMilli(),
                                pre = true, adhanMillis = millis
                            )
                        )
                    }
                }
                // الإقامة: الأذان + الدقايق اللي المستخدم اختارها، بنغمة «قد قامت الصلاة».
                // بلاغ مراجعة (٣١ ديسمبر): prayer.ordinal فيه الصبح=٠ والظهر=٢ (بعد الشروق)،
                // فـiqamaFor كانت بتقرا مدة صلاة تانية. المؤشر لازم يكون ترتيب الصلوات الخمس.
                val iqamaMinutes = Prefs.iqamaFor(Prayer.five.indexOf(prayer).coerceAtLeast(0))
                if (iqamaMinutes > 0) {
                    val iqamaAt = at.plusMinutes(iqamaMinutes.toLong())
                    if (iqamaAt.isAfter(now)) {
                        out.add(
                            Plan(
                                IQAMA_BASE + day * 10 + prayer.ordinal,
                                prayer,
                                iqamaAt.toInstant().toEpochMilli(),
                                pre = false,
                                adhanMillis = millis,
                                iqama = true
                            )
                        )
                    }
                }
            }
        }
        return out
    }

    /** How many alarms the rolling window holds right now; the readiness log reports it. */
    fun plannedCount(context: Context): Int {
        Prefs.init(context)
        return try {
            plan(context).size
        } catch (e: Exception) {
            0
        }
    }

    /**
     * SPEC: a launch does not touch the alarms. The plan is written with a signature of
     * everything it depends on; while that signature still matches, the alarms on the device are
     * the ones this plan would set, so nothing is cancelled or re-armed — which is what put the
     * alarm icon in the status bar the moment the app opened.
     */
    private fun planSignature(context: Context): String {
        val times = Prayer.all.joinToString(",") { it.key + "=" + Prefs.minuteOffset(it) }
        return listOf(
            Prefs.lat, Prefs.lon, Prefs.method.key, Prefs.madhab.key, Prefs.highLat.key,
            Prefs.zone().id, Prefs.preAlertMinutes,
            (0..4).joinToString(",") { Prefs.iqamaFor(it).toString() }, times
        ).joinToString("|")
    }

    private fun lastSignature(context: Context): String =
        context.getSharedPreferences("alarm_plan", android.content.Context.MODE_PRIVATE)
            .getString("signature", "").orEmpty()

    private fun storeSignature(context: Context, signature: String) {
        context.getSharedPreferences("alarm_plan", android.content.Context.MODE_PRIVATE)
            .edit().putString("signature", signature).apply()
    }

    /** True when the alarms already on the device match this plan. */
    fun isUpToDate(context: Context): Boolean {
        Prefs.init(context)
        return lastSignature(context) == planSignature(context)
    }

    fun reschedule(context: Context) {
        Prefs.init(context)
        // The quiet reminders ride along with every prayer-alarm rebuild.
        ReminderScheduler.reschedule(context)
        // SPEC: day 1 — the nightly renewal keeps the rolling window from running out.
        DailyScheduler.scheduleRenewal(context)
        // SPEC: the post-prayer adhkar reminder rides the same daily re-arm.
        com.gprayer.app.core.AdhkarReminder.schedule(context)
        val manager = alarmManager(context) ?: return

        pruneLegacyWindow(context, manager)
        cancelWindow(context, manager, DAYS_AHEAD)

        storeSignature(context, planSignature(context))
        val plans = plan(context)
        var fallbacks = 0
        for (item in plans) {
            val pi = pendingIntent(
                context, item.requestCode, item.prayer, item.atMillis, item.pre, item.adhanMillis,
                item.iqama, item.rescue
            )
            if (item.pre) {
                // قرار محمد (١ يناير): التنبيه المسبق على setAlarmClock كمان — الموثوقية أهم
                // من أيقونة المنبّه. كان على setExactAndAllowWhileIdle، وده المسار اللي
                // هواوي/شاومي بيأخروه أو يلغوه، فكان ممكن الأذان يرن من غير تنبيه مسبق.
                if (!scheduleAlarmClock(context, manager, item.atMillis, pi)) fallbacks++
            } else if (item.rescue) {
                scheduleExact(manager, item.atMillis, pi)
            } else if (item.iqama) {
                // بلاغ محمد (١ يناير ٥:٣٢): «الإقامة مشتغلتش ولا طلعت أي إشعار».
                // الإقامة كانت على setExactAndAllowWhileIdle — مسار بيتأخر أو بيتلغى على
                // شاومي لما التطبيق يكون مقفول، عكس setAlarmClock اللي النظام بيحترمه.
                // الإقامة تنبيه لازم يُسمع، فهي بقت على نفس مسار الأذان (alarm clock)،
                // ولو النظام رفضه بيرجع لـExact زي الأذان بالظبط.
                if (!scheduleAlarmClock(context, manager, item.atMillis, pi)) fallbacks++
            } else if (!scheduleAlarmClock(context, manager, item.atMillis, pi)) {
                fallbacks++
            }
        }
        logState(context, if (fallbacks == 0) "alarmClock" else "fallback", plans.size)
        // وقت التسليح: أي صلاة بعده ومالهاش أذان مسجّل تبقى «فاتت» بجد.
        Prefs.alarmsArmedAt = System.currentTimeMillis()
        // المسار الاحتياطي: شغل واحد لكل صلاة في أقرب يومين، بيشتغل بس لو الأذان الأساسي
        // مااتسجلش (النظام أو MIUI قتل العملية في لحظة الرنّة).
        runCatching { AdhanBackupWorker.schedule(context) }
        // الإقامة كمان ليها مسار احتياطي: لو المنبّه الأساسي مات، الشغل ده بيطلعها.
        runCatching { IqamaBackupWorker.schedule(context) }
    }

    /**
     * SPEC: day 1 — the five prayers go on setAlarmClock. The system treats those as
     * alarm-clock alarms: they wake the device through Doze, they are not deferred by
     * app-standby buckets, and they show the status-bar alarm icon the user expects.
     * Returns false when the exact path was refused and a looser one was used instead.
     */
    /**
     * اختبار حقيقي للمسار الكامل (بند محمد، ١ يناير): بيجدول التلات تنبيهات على AlarmManager
     * بمواعيد قريبة — التنبيه المسبق بعد دقيقة، الأذان بعد دقيقتين، الإقامة بعد ٣ دقايق.
     * نفس الكود اللي بيشتغل في الميعاد الحقيقي بالظبط (setAlarmClock → الريسيفر → إشعار + صوت).
     */
    fun scheduleSelfTest(context: Context) {
        Prefs.init(context)
        val manager = alarmManager(context) ?: return
        val now = System.currentTimeMillis()
        val prayer = Prayer.FAJR
        val adhanAt = now + 120_000L
        // التنبيه المسبق (دقيقة)
        scheduleAlarmClock(
            context, manager, now + 60_000L,
            pendingIntent(context, SELF_TEST_BASE + 1, prayer, now + 60_000L, pre = true, adhanMillis = adhanAt)
        )
        // الأذان (دقيقتين)
        scheduleAlarmClock(
            context, manager, adhanAt,
            pendingIntent(context, SELF_TEST_BASE + 2, prayer, adhanAt, pre = false, adhanMillis = adhanAt)
        )
        // الإقامة (٣ دقايق)
        scheduleAlarmClock(
            context, manager, now + 180_000L,
            pendingIntent(
                context, SELF_TEST_BASE + 3, prayer, now + 180_000L,
                pre = false, adhanMillis = adhanAt, iqama = true
            )
        )
        RecentLog.push(
            context,
            RecentLog.Entry(RecentLog.KIND_ALARM, "selftest", now.toInt(), "selftest", "scheduled")
        )
    }

    private fun scheduleAlarmClock(context: Context, manager: AlarmManager, atMillis: Long, pi: PendingIntent): Boolean {
        return try {
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, showIntent(context)), pi)
            true
        } catch (e: SecurityException) {
            // Android 12+ without the "alarms and reminders" special access refuses it.
            scheduleExact(manager, atMillis, pi)
            false
        }
    }

    /** The pre-alert path, and the fallback when an alarm-clock alarm is refused. */
    private fun scheduleExact(manager: AlarmManager, atMillis: Long, pi: PendingIntent) {
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP ->
                    manager.setExact(AlarmManager.RTC_WAKEUP, atMillis, pi)
                else ->
                    manager.set(AlarmManager.RTC_WAKEUP, atMillis, pi)
            }
        } catch (e: SecurityException) {
            manager.set(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }

    private fun cancelWindow(context: Context, manager: AlarmManager, days: Int) {
        for (day in 0 until days) {
            for (prayer in Prayer.five) {
                val rc = REQUEST_BASE + day * 10 + prayer.ordinal
                cancelIfPresent(context, manager, rc)
                cancelIfPresent(context, manager, PRE_BASE + day * 10 + prayer.ordinal)
                cancelIfPresent(context, manager, RESCUE_BASE + day * 10 + prayer.ordinal)
                // عيب محمد (٢٩ ديسمبر): منبّهات الإقامة كانت بتفضل مجدولة للأبد — كل ما
                // المستخدم يغيّر مدة الإقامة أو المواقيت، القديم يفضل في الجهاز ويضرب في
                // وقت غلط (وأحيانًا مع صوت الأذان). لازم تتلغي مع باقي الخطة.
                cancelIfPresent(context, manager, IQAMA_BASE + day * 10 + prayer.ordinal)
            }
        }
    }

    /** One-time cleanup of the 30-day window written by builds before 1.0.26. */
    private fun pruneLegacyWindow(context: Context, manager: AlarmManager) {
        val prefs = Prefs.cache()
        if (prefs.getBoolean(KEY_PRUNED, false)) return
        for (day in DAYS_AHEAD until LEGACY_DAYS_AHEAD) {
            for (prayer in Prayer.five) {
                val rc = REQUEST_BASE + day * 10 + prayer.ordinal
                cancelIfPresent(context, manager, rc)
                cancelIfPresent(context, manager, PRE_BASE + day * 10 + prayer.ordinal)
            }
        }
        prefs.edit().putBoolean(KEY_PRUNED, true).apply()
    }

    private fun cancelIfPresent(context: Context, manager: AlarmManager, rc: Int) {
        val existing = PendingIntent.getBroadcast(
                    context,
                    rc,
                    Intent(context, PrayerAlarmReceiver::class.java).setAction(ACTION_PRAYER_ALARM),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                    else PendingIntent.FLAG_NO_CREATE
                )
        if (existing != null) {
            manager.cancel(existing)
            existing.cancel()
        }
    }

    /** Which path the alarms actually took, kept in the on-device log for the readiness screen. */
    private fun logState(context: Context, mode: String, count: Int) {
        try {
            RecentLog.push(
                context,
                RecentLog.Entry(RecentLog.KIND_ALARM, "reschedule", count, mode, "$DAYS_AHEAD days")
            )
        } catch (e: Exception) {
            // Logging must never break scheduling.
        }
    }
}
