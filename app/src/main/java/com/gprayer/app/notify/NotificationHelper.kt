package com.gprayer.app.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gprayer.app.R
import com.gprayer.app.core.AdhanSound
import com.gprayer.app.core.Formats
import com.gprayer.app.core.LocaleHelper
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.ui.MainActivity
import java.time.Instant
import java.time.ZoneId

object NotificationHelper {

    const val CHANNEL_SILENT = "prayer_silent"

    /**
     * SPEC: the early reminder must be seen. Its own channel at HIGH with no sound set, which
     * is a banner that slides in silently; DEFAULT would only drop a line in the shade. It never
     * inherits the silent channel's LOW importance, which Android freezes at creation.
     */
    const val CHANNEL_PRE_ALERT = "prayer_pre_alert"

    /**
     * SPEC: every reminder that is meant to be seen uses this one — DEFAULT, no sound, badge on.
     * The old silent channel is kept only so installs that already have it keep working; nothing
     * new is posted there, because a LOW channel shows neither a banner nor a badge and Android
     * will not raise an existing channel's importance.
     */
    const val CHANNEL_REMINDER = "prayer_reminder"

    /** Vibrate mode gets its own channel: on O+ the channel owns vibration, not the builder. */
    const val CHANNEL_VIBRATE = "prayer_vibrate"

    /** The iqama call the app ships: the one tone here that is not an adhan. */
    const val IQAMA_CALL = "call"

    /** The iqama tone the reader chose, as something the notification can play. */
    /**
     * نغمة الإقامة = «قد قامت الصلاة» دايمًا، إلا لو المستخدم اختار **ملف من جهازه**.
     * أي قيمة تانية (أذان مدمج أو ترميز قديم زي "default") بتتعامل كـ"call" — مفيش إقامة
     * بأذان تاني (قرار محمد ٢٨ ديسمبر بعد ما الإقامة طلعت بصوت الأذان).
     */
    fun iqamaSoundUri(context: Context, tone: String): Uri? = when {
        tone == "none" -> null
        tone.startsWith("uri:") -> soundUri(context, AdhanSound.decode(tone))
        else -> Uri.parse("android.resource://" + context.packageName + "/" + R.raw.iqama_call)
    }

    /**
     * Android freezes a channel's sound the moment the channel is created, so the tone rides
     * in the id: choosing another iqama tone makes another channel, and the choice takes
     * effect on the next countdown instead of being ignored.
     */
    fun iqamaChannel(context: Context, prayer: Prayer, tone: String): String {
        // النسخة (v2) جزء من المعرّف: القناة اللي اتعملت قبل كده من غير صوت قفلت على الصامت
        // للأبد، وأندرويد مش بيسمح بتغيير صوت قناة موجودة — فبنعمل قناة جديدة.
        // قناة مستقلة لكل صلاة × كل نغمة. أندرويد بيربط الإشعار بقناته، فلو صلاة ونغمة
        // اتشاركوا نفس القناة، تغيير نغمة صلاة كان بيغيّر شكل تنبيه صلاة تانية.
        // بند ٥ (مراجعة 3.0.66): حالة إذن عدم الإزعاج جزء من المعرّف، زي التنبيه المسبق —
        // قناة جديدة لما الإذن يتغيّر، والقناة القديمة مش بتتمسح (مسحها بيقطع صلاة تانية).
        val id = "iqama_v5_" + prayer.key + "_" +
            Integer.toHexString(tone.ifEmpty { IQAMA_CALL }.hashCode()) +
            (if (canBypassDnd(context)) "_d1" else "_d0")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            // بند محمد (٢ يناير): القناة مبتتمسحش خالص. كل صلاة عندها قناتها، ولو المستخدم
            // غيّر النغمة بتتعمل قناة جديدة جنب القديمة — مش بدالها. مسح قناة بيخص صلاة
            // تانية كان بيقطع تنبيهها من غير ما المستخدم يطلب.
            if (manager != null && manager.getNotificationChannel(id) == null) {
                val localized = LocaleHelper.localized(context)
                val channel = NotificationChannel(
                    id,
                    localized.getString(R.string.iqama_tone_channel),
                    NotificationManager.IMPORTANCE_HIGH
                )
                channel.description = localized.getString(R.string.iqama_tone_channel_desc)
                // بند محمد (١ يناير): القناة صامتة، والصوت من AlertPlayer.
                channel.setSound(null, null)
                channel.enableVibration(false)
                // زي قناة الأذان: الإقامة تنبيه مهم، ولو المستخدم إدا إذن عدم الإزعاج تدخل معاه.
                channel.setBypassDnd(canBypassDnd(context))
                channel.lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                manager.createNotificationChannel(channel)
            }
        }
        return id
    }

    fun adhanSoundUri(context: Context, sound: AdhanSound): Uri? = soundUri(context, sound)

    private fun soundUri(context: Context, sound: AdhanSound): Uri? = when (sound) {
        AdhanSound.None -> null
        is AdhanSound.Bundled -> Uri.parse("android.resource://" + context.packageName + "/" + AdhanSound.resId(sound.id))
        is AdhanSound.DeviceFile -> Uri.parse(sound.uri)
    }

    /** Channel ids carry the sound choice: Android freezes a channel's sound after creation. */
    /**
     * بند ن (٣١ ديسمبر): إصدار جديد لقناة الأذان. خصائص القناة (الصوت، تجاوز عدم الإزعاج،
     * الأهمية) بتتقفل أول ما تتكريت، فأي إصلاح على قناة موجودة عند المستخدم كان بيتبلع.
     * v2 = قناة جديدة بخصائص نضيفة، والمستخدم بيلاقيها في إعدادات النظام باسمها المعتاد.
     */
    fun alertChannelId(sound: AdhanSound): String =
        // v4 (١ يناير، بلاغ محمد ٥:١٥): «إشعار واحد في صوتين» — القناة كانت بتشغّل الأذان،
        // والمشغّل (AdhanService / playDirect) بيشغّله كمان، فالاتنين يرنّوا مع بعض وواحد
        // منهم بيتقطع. القناة بقت **صامتة** والمشغّل هو المصدر الوحيد للصوت.
        // المعرّف اتغيّر (v4) لأن صوت القناة بيتقفل بعد إنشائها، فالتعديل على قناة موجودة
        // كان بيتبلع. الصوت المختار (مختصر/كامل/ملف الجهاز) بيتقرا في المشغّل كل مرة.
        "prayer_alert_v4_" + sound.encode().hashCode().toString().replace('-', 'n')

    /** SPEC: day 2 — Do Not Disturb access is what lets the adhan ring through total silence. */
    fun canBypassDnd(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.isNotificationPolicyAccessGranted
    }

    private const val KEY_DND_STATE = "alert_channel_dnd_state"
    private const val KEY_VIBRATE_STATE = "vibrate_channel_state"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        Prefs.init(context)
        val localized = LocaleHelper.localized(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        // اسم مختلف عن قناة الأذان: كان في قناتين اسمهم «الأذان والإشعارات» على الجهاز
        val silent = NotificationChannel(
            CHANNEL_SILENT,
            localized.getString(R.string.notify_silent_channel_name),
            NotificationManager.IMPORTANCE_LOW
        )
        silent.description = localized.getString(R.string.notify_silent_channel_desc)
        silent.setShowBadge(false)
        silent.enableVibration(false)
        silent.setSound(null, null)
        manager.createNotificationChannel(silent)

        val preAlert = NotificationChannel(
            CHANNEL_PRE_ALERT,
            localized.getString(R.string.notify_pre_alert_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        )
        preAlert.description = localized.getString(R.string.notify_pre_alert_channel_desc)
        preAlert.setShowBadge(true)
        preAlert.enableVibration(false)
        preAlert.setSound(null, null)
        manager.createNotificationChannel(preAlert)

        val reminder = NotificationChannel(
            CHANNEL_REMINDER,
            localized.getString(R.string.notify_reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        reminder.description = localized.getString(R.string.notify_reminder_channel_desc)
        reminder.setShowBadge(true)
        reminder.enableVibration(false)
        reminder.setSound(null, null)
        manager.createNotificationChannel(reminder)

        val vibrate = NotificationChannel(
            CHANNEL_VIBRATE,
            localized.getString(R.string.notify_vibrate_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        )
        vibrate.description = localized.getString(R.string.notify_vibrate_channel_desc)
        vibrate.setShowBadge(true)
        // بند ١٠ (مراجعة ٢ يناير): المفتاح كان موجود في الكود ومفيش له واجهة، والقناة كانت
        // ثابتة على enableVibration(true). القناة بقت تتبع Prefs.vibrate، والمفتاح له صف
        // في الضبط — فإما يهزّ فعلًا أو مفيش اهتزاز، حسب اختيار المستخدم.
        vibrate.enableVibration(Prefs.vibrate)
        vibrate.setSound(null, null)
        // عيب مهم (مراجعة 3.0.66، بند ٢): أندرويد بيجمّد خصائص القناة أول ما تتعمل، فإعادة
        // createNotificationChannel بنفس المعرّف مابتغيّرش enableVibration — المفتاح كان
        // بيحفظ القيمة ومفيش حاجة بتتغيّر. بنمسح القناة الأول (نفس مسار إذن عدم الإزعاج
        // تحت) وبعدين نعيد إنشاءها بالحالة الجديدة.
        val vibrateCache = Prefs.cache()
        if (vibrateCache.getBoolean(KEY_VIBRATE_STATE, false) != Prefs.vibrate) {
            manager.deleteNotificationChannel(CHANNEL_VIBRATE)
            vibrateCache.edit().putBoolean(KEY_VIBRATE_STATE, Prefs.vibrate).apply()
        }
        manager.createNotificationChannel(vibrate)

        val sound = Prefs.adhanSound
        // SPEC: day 2 — a channel keeps the settings it was created with, so when the user
        // grants (or loses) Do Not Disturb access the alert channel is deleted and rebuilt.
        val dndState = canBypassDnd(context)
        val cache = Prefs.cache()
        if (cache.getBoolean(KEY_DND_STATE, false) != dndState) {
            manager.deleteNotificationChannel(alertChannelId(sound))
            cache.edit().putBoolean(KEY_DND_STATE, dndState).apply()
        }
        val channel = NotificationChannel(
            alertChannelId(sound),
            localized.getString(R.string.notify_channel_name),
            // قناة الأذان بأقصى أهمية (MAX) زي ما كانت: ده إشعار منبّه، والتست بيثبت إنها
            // بتفضل على ٥. lint بيشتكي (WrongConstant) لأن MAX مش من قيم NotificationChannel
            // الرسمية، فبنكتم القاعدة هنا بالتعليق ده بدل ما ننزّل الأهمية ونغيّر السلوك.
            @Suppress("WrongConstant")
            NotificationManager.IMPORTANCE_MAX
        )
        channel.description = localized.getString(R.string.notify_channel_desc)
        channel.enableVibration(Prefs.vibrate)
        // Ring through silent mode and Do Not Disturb, the way an alarm is expected to —
        // but only while that access is actually granted; the channel is rebuilt when it changes.
        channel.setBypassDnd(dndState)
        channel.lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        // صوت الأذان مش من القناة: المشغّل (AdhanService/playDirect) هو اللي بيشغّله كامل مرة
        // واحدة، وبيقرا اختيار المستخدم (مختصر/كامل/ملف) كل مرة — فالصوت المزدوج مابيحصلش.
        channel.setSound(null, null)
        manager.createNotificationChannel(channel)
    }

    /**
     * بند «المفاتيح المربوطة» (3.0.0): المفتاح الرئيسي في الضبط لازم يوقف الإشعارات فعلاً،
     * مش يقلب باقي المفاتيح وخلاص. الإشعار مش بيطلع إلا لو النظام سامح **و** المفتاح الرئيسي
     * مفتوح.
     */
    /** الأيقونة الكبيرة في الإشعار: شعار التطبيق نفسه (مش مربع فاضي). */
    fun largeIcon(context: Context): android.graphics.Bitmap? = try {
        android.graphics.BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
    } catch (e: Throwable) {
        null
    }

    fun canNotify(context: Context): Boolean =
        com.gprayer.app.core.Prefs.notifMaster &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun contentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        return PendingIntent.getActivity(context, 0, intent, flags)
    }

    /** The alert shown when the adhan is off, or when the sound service could not start. */
    fun buildAlert(
        context: Context,
        prayer: Prayer,
        atMillis: Long,
        silent: Boolean = false,
        vibrateOnly: Boolean = false
    ): Notification {
        val localized = LocaleHelper.localized(context)
        // SPEC: atMillis here is the adhan's own time, never the moment the reminder fires.
        val time = Instant.ofEpochMilli(atMillis).atZone(com.gprayer.app.core.Prefs.zone())
        val title = localized.getString(R.string.notify_prayer_title, localized.getString(prayer.labelRes))
        // قرار محمد (١١:٢٤): العنوان فيه اسم الصلاة، والسطر التاني **الوقت بس** — مفيش تكرار
        val text = Formats.time(time, localized)
        val channel = when {
            vibrateOnly -> CHANNEL_VIBRATE
            silent -> CHANNEL_REMINDER
            else -> alertChannelId(Prefs.adhanSound)
        }
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_gprayer)
            .setLargeIcon(NotificationHelper.largeIcon(context))
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(contentIntent(context))
            .setFullScreenIntent(contentIntent(context), true)
        if (vibrateOnly) {
            builder.setVibrate(longArrayOf(0, 700, 400, 700))
            builder.setSilent(false)
        } else if (Prefs.vibrate && !silent) {
            builder.setVibrate(longArrayOf(0, 400, 250, 400))
        } else {
            builder.setSilent(true)
        }
        return builder.build()
    }

    /** The early reminder: "ten minutes to Maghrib", with the stop control if it is playing. */
    /** The clip that says the prayer is near, per prayer. Sunrise has none. */
    private fun preAlertSoundRes(prayer: Prayer): Int? = when (prayer.key) {
        Prayer.FAJR.key -> R.raw.pre_adhan_fajr
        Prayer.DHUHR.key -> R.raw.pre_adhan_dhuhr
        Prayer.ASR.key -> R.raw.pre_adhan_asr
        Prayer.MAGHRIB.key -> R.raw.pre_adhan_maghrib
        Prayer.ISHA.key -> R.raw.pre_adhan_isha
        else -> null
    }

    /**
     * A channel per prayer, because a channel's sound is fixed once it is created: the clip
     * is the channel's own sound, so the notification speaks the prayer's name out loud.
     */
    private fun preAlertChannel(
        context: Context,
        prayer: Prayer,
        localized: Context
    ): String {
        // الصلوات الخمس بس ليها تنبيه ما قبل الأذان؛ الشروق مالوش.
        preAlertSoundRes(prayer) ?: return CHANNEL_PRE_ALERT
        // v2 في المعرّف: أي نسخة قديمة كانت بتعمل القناة دي من غير صوت، والقناة بتقفل على
        // إعداداتها أول ما تتكريت — فالتحديث على قناة موجودة كان بيتبلع ويفضل صامت.
        // v3: القناة القديمة كانت USAGE_NOTIFICATION — يعني بتسكت مع الوضع الصامت — ومن غير
        // تجاوز عدم الإزعاج. بقت زي الأذان والإقامة بالظبط (١٠:١٥): USAGE_ALARM + تجاوز DND
        // لو الإذن موجود. المعرّف اتغيّر لأن صوت/خصائص القناة بتتقفل بعد إنشائها.
        // بند م (٣١ ديسمبر): v4 — صوت القناة بقى نغمة تنبيه قصيرة بدل كليب pre_adhan
        // الطويل (الكليب كان بيتقرا كأنه أذان تاني قبل الأذان). المعرّف اتغيّر لأن صوت
        // القناة بيتقفل بعد إنشائها، فالتعديل على قناة موجودة مش بيسمع.
        // بلاغ محمد (١ يناير، ٥:٠٢ ص): «اقتربت صلاة الفجر» وصل بدون صوت على 3.0.0.
        // السبب: قناة v4 كانت بتاخد صوتها من **نغمة إشعارات النظام**
        // (RingtoneManager.getDefaultUri(TYPE_NOTIFICATION)) — ولو نغمة الإشعارات على الجهاز
        // «بدون» أو فاضية، القناة بتتقفل على الصمت للأبد (أندرويد مش بيسمح بتغيير صوت قناة).
        // v5: صوت القناة بقى كليب التطبيق نفسه (pre_adhan_*) على USAGE_ALARM، فالتنبيه
        // بيتكلم «اقتربت صلاة …» أوفلاين ومش معتمد على إعدادات الجهاز.
        // عيب مهم (مراجعة 3.0.66، بند ٥): القناة بتاخد setBypassDnd وقت الإنشاء بس، فلو
        // المستخدم إدا إذن عدم الإزعاج بعد أول تنبيه، التنبيه المسبق يفضل مكتوم. بنحط حالة
        // الإذن في المعرّف نفسه — قناة جديدة لما الحالة تتغيّر، من غير مسح قناة شغالة.
        val id = CHANNEL_PRE_ALERT + "_v7_" + prayer.key + (if (canBypassDnd(context)) "_d1" else "_d0")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            if (manager?.getNotificationChannel(id) == null) {
                val channel = android.app.NotificationChannel(
                    id,
                    localized.getString(R.string.pre_alert_title, localized.getString(prayer.labelRes)),
                    android.app.NotificationManager.IMPORTANCE_HIGH
                )
                channel.description = localized.getString(R.string.notify_pre_alert_channel_desc)
                channel.enableVibration(false)
                // نفس قاعدة الأذان والإقامة: التنبيه يوصل حتى لو الجهاز صامت، لو المستخدم
                // إدا إذن تجاوز عدم الإزعاج.
                channel.setBypassDnd(canBypassDnd(context))
                channel.lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                val attrs = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                // كليب التطبيق نفسه: «اقتربت صلاة الفجر/الظهر/…» — صوت مضمون على أي جهاز.
                // بند محمد (١ يناير): «قناة الإشعار صامتة والصوت من المشغّل» — التنبيه المسبق
                // بقى صوته من AlertPlayer، والقناة صامتة عشان مايبقاش فيه صوتين.
                channel.setSound(null, null)
                manager?.createNotificationChannel(channel)
            }
        }
        return id
    }

    /**
     * «قد قامت الصلاة»: التنبيه اللي بيقول إن الإقامة حان وقتها. نغمته من إعدادات الإقامة
     * (iqama_sound)، والقناة بتتعمل بالصوت ده لأن صوت القناة ثابت بعد إنشائها.
     */
    fun showIqama(context: Context, prayer: Prayer, adhanMillis: Long) {
        if (!canNotify(context)) return
        val localized = LocaleHelper.localized(context)
        // نفس الإعداد اللي المستخدم بيشغّله من المفتاح (iqamaTone)، مش مفتاح تاني مشغول
        val tone = Prefs.iqamaTone
        val channel = iqamaChannel(context, prayer, tone)
        val time = Instant.ofEpochMilli(adhanMillis).atZone(com.gprayer.app.core.Prefs.zone())
        val title = localized.getString(R.string.iqama_call_title)
        val text = localized.getString(
            R.string.iqama_call_text,
            localized.getString(prayer.labelRes),
            Formats.time(time, localized)
        )
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_gprayer)
            .setLargeIcon(NotificationHelper.largeIcon(context))
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(contentIntent(context))
        try {
            NotificationManagerCompat.from(context).notify(2300 + prayer.ordinal, builder.build())
        } catch (e: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }

    fun showPreAlert(context: Context, prayer: Prayer, atMillis: Long, minutes: Int) {
        if (!canNotify(context)) return
        val localized = LocaleHelper.localized(context)
        // SPEC: atMillis here is the adhan's own time, never the moment the reminder fires.
        val time = Instant.ofEpochMilli(atMillis).atZone(com.gprayer.app.core.Prefs.zone())
        // SPEC: the alert names the coming prayer itself - "the Fajr prayer is near" - and the
        // body carries the minutes and the clock time.
        // SPEC: the prayer's own name sits in the title, and the body is the adhan time alone.
        val title = localized.getString(R.string.pre_alert_title, localized.getString(prayer.labelRes))
        val text = localized.getString(
            R.string.pre_alert_text,
            Formats.time(time, localized),
            Digits.of(minutes)
        )
        // SPEC: nothing is playing at pre-alert time, so there is no stop button here. Tapping the
        // notification opens the app; the stop action belongs to the adhan notification only.
        // SPEC (محمد): تنبيه ما قبل الأذان بصوت: «اقتربت صلاة الفجر» … لكل صلاة كليبها
        // المدمج في res/raw (أوفلاين، مش TTS الجهاز). القناة بتتعمل لكل صلاة لأن صوت
        // القناة ثابت بعد إنشائها.
        val channel = preAlertChannel(context, prayer, localized)
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_gprayer)
            .setLargeIcon(NotificationHelper.largeIcon(context))
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setContentIntent(contentIntent(context))
        // الصوت من المشغّل (مقطع الصلاة نفسه)، والقناة صامتة.
        // الوضع المختار للصلاة بيتحكم: صامت = مفيش صوت ولا اهتزاز، اهتزاز = اهتزاز بس.
        if (AlertPlayer.soundAllowed(context, prayer)) {
            runCatching { AlertPlayer.playPreAlert(context, prayer) }
        } else {
            AlertPlayer.vibrateIfAsked(context, prayer)
        }
        try {
            NotificationManagerCompat.from(context).notify(2000 + prayer.ordinal, builder.build())
        } catch (e: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }


    /** The ongoing notification that owns the adhan playback service. */
    fun buildPlayback(context: Context, prayer: Prayer, atMillis: Long): Notification {
        val localized = LocaleHelper.localized(context)
        // SPEC: atMillis here is the adhan's own time, never the moment the reminder fires.
        val time = Instant.ofEpochMilli(atMillis).atZone(com.gprayer.app.core.Prefs.zone())
        val title = localized.getString(R.string.notify_prayer_title, localized.getString(prayer.labelRes))
        // قرار محمد (١١:٢٤): العنوان فيه اسم الصلاة، والسطر التاني **الوقت بس** — مفيش تكرار
        val text = Formats.time(time, localized)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val stop = PendingIntent.getBroadcast(
            context, 1,
            Intent(context, AlertReceiver::class.java).apply {
                action = Alerts.ACTION
                putExtra(Alerts.EXTRA_PRAYER, prayer.key)
                putExtra(Alerts.EXTRA_STAGE, "stop")
            },
            flags
        )
        return NotificationCompat.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(R.drawable.ic_stat_gprayer)
            .setLargeIcon(NotificationHelper.largeIcon(context))
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(contentIntent(context))
            .addAction(R.drawable.ic_action_stop, localized.getString(R.string.stop_adhan), stop)
            .build()
    }

    /** A quiet reminder that opens the reader: the daily portion, nothing more. */

    /** SPEC: an Islamic occasion, announced once, in the reader's language. */
    fun postOccasion(context: Context, occasion: String, extraLine: String? = null) {
        if (!canNotify(context)) return
        val localized = LocaleHelper.localized(context)
        val name = localized.getString(occasionLabel(occasion))
        val intent = android.app.PendingIntent.getActivity(
            context,
            7401,
            android.content.Intent(context, com.gprayer.app.ui.MainActivity::class.java),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            else android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(com.gprayer.app.R.drawable.ic_stat_gprayer)
            .setLargeIcon(NotificationHelper.largeIcon(context))
            .setContentTitle(localized.getString(R.string.occasion_notice_title, name))
            .setContentText(
                if (extraLine.isNullOrBlank()) localized.getString(R.string.occasion_notice_body)
                else localized.getString(R.string.occasion_notice_body) + "\n" + extraLine
            )
            .setStyle(
                androidx.core.app.NotificationCompat.BigTextStyle().bigText(
                    if (extraLine.isNullOrBlank()) localized.getString(R.string.occasion_notice_body)
                    else localized.getString(R.string.occasion_notice_body) + "\n" + extraLine
                )
            )
            .setAutoCancel(true)
            .setContentIntent(intent)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(7401, notification)
        } catch (e: SecurityException) {
            // Permission revoked between the check and the call.
        }
    }

    /** The name of an occasion, as the settings screen and the notification both show it. */
    fun occasionLabel(occasion: String): Int = when (occasion) {
        OccasionScheduler.RAMADAN -> R.string.occasion_ramadan
        OccasionScheduler.QADR -> R.string.occasion_qadr
        OccasionScheduler.EID_FITR -> R.string.occasion_eid_fitr
        OccasionScheduler.EID_ADHA -> R.string.occasion_eid_adha
        OccasionScheduler.ARAFAH -> R.string.occasion_arafah
        OccasionScheduler.ASHURA -> R.string.occasion_ashura
        OccasionScheduler.DHUL_HIJJAH -> R.string.occasion_dhul_hijjah
        OccasionScheduler.HIJRI_NEW_YEAR -> R.string.occasion_hijri_new_year
        else -> R.string.occasion_ramadan
    }

    fun showAlert(
        context: Context,
        prayer: Prayer,
        atMillis: Long,
        silent: Boolean = false,
        vibrateOnly: Boolean = false
    ) {
        if (!canNotify(context)) return
        try {
            NotificationManagerCompat.from(context)
                .notify(1000 + prayer.ordinal, buildAlert(context, prayer, atMillis, silent, vibrateOnly))
        } catch (e: SecurityException) {
            // Notification permission revoked between the check and the call.
        }
    }
}
