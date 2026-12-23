package com.gprayer.app.ui

import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.MushafDownload
import com.gprayer.app.core.Palette
import java.util.Locale
import kotlin.concurrent.thread

/**
 * The one download: 604 printed pages in a single archive, with its size, its progress, a
 * resume when the line drops, and a check of every page before any of them is kept.
 */
class MushafDownloadActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var progress: android.widget.ProgressBar
    private lateinit var percent: TextView
    private lateinit var state: TextView
    private lateinit var action: TextView

    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        setContentView(R.layout.activity_mushaf_download)

        progress = findViewById(R.id.packProgress)
        percent = findViewById(R.id.packPercent)
        state = findViewById(R.id.packState)
        action = findViewById(R.id.packAction)
        progress.max = 100
        paint()
        action.setOnClickListener { start() }
    }

    private fun paint() {
        // the source serves about 190 KB a page, light and dark
        val mb = MushafDownload.PAGE_COUNT * 0.39
        findViewById<TextView>(R.id.packTitle).text = getString(R.string.mushaf_download_title)
        Fonts.body(findViewById(R.id.packTitle), this)
        val size = String.format(Locale.US, "%.1f", mb)
        findViewById<TextView>(R.id.packSize).text = getString(R.string.mushaf_download_size, size)
        Fonts.body(findViewById(R.id.packSize), this)
        Fonts.body(percent, this)
        Fonts.body(state, this)
        Fonts.body(action, this)

        val ready = MushafDownload.isReady(this)
        val pct = if (ready) 100 else MushafDownload.progress(this)
        progress.progress = pct
        percent.text = getString(R.string.mushaf_download_percent, Digits.of(pct.toString()))
        state.setText(
            when {
                ready -> R.string.mushaf_download_ready
                pct in 1..99 -> R.string.mushaf_download_resume
                else -> R.string.mushaf_download_idle
            }
        )
        action.setText(if (ready) R.string.mushaf_download_open else R.string.mushaf_download_start)
        action.isEnabled = !busy
    }

    private fun start() {
        if (MushafDownload.isReady(this)) {
            finish()
            return
        }
        if (busy) return
        busy = true
        action.isEnabled = false
        state.setText(R.string.mushaf_download_running)
        thread {
            val ok = MushafDownload.fetch(this) { pct, phase ->
                runOnUiThread {
                    progress.progress = pct
                    percent.text = getString(R.string.mushaf_download_percent, Digits.of(pct.toString()))
                    if (phase == "check") state.setText(R.string.mushaf_download_checking)
                }
            }
            runOnUiThread {
                busy = false
                if (ok) {
                    Toast.makeText(this, R.string.mushaf_download_done, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, R.string.mushaf_download_failed, Toast.LENGTH_LONG).show()
                }
                paint()
            }
        }
    }
}
