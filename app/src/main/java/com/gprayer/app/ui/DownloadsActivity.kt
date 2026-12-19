package com.gprayer.app.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AudioLibrary
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranAudio

/**
 * SPEC: the recitations are downloaded from one place, not surah by surah.
 *
 * The screen names the reader, says how much of the mushaf is already here and how much space it
 * takes, downloads the whole thing with a counter and a stop button, and can free the space
 * again. Everything it knows comes from [AudioLibrary], the same object the player asks.
 */
class DownloadsActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var column: LinearLayout
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var startButton: TextView
    private lateinit var stopButton: TextView

    @Volatile private var running = false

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
            setPadding(dp(12f), dp(14f), dp(12f), dp(10f))
        }
        // The way back is the base screen's own row: a second arrow here read as two ways out.
        header.addView(TextView(this).apply {
            text = getString(R.string.downloads_title)
            textSize = 20f
            setTextColor(palette.text)
            Fonts.headline(this, this@DownloadsActivity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8f) })
        root.addView(header)

        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), 0, dp(16f), dp(16f))
        }
        status = TextView(this).apply {
            textSize = 14f
            setTextColor(palette.muted)
            Fonts.body(this, this@DownloadsActivity)
            setPadding(0, dp(6f), 0, dp(10f))
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 114
            visibility = View.GONE
        }
        startButton = button(getString(R.string.downloads_start)) { startDownload() }
        stopButton = button(getString(R.string.downloads_stop)) { stopDownload() }.apply {
            visibility = View.GONE
        }

        column.addView(row(getString(R.string.downloads_reader), currentReaderName()) { pickReader() })
        column.addView(status)
        column.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10f)))
        column.addView(startButton)
        column.addView(button(getString(R.string.downloads_juz)) { pickJuz() })
        column.addView(stopButton)
        column.addView(row(getString(R.string.downloads_delete), "") { confirmDelete() })
        root.addView(column, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun currentReaderName(): String =
        AudioLibrary.reader(this, Prefs.quranReciter)?.arabic?.takeIf { it.isNotBlank() }
            ?: getString(R.string.downloads_reader)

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

    private fun pickReader() {
        val readers = QuranAudio.reciters(this)
        // Sizes are read off the main thread: a reader with a hundred files is a hundred stat calls.
        val counts = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Int>>()
        Thread {
            for (reciter in readers) {
                val state = AudioLibrary.state(this, reciter.code)
                counts[reciter.code] = state.downloaded to state.total
            }
            runOnUiThread { if (!isFinishing) showReaderList(readers, counts) }
        }.apply { isDaemon = true }.start()
    }

    private fun showReaderList(
        readers: List<QuranAudio.Reciter>,
        counts: Map<String, Pair<Int, Int>>
    ) {
        val labels = readers.map { reciter ->
            val (done, total) = counts[reciter.code] ?: (0 to 114)
            val base = reciter.arabic + " · " + Digits.of(done) + "/" + Digits.of(total)
            if (reciter.downloadable) base else base + " · " + getString(R.string.downloads_unavailable)
        }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.downloads_reader)
            .setItems(labels) { _, which ->
                val chosen = readers[which]
                if (!chosen.downloadable) {
                    android.widget.Toast.makeText(
                        this,
                        getString(R.string.downloads_unavailable_note, chosen.arabic),
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return@setItems
                }
                Prefs.quranReciter = chosen.code
                refresh()
            }
            .show()
    }

    private fun pickJuz() {
        val labels = (1..30).map { com.gprayer.app.core.Digits.of(it) }.toTypedArray()
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.downloads_juz_pick)
            .setItems(labels) { _, which -> startDownload(juz = which + 1) }
            .show()
    }

    private fun startDownload(juz: Int = 0) {
        if (running) return
        // SPEC: «الواي فاي بس» — said before the bytes, with a way to go ahead on purpose.
        if (!AudioLibrary.mayDownload(this)) {
            android.app.AlertDialog.Builder(this)
                .setMessage(R.string.downloads_wifi_only_note)
                .setPositiveButton(R.string.continue_yes) { _, _ -> startDownloadAnyway(juz) }
                .setNegativeButton(R.string.cancel, null)
                .show()
            return
        }
        startDownloadAnyway(juz)
    }

    private fun startDownloadAnyway(juz: Int = 0) {
        if (running) return
        // A warning before the bytes, not after: the estimate is from what is already here.
        val state = AudioLibrary.state(this, Prefs.quranReciter)
        val missing = (state.total - state.downloaded).coerceAtLeast(0)
        if (missing > 0) {
            val estimate = AudioLibrary.estimatedMissingBytes(this, Prefs.quranReciter)
            val free = AudioLibrary.freeBytes(this)
            val message = if (free in 1 until estimate) {
                getString(
                    R.string.downloads_space_warning,
                    AudioLibrary.sizeLabel(this, estimate),
                    AudioLibrary.sizeLabel(this, free)
                )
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
                    status.text = getString(
                        R.string.downloads_progress,
                        Digits.of(done),
                        Digits.of(total)
                    )
                }
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                running = false
                startButton.visibility = View.VISIBLE
                stopButton.visibility = View.GONE
                refresh()
                // A failure is never silent: the reason is shown, with what to do about it.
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

    /** The downloader's own reason, in words a reader can act on. */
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

    private fun row(title: String, sub: String, onTap: () -> Unit): View {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56f)
            setPadding(0, dp(14f), 0, dp(14f))
            isClickable = true
            setOnClickListener { onTap() }
        }
        wrap.addView(TextView(this).apply {
            text = title
            textSize = 16f
            setTextColor(palette.text)
            Fonts.body(this, this@DownloadsActivity)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (sub.isNotBlank()) {
            wrap.addView(TextView(this).apply {
                text = sub
                textSize = 13f
                setTextColor(palette.gold)
                Fonts.body(this, this@DownloadsActivity)
            })
        }
        return wrap
    }

    private fun button(label: String, onTap: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(palette.card)
        setPadding(0, dp(14f), 0, dp(14f))
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(14f).toFloat()
            setColor(palette.gold)
        }
        isClickable = true
        Fonts.body(this, this@DownloadsActivity, isBold = true)
        setOnClickListener { onTap() }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10f) }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
