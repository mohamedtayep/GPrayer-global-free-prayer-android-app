package com.gprayer.app.notify

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gprayer.app.core.Prayer
import com.gprayer.app.core.PrayerMode
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.RecentLog
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * مسار احتياطي للأذان (بلاغ محمد ٣١ ديسمبر: «الصوت شغال بس مش بيأذن في وقته»).
 *
 * المنبّه الأساسي على setAlarmClock، ولو النظام أو الشركة (MIUI) قتلت العملية في لحظة
 * الرنّة، الأذان يضيع. الشغل ده بيتجدول لكل صلاة بعدها بدقيقتين، وبيقوم بحاجتين:
 * - لو الأذان اشتغل فعلاً (مسجّل في RecentLog) بيسكت من غير ما يعمل حاجة.
 * - لو مفيش أذان اتسجّل، بيشغّل الصوت مباشرة على STREAM_ALARM ويسجّل إنه هو اللي أنقذ الصلاة.
 * فلو المنبّه الأساسي نجح، الشغل ده بيمرّ كأنه مش موجود.
 */
class AdhanBackupWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val KEY_PRAYER = "prayer"
        private const val KEY_AT = "at"
        /** أقصى تأخير مقبول: لو الشغل قام بعد الأذان بساعة، مفيش فايدة منه. */
        private const val LATE_LIMIT_MINUTES = 45L

        /**
         * جدولة المسار الاحتياطي لأقرب يومين بس — كفاية لسدّ أي فجوة، ومش بيحمّل
         * WorkManager أسبوع كامل من الشغل.
         */
        fun schedule(context: Context, horizonDays: Int = 2) {
            Prefs.init(context)
            val manager = WorkManager.getInstance(context)
            val now = System.currentTimeMillis()
            val zone = Prefs.zone()
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            for (day in 0 until horizonDays) {
                val times = com.gprayer.app.core.TimesRepository.day(today.plusDays(day.toLong()))
                for (prayer in Prayer.five) {
                    val at = times.atOrNull(prayer)?.toInstant()?.toEpochMilli() ?: continue
                    if (at <= now) continue
                    val request = OneTimeWorkRequestBuilder<AdhanBackupWorker>()
                        .setInitialDelay(at + 90_000 - now, TimeUnit.MILLISECONDS)
                        .setConstraints(Constraints.NONE)
                        .setInputData(
                            androidx.work.workDataOf(
                                KEY_PRAYER to prayer.key,
                                KEY_AT to at
                            )
                        )
                        .build()
                    manager.enqueueUniqueWork(
                        "adhan_backup_" + prayer.key + "_" + at,
                        ExistingWorkPolicy.REPLACE,
                        request
                    )
                }
            }
        }
    }

    override suspend fun doWork(): Result {
        Prefs.init(applicationContext)
        val prayer = Prayer.fromKey(inputData.getString(KEY_PRAYER)) ?: return Result.success()
        val at = inputData.getLong(KEY_AT, 0L)
        if (at <= 0L) return Result.success()
        val now = System.currentTimeMillis()
        // متأخر جدًا؟ مفيش فايدة من أذان بعد الصلاة بساعة.
        if (now - at > TimeUnit.MINUTES.toMillis(LATE_LIMIT_MINUTES)) return Result.success()

        // الأذان الأساسي اشتغل؟ يبقى مفيش حاجة نعملها.
        val played = RecentLog.playedAdhan(applicationContext, prayer.key, at)
        if (played) return Result.success()

        // بند ٣(ب): نفس البوابة — الصلاة الصامتة مالهاش أذان في أي مسار.
        if (Prefs.prayerMode(prayer) != PrayerMode.ADHAN) return Result.success()
        // بند حرج (٢ يناير): نفس مسار الأصل — الخدمة هي اللي بتشغّل الصوت وبتحمل
        // wake lock؛ المشغّل المباشر آخر حل بس لو الخدمة اترفضت.
        runCatching { AdhanService.start(applicationContext, prayer, at) }
            .onFailure { runCatching { AdhanService.playDirect(applicationContext) } }
        runCatching {
            RecentLog.push(
                applicationContext,
                RecentLog.Entry(
                    RecentLog.KIND_ALARM,
                    prayer.key,
                    at.toInt(),
                    applicationContext.getString(prayer.labelRes),
                    "backup_worker"
                )
            )
        }
        return Result.success()
    }
}
