package com.gprayer.app.notify

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.RecentLog
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * بلاغ محمد (١ يناير ٥:٣٢): «الإقامة مشتغلتش ولا طلعت أي إشعار».
 *
 * الإقامة بقت على مسار setAlarmClock زي الأذان، وده مسار الشغل ده: مسار احتياطي بيتجدول
 * بعد وقت الإقامة بدقيقتين ونص. لو مفيش أثر إن الإقامة طلعت (`iqama_fired` في RecentLog)،
 * بيطلعها هو — فالإقامة مش بتضيع لو النظام أو الشركة قتلت المنبّه الأساسي.
 */
class IqamaBackupWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val KEY_PRAYER = "prayer"
        private const val KEY_AT = "at"

        /** جدولة المسار الاحتياطي لأقرب يومين — كفاية لسدّ أي فجوة. */
        fun schedule(context: Context, horizonDays: Int = 2) {
            Prefs.init(context)
            val manager = WorkManager.getInstance(context)
            val now = System.currentTimeMillis()
            val zone = Prefs.zone()
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            for (day in 0 until horizonDays) {
                val times = com.gprayer.app.core.TimesRepository.day(today.plusDays(day.toLong()))
                Prayer.five.forEachIndexed { index, prayer ->
                    val minutes = Prefs.iqamaFor(index)
                    if (minutes <= 0) return@forEachIndexed
                    val adhan = times.atOrNull(prayer)?.toInstant()?.toEpochMilli() ?: return@forEachIndexed
                    val at = adhan + minutes * 60_000L
                    if (at <= now) return@forEachIndexed
                    val request = OneTimeWorkRequestBuilder<IqamaBackupWorker>()
                        .setInitialDelay(at + 150_000L - now, TimeUnit.MILLISECONDS)
                        .setConstraints(Constraints.NONE)
                        .setInputData(workDataOf(KEY_PRAYER to prayer.key, KEY_AT to at))
                        .build()
                    manager.enqueueUniqueWork(
                        "iqama-backup-" + prayer.key + "-" + at,
                        ExistingWorkPolicy.KEEP,
                        request
                    )
                }
            }
        }
    }

    override suspend fun doWork(): Result {
        val key = inputData.getString(KEY_PRAYER) ?: return Result.success()
        val at = inputData.getLong(KEY_AT, 0L)
        if (at <= 0L) return Result.success()
        val prayer = Prayer.fromKey(key) ?: return Result.success()
        // طلعت فعلاً؟ مفيش حاجة نعملها.
        val fired = RecentLog.all(applicationContext).any {
            it.kind == RecentLog.KIND_ALARM && it.a == prayer.key &&
                it.b == at.toInt() && it.subtitle == "iqama_fired"
        }
        if (fired) return Result.success()
        if (!Prefs.notificationsEnabled || Prefs.iqamaTone == "none") return Result.success()
        runCatching { NotificationHelper.showIqama(applicationContext, prayer, at) }
        // قرار محمد (١ يناير): الاحتياطي لازم يعمل نفس شغل الأصل — إشعار **وصوت**.
        // القناة نفسها صامتة، فالصوت بيطلع من AlertPlayer زي المسار الأساسي بالظبط،
        // و`iqama_fired` فوق هو اللي بيمنع التكرار لو الأصل كان اشتغل.
        if (AlertPlayer.soundAllowed(applicationContext, prayer)) {
            runCatching { AlertPlayer.playIqama(applicationContext, Prefs.iqamaTone) }
        } else {
            AlertPlayer.vibrateIfAsked(applicationContext, prayer)
        }
        runCatching {
            RecentLog.push(
                applicationContext,
                RecentLog.Entry(
                    RecentLog.KIND_ALARM, prayer.key, at.toInt(), prayer.key, "iqama_rescued"
                )
            )
        }
        return Result.success()
    }
}
