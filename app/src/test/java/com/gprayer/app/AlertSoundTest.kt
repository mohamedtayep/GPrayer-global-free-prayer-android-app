package com.gprayer.app

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.NotificationHelper
import com.gprayer.app.notify.PrayerAlarmScheduler
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZonedDateTime

/** تنبيهات الصوت: الفجر بكرة، صوت ما قبل الأذان، والإقامة. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AlertSoundTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun alarmsAndChannels() {
        Prefs.init(context)
        Prefs.notificationsEnabled = true
        Prefs.preAlertMinutes = 10
        for (p in Prayer.five) Prefs.setNotifyFor(p, true)

        // خطة مكتوبة الساعة ٨ صباحًا: وقت تنبيه الفجر النهارده عدّى، فالمطلوب إن بكرة يتخطّط
        val now = ZonedDateTime.now(Prefs.zone()).withHour(8).withMinute(0).withSecond(0).withNano(0)
        val plan = PrayerAlarmScheduler.planned(context, now)
        val pres = plan.filter { it.pre }
        val iqamas = plan.filter { it.iqama }
        val fajrTomorrow = pres.filter { it.prayer == Prayer.FAJR }
        println("ALERT plan=" + plan.size + " pre=" + pres.size + " iqama=" + iqamas.size)
        println("ALERT preDays=" + pres.map { java.time.Instant.ofEpochMilli(it.atMillis).atZone(Prefs.zone()).toLocalDate() }.distinct())
        println("ALERT fajrPres=" + fajrTomorrow.size)
        println("ALERT iqamaPrayers=" + iqamas.map { it.prayer.key }.distinct())
        println("ALERT iqamaAfterAdhan=" + iqamas.map {
            val adhan = java.time.Instant.ofEpochMilli(it.atMillis).atZone(Prefs.zone())
            adhan.toString()
        }.take(2))

        // الأصوات: القنوات لازم تكون بصوت مش صامتة
        val manager = context.getSystemService(NotificationManager::class.java)
        NotificationHelper.showPreAlert(context, Prayer.FAJR, System.currentTimeMillis() + 600000, 10)
        NotificationHelper.showIqama(context, Prayer.FAJR, System.currentTimeMillis())
        for (id in listOf("prayer_pre_alert_v2_fajr")) {
            val ch = manager.getNotificationChannel(id)
            println("ALERT channel " + id + " exists=" + (ch != null) + " sound=" + (ch?.sound ?: "NULL") +
                " importance=" + (ch?.importance ?: -1))
        }
        val ids = manager.notificationChannels.map { it.id }
        println("ALERT channels=" + ids.joinToString(","))
        val iq = ids.firstOrNull { it.startsWith("iqama_v2_") }
        val iqCh = iq?.let { manager.getNotificationChannel(it) }
        println("ALERT iqamaChannel=" + iq + " sound=" + (iqCh?.sound ?: "NULL") + " importance=" + (iqCh?.importance ?: -1))
    }
}
