package com.gprayer.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.MushafImages
import com.gprayer.app.core.MushafParts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * بند ٢١ (من المراجعة): تنزيل صفحات المصحف كان في `Thread` مملوك لشاشة التنزيلات —
 * يقفل الشاشة يقفل التنزيل، ومفيش تقدّم برة الشاشة، وتنزيل ٦٠٤ صفحة كان ممكن يضيع.
 *
 * بقى شغل WorkManager فريد (unique work) بإشعار تقدّم في المقدمة:
 * - الصفحة بتتحفظ واحدة واحدة (fetchPage)، فالتنزيل قابل للاستكمال: أي تشغيل جديد
 *   بيتخطى الصفحات اللي على الجهاز ويكمّل الباقي.
 * - `ExistingWorkPolicy.KEEP` معناها ضغطة تانية على «نزّل» مش بتعمل نسخة تانية من الشغل.
 * - الإلغاء = cancelUniqueWork، والصفحات اللي نزلت بتفضل مكانها.
 */
class MushafDownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        const val UNIQUE = "mushaf-pages-download"
        const val KEY_PART = "part"
        const val KEY_FROM = "from"
        const val KEY_TO = "to"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"

        private const val CHANNEL = "mushaf_download"
        private const val NOTIFICATION_ID = 4711

        /**
         * `part = 0` معناها المصحف كله، وإلا جزء واحد. [from] و[to] (اختياريين) لأي مدى
         * صفحات — سورة مثلًا. الصور بقت ملف واحد كامل لكل صفحة، فمفيش نهاري/ليلي.
         */
        fun enqueue(context: Context, part: Int, from: Int = 0, to: Int = 0) {
            val request = OneTimeWorkRequestBuilder<MushafDownloadWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setInputData(workDataOf(KEY_PART to part, KEY_FROM to from, KEY_TO to to))
                .addTag(UNIQUE)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE, ExistingWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE)
        }

        /** حالة الشغل الحالية (أحدث WorkInfo) — الشاشة بتعرض منها التقدّم. */
        fun workInfo(context: Context) =
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkLiveData(UNIQUE)

        fun running(info: WorkInfo?): Boolean = info != null && !info.state.isFinished
    }

    override suspend fun doWork(): Result {
        val part = inputData.getInt(KEY_PART, 0)
        val from = inputData.getInt(KEY_FROM, 0)
        val to = inputData.getInt(KEY_TO, 0)
        val wanted = when {
            from in 1..MushafImages.PAGE_COUNT && to >= from -> from..to
            part <= 0 -> 1..MushafImages.PAGE_COUNT
            else -> MushafParts.pages(part)
        }

        // كل صفحة مش موجودة على الجهاز = شغلة واحدة. الصفحات المدمجة واللي نزلت قبل كده
        // بتتخطى، فإعادة التشغيل بتكمّل من مكانها بدل ما تبدأ من الأول.
        val todo = ArrayList<Int>()
        for (page in wanted) {
            if (!MushafImages.isBundled(page) && !MushafImages.isDownloaded(applicationContext, page)) {
                todo.add(page)
            }
        }
        if (todo.isEmpty()) return Result.success(workDataOf(KEY_DONE to 0, KEY_TOTAL to 0))

        runCatching { setForeground(foreground(0, todo.size)) }
        var done = 0
        for (page in todo) {
            if (isStopped) return Result.failure(workDataOf(KEY_DONE to done, KEY_TOTAL to todo.size))
            val ok = withContext(Dispatchers.IO) {
                MushafParts.fetchPage(applicationContext, page)
            }
            if (!ok) {
                // صفحة فشلت = التنزيل وقف، بس اللي نزل قبلها محفوظ والتشغيل الجاي بيكمّل.
                return Result.failure(workDataOf(KEY_DONE to done, KEY_TOTAL to todo.size))
            }
            done++
            setProgress(workDataOf(KEY_DONE to done, KEY_TOTAL to todo.size))
            runCatching { setForeground(foreground(done, todo.size)) }
        }
        return Result.success(workDataOf(KEY_DONE to done, KEY_TOTAL to todo.size))
    }

    private fun foreground(done: Int, total: Int): ForegroundInfo {
        val context = applicationContext
        ensureChannel(context)
        val percent = if (total > 0) (done * 100) / total else 0
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.downloads_section_pages))
            .setContentText(
                context.getString(
                    R.string.downloads_progress,
                    Digits.of(done.toString()),
                    Digits.of(total.toString())
                )
            )
            .setProgress(100, percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.downloads_section_pages),
                NotificationManager.IMPORTANCE_LOW
            ).apply { setShowBadge(false) }
        )
    }
}
