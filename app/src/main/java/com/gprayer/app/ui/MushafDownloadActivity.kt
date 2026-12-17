package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.MushafPages
import com.gprayer.app.core.Palette

/**
 * The one screen in the app that uses the network: the mushaf pages are fetched once,
 * checked against their published hashes, and kept on the device for good.
 */
class MushafDownloadActivity : BaseActivity() {

    private lateinit var bar: ProgressBar
    private lateinit var status: TextView
    private lateinit var button: TextView
    private lateinit var downloader: MushafPages.Downloader
    private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (MushafPages.isReady(this)) {
            openReader()
            return
        }
        setContentView(R.layout.activity_mushaf_download)
        val palette = Palette.of(this)
        applyPaletteToStatusBar()
        bar = findViewById(R.id.downloadBar)
        status = findViewById(R.id.downloadStatus)
        button = findViewById(R.id.downloadButton)
        Fonts.headline(findViewById(R.id.downloadTitle), this)
        Fonts.body(findViewById(R.id.downloadBody), this)
        Fonts.body(status, this)
        Fonts.body(button, this, true)
        status.setTextColor(palette.text)
        downloader = MushafPages.Downloader(this)
        button.setOnClickListener { if (running) cancel() else start() }
        val have = MushafPages.downloadedBytes(this)
        if (have > 0) status.text = getString(R.string.mushaf_download_progress, mb(have), mb(MushafPages.SIZE_MB * 1024L * 1024L))
    }

    private fun start() {
        running = true
        button.setText(R.string.mushaf_download_cancel)
        bar.visibility = View.VISIBLE
        val startedAt = System.currentTimeMillis()
        downloader.onProgress = { done, total ->
            runOnUiThread {
                if (total > 0) bar.progress = done * 100 / total
                val seconds = ((System.currentTimeMillis() - startedAt) / 1000).coerceAtLeast(1)
                val perSecond = done.toDouble() / seconds
                val remaining = if (perSecond > 0) ((total - done) / perSecond).toInt() else 0
                status.text = getString(
                    R.string.mushaf_pages_progress_detail,
                    done.toString(), total.toString(),
                    String.format(java.util.Locale.US, "%.1f", perSecond),
                    mb(remaining * 220L * 1024L)
                )
            }
        }
        Thread {
            val ok = downloader.run()
            runOnUiThread {
                running = false
                if (ok && MushafPages.isReady(this)) {
                    status.text = getString(R.string.mushaf_download_done)
                    bar.progress = 100
                    button.setText(R.string.mushaf_download_start)
                    button.postDelayed({ openReader() }, 600)
                } else {
                    val reason = when (downloader.lastError) {
                        "hash" -> getString(R.string.mushaf_download_error_network)
                        else -> getString(R.string.mushaf_download_error_network)
                    }
                    status.text = getString(R.string.mushaf_download_failed) + "\n" + reason
                    button.setText(R.string.mushaf_download_start)
                }
            }
        }.start()
    }

    private fun cancel() {
        downloader.cancelled = true
        running = false
        button.setText(R.string.mushaf_download_start)
        status.text = getString(R.string.mushaf_download_failed)
    }

    private fun openReader() {
        startActivity(
            Intent(this, QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_HOME, true)
        )
        finish()
    }

    private fun mb(bytes: Long): String =
        String.format(java.util.Locale.US, "%.0f MB", bytes / (1024.0 * 1024.0))
}
