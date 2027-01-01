package com.gprayer.app.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.AudioLibrary
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.MushafParts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio
import com.gprayer.app.core.Storage
import com.gprayer.app.core.TafsirPack

/**
 * «التنزيلات»: the one screen for everything the app keeps on the device.
 *
 * SPEC (محمد): «مكان واحد مركزي للتنزيلات (تلاوات القرآن، صفحات المصحف، التفاسير، الكتب، الأذكار
 * الصوتية) — شاشة واحدة تعرض اللي اتنزّل واللي لسه، وحجم كل حاجة، وتتفتح من الإعدادات ومن
 * المكتبة ومن القارئ لنفس الشاشة». Four sections, in that order, then the space they take.
 */
class DownloadsActivity : BaseActivity() {

    // بند ٧ (3.0.0): الشاشة دي مش بترسم سهم بنفسها، وكانت من غير أي طريق رجوع على تليفون
    // مافيهوش زرار رجوع. السهم الموحّد بييجي من BaseActivity.
    override val showsBackArrow: Boolean = true

    private lateinit var palette: Palette
    private lateinit var column: LinearLayout
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var startButton: TextView
    private lateinit var stopButton: TextView
    private lateinit var pagesBlock: LinearLayout
    private lateinit var pagesStatus: TextView
    private lateinit var pagesProgress: ProgressBar
    private lateinit var pagesStop: TextView

    /** آخر حالة شغل لتنزيل الصفحات — عشان ما نعيدش رسم القائمة مع كل تحديث تقدّم. */
    private var lastPagesState: androidx.work.WorkInfo.State? = null

    @Volatile private var running = false

    private val night: Boolean get() = Prefs.theme != AppTheme.WHITE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(6f))
        }
        header.addView(TextView(this).apply {
            text = getString(R.string.downloads_title)
            textSize = 20f
            setTextColor(palette.text)
            Fonts.headline(this, this@DownloadsActivity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.setBackgroundColor(palette.bg)
        root.addView(header)

        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // air under the title, so the first row never sits flush against the header
            setPadding(dp(16f), dp(10f), dp(16f), dp(24f))
        }
        val scroll = ScrollView(this).apply { addView(column) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        build()
        // بند ٢١: التنزيل بقى شغل مستقل عن الشاشة — الشاشة بتتعلم بحالته من WorkManager،
        // فلو المستخدم قفل الشاشة أو رجع لها التنزيل مكمّل والتقدّم ظاهر.
        com.gprayer.app.notify.MushafDownloadWorker.workInfo(this).observe(this) { infos ->
            paintPagesWork(infos?.lastOrNull())
        }
    }

    private fun build() {
        column.removeAllViews()

        // ١) تلاوة القرآن (المجموعة الأولى)
        section(getString(R.string.downloads_section_audio))
        status = TextView(this).apply {
            textSize = 13.5f
            setTextColor(palette.muted)
            Fonts.body(this, this@DownloadsActivity)
            setPadding(0, dp(4f), 0, dp(8f))
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 114
            visibility = View.GONE
        }
        startButton = button(getString(R.string.downloads_start)) { startDownload() }
        stopButton = button(getString(R.string.downloads_stop)) { stopDownload() }.apply { visibility = View.GONE }
        column.addView(row(getString(R.string.downloads_reader), currentReaderName()) { pickReader() })
        column.addView(status)
        column.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8f)))
        column.addView(startButton)
        // ثلاثة مستويات: المصحف كامل، جزء، سورة — وكل واحد بحجمه قبل ما يبدأ
        column.addView(row(getString(R.string.downloads_level_all), estimateLabel(0)) { confirmAudio(0) })
        column.addView(row(getString(R.string.downloads_level_juz), "") { pickJuz() })
        column.addView(row(getString(R.string.downloads_level_surah), "") { pickSurah() })
        column.addView(stopButton)
        column.addView(row(getString(R.string.downloads_delete), "") { confirmDelete() })

        // ٢) صفحات المصحف
        section(getString(R.string.downloads_section_pages))
        pagesBlock = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        column.addView(pagesBlock)
        pagesStatus = TextView(this).apply {
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(0, dp(2f), 0, dp(4f))
            Fonts.body(this, this@DownloadsActivity)
            visibility = View.GONE
        }
        pagesProgress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        pagesStop = button(getString(R.string.downloads_stop)) {
            com.gprayer.app.notify.MushafDownloadWorker.cancel(this)
        }.apply { visibility = View.GONE }
        paintPages()

        // ٣) تنزيلات أخرى — التفاسير والكتب في مجموعة واحدة
        section(getString(R.string.downloads_section_other))
        column.addView(
            row(
                getString(R.string.downloads_tafsir_pack),
                getString(
                    R.string.downloads_tafsir_state,
                    Digits.of(TafsirPack.tafsirCount(this).toString()),
                    Digits.of(TafsirPack.asbabCount(this).toString())
                )
            )
        )

        column.addView(
            row(
                getString(R.string.downloads_books_pack),
                getString(R.string.downloads_books_state)
            )
        )

        // المساحة — بند ٣٣ (3.0.0): شريط مساحة بيبيّن المستخدم من إجمالي المساحة،
        // وتحته السطر اللي كان موجود بالحجم و-Free.
        val used = Storage.appBytes(this)
        val free = Storage.freeBytes(this)
        val totalSpace = (used + free).coerceAtLeast(1L)
        column.addView(
            ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = ((used * 100L) / totalSpace).toInt().coerceIn(0, 100)
                progressTintList = android.content.res.ColorStateList.valueOf(palette.gold)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(palette.divider)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8f)).apply {
                topMargin = dp(18f)
            }
        )
        column.addView(TextView(this).apply {
            text = getString(
                R.string.downloads_space,
                Storage.sizeText(this@DownloadsActivity, used),
                Storage.sizeText(this@DownloadsActivity, free)
            )
            textSize = 12.5f
            setTextColor(palette.muted)
            setPadding(0, dp(18f), 0, 0)
            Fonts.body(this, this@DownloadsActivity)
        })

        refresh()
    }

    private fun paintPages() {
        pagesBlock.removeAllViews()
        val ready = MushafParts.readyCount(this, night)
        pagesBlock.addView(button(getString(R.string.mushaf_parts_all)) { confirmPages(0) })
        pagesBlock.addView(pagesStatus)
        pagesBlock.addView(
            pagesProgress,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8f)).apply {
                topMargin = dp(2f)
                bottomMargin = dp(2f)
            }
        )
        pagesBlock.addView(pagesStop)
        pagesBlock.addView(TextView(this).apply {
            text = getString(
                R.string.mushaf_parts_ready,
                Digits.of(ready.toString()),
                Digits.of(MushafParts.PART_COUNT.toString())
            )
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(0, dp(2f), 0, dp(6f))
            Fonts.body(this, this@DownloadsActivity)
        })
        for (part in 1..MushafParts.PART_COUNT) {
            val done = MushafParts.isReady(this, part, night)
            pagesBlock.addView(
                row(
                    getString(
                        R.string.mushaf_part_row,
                        Digits.of(part.toString()),
                        Digits.of(MushafParts.firstPage(part).toString()),
                        Digits.of(MushafParts.lastPage(part).toString())
                    ),
                    if (done) getString(R.string.mushaf_part_ready)
                    else getString(R.string.mushaf_part_size, MushafParts.sizeLabel(MushafParts.sizeBytes(this, part, night)))
                ) { confirmPages(part) }
            )
        }
    }

    /**
     * قبل التنزيل: صورة صفحة حقيقية من الثيم، واختيار نهاري/ليلي، والحجم قبل أي بايت.
     * SPEC (محمد): «معاينة شكل الصفحة الفعلي… والحجم يتحدّث لوحده لما يغيّر الثيم».
     */
    private fun confirmPages(part: Int) {
        val state = booleanArrayOf(Prefs.mushafDownloadNight)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(14f), dp(18f), dp(4f))
        }
        val preview = android.widget.ImageView(this).apply {
            adjustViewBounds = true
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        }
        box.addView(preview, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(320f)))
        val size = TextView(this).apply {
            textSize = 14f
            setTextColor(palette.text)
            setPadding(0, dp(10f), 0, dp(6f))
            Fonts.body(this, this@DownloadsActivity)
        }
        box.addView(size)
        val pick = android.widget.RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
        val day = android.widget.RadioButton(this).apply { text = getString(R.string.mushaf_parts_day); id = android.view.View.generateViewId() }
        val nightButton = android.widget.RadioButton(this).apply { text = getString(R.string.mushaf_parts_night); id = android.view.View.generateViewId() }
        pick.addView(day)
        pick.addView(nightButton)
        pick.check(if (state[0]) nightButton.id else day.id)
        box.addView(pick)

        fun refresh() {
            val dark = state[0]
            preview.setImageDrawable(
                runCatching {
                    val name = if (dark) "mushaf/p1dark.png" else "mushaf/p1.png"
                    android.graphics.drawable.BitmapDrawable(
                        resources,
                        android.graphics.BitmapFactory.decodeStream(assets.open(name))
                    )
                }.getOrNull()
            )
            val bytes = if (part == 0) {
                (1..MushafParts.PART_COUNT)
                    .filterNot { MushafParts.isReady(this, it, dark) }
                    .sumOf { MushafParts.sizeBytes(this, it, dark) }
            } else MushafParts.sizeBytes(this, part, dark)
            size.text = if (part == 0) {
                getString(
                    R.string.dl_line_pages_all,
                    getString(if (dark) R.string.mushaf_parts_night else R.string.mushaf_parts_day),
                    MushafParts.sizeLabel(bytes)
                )
            } else {
                getString(
                    R.string.dl_line_pages,
                    getString(if (dark) R.string.mushaf_parts_night else R.string.mushaf_parts_day),
                    Digits.of(part.toString()),
                    MushafParts.sizeLabel(bytes)
                )
            }
        }
        pick.setOnCheckedChangeListener { _, checked ->
            state[0] = checked == 2
            Prefs.mushafDownloadNight = state[0]
            refresh()
        }
        refresh()

        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.mushaf_confirm_title)
            .setView(box)
            .setPositiveButton(
                if (part == 0) getString(R.string.mushaf_parts_all)
                else getString(R.string.mushaf_part_download, Digits.of(part.toString()))
            ) { _, _ ->
                Prefs.mushafDownloadNight = state[0]
                startPagesWork(part, state[0])
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    /**
     * بند ٢١: التنزيل مابقاش في Thread مملوك للشاشة. الشغل بيتبعت لـWorkManager
     * (unique work + إشعار تقدّم)، والصفحات بتتحفظ واحدة واحدة فالتنزيل قابل للاستكمال.
     * `part = 0` = المصحف كله.
     */
    private fun startPagesWork(part: Int, dark: Boolean) {
        com.gprayer.app.notify.MushafDownloadWorker.enqueue(this, part, dark)
        pagesStatus.visibility = View.VISIBLE
        pagesProgress.visibility = View.VISIBLE
        pagesStop.visibility = View.VISIBLE
        pagesStatus.text = if (part == 0) {
            getString(R.string.mushaf_parts_all)
        } else {
            getString(R.string.mushaf_parts_working, Digits.of(part.toString()))
        }
    }

    /** رسم حالة شغل التنزيل: شغال = تقدّم، خلص = تحديث القايمة، فشل = سبب معروف. */
    private fun paintPagesWork(info: androidx.work.WorkInfo?) {
        if (!::pagesProgress.isInitialized) return
        val state = info?.state
        if (com.gprayer.app.notify.MushafDownloadWorker.running(info)) {
            val done = info?.progress?.getInt(com.gprayer.app.notify.MushafDownloadWorker.KEY_DONE, 0) ?: 0
            val total = info?.progress?.getInt(com.gprayer.app.notify.MushafDownloadWorker.KEY_TOTAL, 0) ?: 0
            pagesStatus.visibility = View.VISIBLE
            pagesProgress.visibility = View.VISIBLE
            pagesStop.visibility = View.VISIBLE
            pagesProgress.max = total.coerceAtLeast(1)
            pagesProgress.progress = done
            if (total > 0) {
                pagesStatus.text = getString(
                    R.string.downloads_progress,
                    Digits.of(done.toString()),
                    Digits.of(total.toString())
                )
            }
            lastPagesState = state
            return
        }
        pagesStatus.visibility = View.GONE
        pagesProgress.visibility = View.GONE
        pagesStop.visibility = View.GONE
        if (state == lastPagesState) return
        lastPagesState = state
        if (state == androidx.work.WorkInfo.State.SUCCEEDED || state == androidx.work.WorkInfo.State.FAILED) {
            val done = info?.progress?.getInt(com.gprayer.app.notify.MushafDownloadWorker.KEY_DONE, 0) ?: 0
            if (state == androidx.work.WorkInfo.State.FAILED && done > 0) {
                status.text = getString(R.string.mushaf_download_failed)
            }
            paintPages()
            refresh()
        }
    }

    private fun section(title: String) {
        column.addView(TextView(this).apply {
            text = title
            textSize = 14f
            setTextColor(palette.gold)
            setPadding(0, dp(16f), 0, dp(6f))
            Fonts.body(this, this@DownloadsActivity, isBold = true)
        })
    }

    private fun refresh() {
        val state = AudioLibrary.state(this, Prefs.quranReciter)
        status.text = getString(
            R.string.downloads_state,
            Digits.of(state.downloaded),
            Digits.of(state.total),
            AudioLibrary.sizeLabel(this, state.bytes)
        )
        progress.max = state.total.coerceAtLeast(1)
        progress.progress = state.downloaded
    }

    private fun currentReaderName(): String =
        QuranAudio.displayName(this, QuranAudio.reciter(this, Prefs.quranReciter))

    private fun pickReader() {
        // بند ٨٧: القراء الناقصين مايظهروش في قايمة التنزيل كمان — تنزيل مجموعة ناقصة
        // بيخلي التلاوة تقف عند أول سورة مش موجودة.
        val readers = QuranAudio.reciters(this).filter { it.complete }
        val counts = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>()
        Thread {
            for (reciter in readers) {
                val state = AudioLibrary.state(this, reciter.code)
                counts[reciter.code] = state.downloaded to state.total
            }
            runOnUiThread { if (!isFinishing) showReaderList(readers, counts) }
        }.apply { isDaemon = true }.start()
    }

    private fun showReaderList(readers: List<QuranAudio.Reciter>, counts: Map<String, Pair<Int, Int>>) {
        val labels = readers.map { reciter ->
            val (done, total) = counts[reciter.code] ?: (0 to 114)
            val base = QuranAudio.displayName(this, reciter) + " · " + Digits.of(done) + "/" + Digits.of(total)
            if (reciter.downloadable) base else base + " · " + getString(R.string.downloads_unavailable)
        }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.downloads_reader)
            .setItems(labels) { _, which ->
                val chosen = readers[which]
                if (!chosen.downloadable) {
                    android.widget.Toast.makeText(
                        this,
                        getString(R.string.downloads_unavailable_note, QuranAudio.displayName(this, chosen)),
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return@setItems
                }
                Prefs.quranReciter = chosen.code
                build()
            }
            .show()
    }

    /** الحجم المتوقع للي لسه — للمصحف كامل أو لجزء أو لسورة. */
    private fun estimateLabel(juz: Int): String = runCatching {
        val missing = AudioLibrary.estimatedMissingBytes(this, Prefs.quranReciter)
        if (juz == 0) AudioLibrary.sizeLabel(this, missing) else AudioLibrary.sizeLabel(this, missing / 30)
    }.getOrDefault("")

    private fun confirmAudio(juz: Int) {
        val estimate = if (juz == 0) AudioLibrary.estimatedMissingBytes(this, Prefs.quranReciter)
        else AudioLibrary.estimatedMissingBytes(this, Prefs.quranReciter) / 30
        val free = AudioLibrary.freeBytes(this)
        val what = if (juz == 0) {
            getString(R.string.dl_line_audio_all, currentReaderName(), AudioLibrary.sizeLabel(this, estimate))
        } else {
            getString(R.string.dl_line_audio_juz, currentReaderName(), Digits.of(juz.toString()), AudioLibrary.sizeLabel(this, estimate))
        }
        val message = if (free in 1 until estimate) {
            what + "\n" + getString(R.string.downloads_space_warning, AudioLibrary.sizeLabel(this, estimate), AudioLibrary.sizeLabel(this, free))
        } else {
            what
        }
        android.app.AlertDialog.Builder(this)
            .setMessage(message)
            .setPositiveButton(R.string.downloads_start) { _, _ -> runDownload(juz) }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun pickSurah() {
        val names = (1..114).map { com.gprayer.app.core.QuranMeta.name(it) }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.downloads_level_surah)
            .setItems(names) { _, which -> confirmSurah(which + 1) }
            .show()
    }

    private fun confirmSurah(surah: Int) {
        val code = Prefs.quranReciter
        val perSurah = (AudioLibrary.estimatedMissingBytes(this, code) / 114).coerceAtLeast(1)
        android.app.AlertDialog.Builder(this)
            .setMessage(
                getString(
                    R.string.dl_line_audio_surah,
                    currentReaderName(),
                    com.gprayer.app.core.QuranMeta.name(surah),
                    AudioLibrary.sizeLabel(this, perSurah)
                )
            )
            .setPositiveButton(R.string.downloads_start) { _, _ ->
                running = true
                Thread {
                    AudioLibrary.downloadSurah(this, code, surah)
                    runOnUiThread { running = false; refresh() }
                }.apply { isDaemon = true }.start()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun pickJuz() {
        val labels = (1..30).map { Digits.of(it) }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.downloads_juz_pick)
            .setItems(labels) { _, which -> startDownload(juz = which + 1) }
            .show()
    }

    private fun startDownload(juz: Int = 0) {
        if (running) return
        val state = AudioLibrary.state(this, Prefs.quranReciter)
        val missing = (state.total - state.downloaded).coerceAtLeast(0)
        if (missing > 0) {
            val estimate = AudioLibrary.estimatedMissingBytes(this, Prefs.quranReciter)
            val free = AudioLibrary.freeBytes(this)
            val message = if (free in 1 until estimate) {
                getString(R.string.downloads_space_warning, AudioLibrary.sizeLabel(this, estimate), AudioLibrary.sizeLabel(this, free))
            } else {
                getString(R.string.downloads_size_confirm, AudioLibrary.sizeLabel(this, estimate))
            }
            android.app.AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton(R.string.downloads_start) { _, _ -> runDownload(juz) }
                .setNegativeButton(R.string.close, null)
                .show()
            return
        }
        runDownload(juz)
    }

    private fun runDownload(juz: Int) {
        if (running) return
        running = true
        startButton.visibility = View.GONE
        stopButton.visibility = View.VISIBLE
        progress.visibility = View.VISIBLE
        AudioLibrary.resetCancel()
        val code = Prefs.quranReciter
        Thread {
            val summary = if (juz > 0) AudioLibrary.downloadJuz(this, code, juz) { done, total ->
                runOnUiThread {
                    progress.max = total
                    progress.progress = done
                    status.text = getString(R.string.downloads_progress, Digits.of(done), Digits.of(total))
                }
            } else AudioLibrary.downloadAll(this, code) { done, total ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    progress.max = total
                    progress.progress = done
                    status.text = getString(R.string.downloads_progress, Digits.of(done), Digits.of(total))
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                running = false
                startButton.visibility = View.VISIBLE
                stopButton.visibility = View.GONE
                refresh()
                if (summary.failed > 0) {
                    status.text = getString(
                        R.string.downloads_failed,
                        Digits.of(summary.failed),
                        reasonText(summary.reason)
                    )
                }
            }
        }.apply { isDaemon = true }.start()
    }

    private fun reasonText(raw: String): String = when {
        raw.startsWith("network") -> getString(R.string.download_reason_network)
        raw.startsWith("http") -> getString(R.string.download_reason_http, raw.substringAfter("http ").trim())
        raw.startsWith("disk") -> getString(R.string.download_reason_disk)
        raw.startsWith("not_audio") -> getString(R.string.download_reason_audio)
        raw.startsWith("no_address") -> getString(R.string.download_reason_address)
        else -> raw
    }

    private fun stopDownload() {
        AudioLibrary.cancel()
        status.text = getString(R.string.downloads_stopping)
    }

    private fun confirmDelete() {
        val state = AudioLibrary.state(this, Prefs.quranReciter)
        android.app.AlertDialog.Builder(this)
            .setMessage(getString(R.string.downloads_delete_confirm, AudioLibrary.sizeLabel(this, state.bytes)))
            .setPositiveButton(R.string.bookmark_remove) { _, _ ->
                Thread {
                    AudioLibrary.deleteAll(this, Prefs.quranReciter)
                    runOnUiThread { if (!isFinishing) refresh() }
                }.apply { isDaemon = true }.start()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun row(title: String, sub: String, onTap: (() -> Unit)? = null): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52f)
            // «مش عايز مفاتيح/صفوف مش شغالة»: الصف اللي مالهوش أكشن مابيبقاش قابل للضغط،
            // فمافيش إحساس كدب إن فيه حاجة هتحصل.
            isClickable = onTap != null
            onTap?.let { action -> setOnClickListener { action() } }
        }
        wrap.addView(TextView(this).apply {
            text = title
            textSize = 14.5f
            setTextColor(palette.text)
            Fonts.body(this, this@DownloadsActivity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        wrap.addView(TextView(this).apply {
            text = sub
            textSize = 12.5f
            setTextColor(palette.muted)
            gravity = Gravity.END
            Fonts.body(this, this@DownloadsActivity)
        })
        return wrap
    }

    private fun button(label: String, onTap: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 14f
        gravity = Gravity.CENTER
        setTextColor(palette.gold)
        setPadding(0, dp(12f), 0, dp(12f))
        isClickable = true
        setOnClickListener { onTap() }
        Fonts.body(this, this@DownloadsActivity)
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
