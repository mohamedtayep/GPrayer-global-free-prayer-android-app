package com.gprayer.app.notify

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.TimesRepository
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * نظام التنبيهات الجديد — من الأول، بديل كامل للنظام القديم (قرار محمد، ٢ يناير).
 *
 * تلات مراحل لكل صلاة، كلها مربوطة بمواقيت الرئيسية:
 *  ١) قبل الأذان: وقت الصلاة ناقص المدة المختارة (٥/١٠/١٥)، بمقطع الصلاة نفسها واسمها.
 *  ٢) الأذان: على الوقت بالظبط، بالصوت اللي اختاره (كامل/قصير/ملف من التليفون).
 *  ٣) الإقامة: بعد الأذان بالمدة الثابتة للصلاة (٢٠/١٠/١٠/٥/١٠).
 *
 * الجدول بيسلّح نفسه كل يوم: كل طلقة بتعيد تسليح نفسها لبكرة، وفيه تسليح عند فتح
 * التطبيق وعند إعادة التشغيل. أول تشغيل بعد التحديث بيمسح كل حاجة من النظام القديم:
 * كل منبّه، وكل شغل خلفي، وكل قناة، والمفاتيح القديمة — عشان مفيش حاجة قديمة ترن مع الجديدة.
 */
object Alerts {

    const val ACTION = "com.gprayer.app.action.ALERT"
    const val EXTRA_PRAYER = "prayer"
    const val EXTRA_STAGE = "stage"
    const val EXTRA_TIME = "time"

    const val STAGE_PRE = "pre"
    const val STAGE_ADHAN = "adhan"
    const val STAGE_IQAMA = "iqama"

    /**
     * قنوات جديدة تمامًا (قرار محمد، ٢ يناير): القناة القديمة بتفضل في إعدادات النظام
     * بمفتاحها، وممكن تكون مكتومة أو نصف مضبوطة — مفتاح جديد معناه بداية نضيفة.
     * وقناة الأذان بتحمل بصمة الصوت في مفتاحها، لأن صوت القناة مايتغيّرش بعد إنشائها.
     */
    private const val CH_PRE = "alerts_v8_pre"
    private const val CH_IQAMA = "alerts_v8_iqama"

    private fun adhanChannel(context: Context): String =
        "alerts_v8_adhan_" + Prefs.adhanSound.encode().hashCode().toString().replace("-", "n")

    /** مدى الأيام اللي بنسلّحها. */
    private const val DAYS = 3

    /** أكواد الطلبات: مرحلة × يوم × صلاة، في مدى واحد واضح للتنضيف. */
    private const val BASE = 20000
    private const val SPAN = 1000

    private fun code(day: Int, stage: Int, prayer: Int) = BASE + day * SPAN + stage * 100 + prayer

    private fun manager(context: Context): AlarmManager? =
        context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    // ---- التسليح ------------------------------------------------------------

    /** بيسلّح كل الطلقات من دلوقتي لـ[DAYS] أيام. */
    fun arm(context: Context) {
        val app = context.applicationContext
        cancelAll(app)
        ensureChannels(app)
        val zone = Prefs.zone()
        val now = ZonedDateTime.now(zone)
        val manager = manager(app) ?: return
        for (day in 0 until DAYS) {
            val date: LocalDate = now.toLocalDate().plusDays(day.toLong())
            val times = TimesRepository.day(date)
            for (prayer in Prayer.five) {
                val at = times.atOrNull(prayer) ?: continue
                if (prayer in times.missing) continue
                val millis = at.toInstant().toEpochMilli()
                val lead = Prefs.preAlertMinutes.coerceIn(5, 15)
                val preAt = millis - lead * 60_000L
                if (preAt > System.currentTimeMillis()) {
                    set(app, manager, code(day, 0, prayer.ordinal), preAt, prayer, STAGE_PRE)
                }
                if (millis > System.currentTimeMillis()) {
                    set(app, manager, code(day, 1, prayer.ordinal), millis, prayer, STAGE_ADHAN)
                    val iqamaMinutes = Prefs.iqamaFor(prayer.ordinal)
                    // لو الإقامة قريبة (١٠ دقايق أو أقل) الخدمة اللي شغالة هي اللي بتطلّقها —
                    // منبّه تالت في النافذة دي بيتأخر أو بيتلغى في Doze.
                    if (iqamaMinutes > 10) {
                        val iqamaAt = millis + iqamaMinutes * 60_000L
                        set(app, manager, code(day, 2, prayer.ordinal), iqamaAt, prayer, STAGE_IQAMA)
                    }
                }
            }
        }
        Prefs.alertsArmedAt = System.currentTimeMillis()
    }

    private fun set(
        context: Context,
        manager: AlarmManager,
        requestCode: Int,
        atMillis: Long,
        prayer: Prayer,
        stage: String
    ) {
        val intent = Intent(context, AlertReceiver::class.java).apply {
            action = ACTION
            putExtra(EXTRA_PRAYER, prayer.key)
            putExtra(EXTRA_STAGE, stage)
            putExtra(EXTRA_TIME, atMillis)
        }
        val pending = PendingIntent.getBroadcast(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        // مفيش setAlarmClock في أي مكان: بيحطّ أيقونة منبّه في شريط الحالة، ومحمد رفضها.
        // setExactAndAllowWhileIdle بيعدّي Doze، والمغرب (٣ منبّهات في ١٠ دقايق) بيتحلّ
        // جوه الخدمة الشغالة بدل منبّه تالت.
        runCatching { manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pending) }
    }

    /**
     * اختبار التلاتة مع بعض: تنبيه مسبق بعد دقيقة، أذان بعد دقيقتين، إقامة بعد ٣ دقايق —
     * على نفس مسار الإنتاج بالظبط (نفس الريسيفر ونفس المراحل).
     */
    fun selfTest(context: Context) {
        val manager = manager(context) ?: return
        ensureChannels(context)
        val prayer = Prayer.five.first()
        val now = System.currentTimeMillis()
        set(context, manager, code(0, 0, 0), now + 60_000L, prayer, STAGE_PRE)
        set(context, manager, code(0, 1, 0), now + 120_000L, prayer, STAGE_ADHAN)
        set(context, manager, code(0, 2, 0), now + 180_000L, prayer, STAGE_IQAMA)
    }

    /** بيلغي كل طلقة من طلقات النظام الجديد. */
    fun cancelAll(context: Context) {
        val manager = manager(context) ?: return
        for (day in 0 until DAYS) {
            for (stage in 0..2) {
                for (prayer in 0..4) {
                    val intent = Intent(context, AlertReceiver::class.java).apply { action = ACTION }
                    val pending = PendingIntent.getBroadcast(
                        context, code(day, stage, prayer), intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    runCatching { manager.cancel(pending) }
                    runCatching { pending.cancel() }
                }
            }
        }
    }

    // ---- القنوات ------------------------------------------------------------

    private fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        // القنوات صامتة: الصوت كله من المشغّل، عشان مايطلعش صوتين مع بعض.
        listOf(
            CH_PRE to (context.getString(R.string.notif_ch_pre) to false),
            CH_IQAMA to (context.getString(R.string.notif_ch_iqama) to true),
            adhanChannel(context) to (context.getString(R.string.notif_ch_adhan) to true)
        ).forEach { (id, spec) ->
            if (manager.getNotificationChannel(id) != null) return@forEach
            manager.createNotificationChannel(
                NotificationChannel(id, spec.first, NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(true)
                    // الصوت كله من المشغّل (القناة صامتة) — الأذان والإقامة بس هما اللي
                    // بيعدّوا وضع عدم الإزعاج، والتنبيه المسبق لأ.
                    if (spec.second) setBypassDnd(true)
                }
            )
        }
    }

    // ---- الإشعار ------------------------------------------------------------

    fun notify(context: Context, prayer: Prayer, stage: String) {
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val name = context.getString(prayer.labelRes)
        val (channel, title, text) = when (stage) {
            STAGE_PRE -> Triple(
                CH_PRE,
                context.getString(R.string.notif_pre_title, name),
                context.getString(R.string.notif_pre_text, Digits.of(Prefs.preAlertMinutes.toString()))
            )
            STAGE_ADHAN -> Triple(
                adhanChannel(context),
                context.getString(R.string.notif_adhan_title, name),
                context.getString(R.string.notif_adhan_text, name)
            )
            else -> Triple(
                CH_IQAMA,
                context.getString(R.string.notif_iqama_title, name),
                context.getString(R.string.notif_iqama_text)
            )
        }
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val content = open?.let {
            PendingIntent.getActivity(
                context, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val fullScreen = stage == STAGE_ADHAN && canUseFullScreen(context)
        val built = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .apply {
                content?.let { setContentIntent(it) }
                if (fullScreen) {
                    content?.let { setFullScreenIntent(it, true) }
                }
            }
            .build()
        runCatching { manager.notify(channel.hashCode() + prayer.ordinal, built) }
    }

    /** شاشة كاملة مسموحة؟ أندرويد ١٤ بيرفضها لو المستخدم قافلها، والبديل إشعار عادي. */
    private fun canUseFullScreen(context: Context): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= 34) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.canUseFullScreenIntent() == true
        } else true
    }.getOrDefault(false)

    // ---- تنضيف النظام القديم -------------------------------------------------

    /**
     * أول تشغيل بعد التحديث: بنلغي كل منبّه قديم، وكل شغل خلفي قديم، ونمسح القنوات
     * القديمة والمفاتيح القديمة — «مش عايز نغلط بسبب حجات قديمه» (محمد، ٢ يناير).
     */
    fun purgeLegacy(context: Context) {
        val app = context.applicationContext
        if (Prefs.alertsPurged) return

        // ١) كل منبّهات النظام القديم: مداها كان ١٠٠..٧٩٩٩
        val manager = manager(app)
        if (manager != null) {
            for (rc in 100..7999) {
                val intent = Intent("com.gprayer.app.action.PRAYER_ALARM")
                intent.setPackage(app.packageName)
                val pending = PendingIntent.getBroadcast(
                    app, rc, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                runCatching { manager.cancel(pending) }
                runCatching { pending.cancel() }
            }
        }

        // ٢) شغل WorkManager القديم (النسخ الاحتياطية للتنبيه)
        runCatching {
            androidx.work.WorkManager.getInstance(app)
                .cancelUniqueWork("adhan-backup")
            androidx.work.WorkManager.getInstance(app)
                .cancelUniqueWork("iqama-backup")
        }

        // ٣) القنوات القديمة
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = app.getSystemService(NotificationManager::class.java)
            listOf(
                "prayer_pre_alert", "prayer_adhan", "prayer_iqama",
                "prayer_pre_alert_v2", "prayer_adhan_v2", "prayer_iqama_v2",
                "prayer_pre_alert_v3", "prayer_adhan_v3", "prayer_iqama_v3",
                "prayer_pre_alert_v4", "prayer_adhan_v4", "prayer_iqama_v4",
                "prayer_pre_alert_v5", "prayer_adhan_v5", "prayer_iqama_v5",
                "prayer_pre_alert_v6", "prayer_adhan_v6", "prayer_iqama_v6",
                "prayer_pre_alert_v7", "prayer_adhan_v7", "prayer_iqama_v7"
            ).forEach { id -> runCatching { nm?.deleteNotificationChannel(id) } }
        }

        // ٤) المفاتيح القديمة — بنمسحها من التخزين نفسه.
        runCatching {
            val prefs = Prefs.cache()
            val editor = prefs.edit()
            prefs.all.keys.filter {
                it.startsWith("alarm_") || it.startsWith("prayer_alert") ||
                    it.startsWith("iqama_") || it == "alarms_armed_at" ||
                    it.startsWith("notification_prayer_") || it == "pre_alert_minutes_old"
            }.forEach { editor.remove(it) }
            editor.apply()
        }

        Prefs.alertsPurged = true
        android.util.Log.i("GPrayerAlerts", "legacy purge done: old alarms, jobs, channels and keys cleared")
    }
}
