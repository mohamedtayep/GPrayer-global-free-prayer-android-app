package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.MushafDownloadState
import com.gprayer.app.core.MushafPages
import com.gprayer.app.core.Palette

/**
 * The one screen that uses the network: the mushaf pages are fetched once, kept on the
 * device for good, and the download carries on in the background if the screen goes off.
 */
class MushafDownloadActivity : BaseActivity() {

    private lateinit var bar: ProgressBar
    private lateinit var status: TextView
    private lateinit var button: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var finished = false

    private val poll = object : Runnable {
        override fun run() {
            paint()
            if (!finished) handler.postDelayed(this, 400)
        }
    }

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
        bar.visibility = View.VISIBLE
        button.setOnClickListener {
            if (MushafDownloadState.running) {
                MushafDownloadService.stop(this)
            } else {
                startDownload()
            }
        }
        val missing = MushafPages.missingPages(this).size
        if (!MushafDownloadState.running) {
            MushafDownloadState.reset()
            MushafDownloadState.total = MushafPages.PAGE_COUNT
            MushafDownloadState.done = MushafPages.PAGE_COUNT - missing
            MushafDownloadState.missing = missing
        }
        // Coming back to a half-finished set continues on its own.
        if (!MushafDownloadState.running && missing in 1 until MushafPages.PAGE_COUNT) {
            startDownload()
        }
        paint()
        handler.post(poll)
    }

    private fun startDownload() {
        finished = false
        MushafDownloadState.reset()
        MushafDownloadState.running = true
        MushafDownloadState.total = MushafPages.PAGE_COUNT
        MushafDownloadState.done = MushafPages.PAGE_COUNT - MushafPages.missingPages(this).size
        MushafDownloadService.start(this)
        paint()
        handler.removeCallbacks(poll)
        handler.post(poll)
    }

    private fun paint() {
        val state = MushafDownloadState
        if (state.running) {
            bar.progress = if (state.total > 0) state.done * 100 / state.total else 0
            status.text = if (state.retrying > 0) {
                getString(R.string.mushaf_status_retrying, state.done, state.total, state.retrying, 3)
            } else {
                getString(R.string.mushaf_status_plain, state.done, state.total)
            }
            button.setText(R.string.mushaf_download_cancel)
            return
        }
        if (state.finished && state.ok) {
            finished = true
            bar.progress = 100
            status.text = getString(R.string.mushaf_download_done)
            button.setText(R.string.mushaf_download_start)
            handler.postDelayed({ openReader() }, 500)
            return
        }
        val missing = MushafPages.missingPages(this).size
        val done = MushafPages.PAGE_COUNT - missing
        bar.progress = done * 100 / MushafPages.PAGE_COUNT
        status.text = when {
            state.finished && !state.ok && missing > 0 ->
                getString(R.string.mushaf_status_stopped, done, MushafPages.PAGE_COUNT, missing)
            missing == 0 -> getString(R.string.mushaf_download_done)
            done > 0 -> getString(R.string.mushaf_status_plain, done, MushafPages.PAGE_COUNT)
            else -> getString(R.string.mushaf_download_body)
        }
        button.setText(if (missing == 0) R.string.mushaf_download_start else R.string.mushaf_download_resume)
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        super.onDestroy()
    }

    private fun openReader() {
        startActivity(
            Intent(this, QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_HOME, true)
        )
        finish()
    }
}
