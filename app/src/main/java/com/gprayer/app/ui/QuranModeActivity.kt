package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.QuranPages

/**
 * The step between home and the mushaf: read it as a written page or as the printed one.
 * Both open on the page last read, so the choice never loses the reader's place.
 */
class QuranModeActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quran_mode)
        val palette = Palette.of(this)
        applyPaletteToStatusBar()

        findViewById<TextView>(R.id.modeTitle).apply {
            Fonts.headline(this, this@QuranModeActivity)
            setTextColor(palette.gold)
        }
        findViewById<TextView>(R.id.modeHint).apply {
            Fonts.body(this, this@QuranModeActivity)
            setTextColor(palette.muted)
        }
        findViewById<TextView>(R.id.btnQuranIndex).apply {
            Fonts.body(this, this@QuranModeActivity)
            setTextColor(palette.gold)
            setOnClickListener {
                startActivity(Intent(this@QuranModeActivity, QuranActivity::class.java))
            }
        }
        findViewById<View>(R.id.cardQuranText).setOnClickListener { open(written = true) }
        findViewById<View>(R.id.cardQuranImages).setOnClickListener { open(written = false) }
    }

    private fun open(written: Boolean) {
        Prefs.mushafImages = !written
        val page = Prefs.quranLastPage.takeIf { it in 1..QuranPages.PAGE_COUNT }
            ?: Prefs.continuePage.takeIf { it in 1..QuranPages.PAGE_COUNT }
            ?: 1
        startActivity(
            Intent(this, QuranReaderActivity::class.java)
                .putExtra(QuranReaderActivity.EXTRA_PAGE, page)
        )
    }
}
