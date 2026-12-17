package com.gprayer.app.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.RadioStation
import com.gprayer.app.core.RadioStations
import com.gprayer.app.radio.RadioService

/** Three live stations, one playing at a time, with a clear retry when the stream drops. */
class RadioActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var content: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(palette.bg)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(18f), dp(14f), dp(18f), dp(28f))
        scroll.addView(content)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        root.addView(
            layoutInflater.inflate(R.layout.view_bottom_nav, root, false)
        )
        setContentView(root)
        BottomNav.attach(this, BottomNav.LIBRARY)
        render()
    }

    override fun onResume() {
        super.onResume()
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun render() {
        content.removeAllViews()
        val title = TextView(this)
        title.text = getString(R.string.radio_title)
        title.textSize = 24f
        title.setTextColor(palette.gold)
        title.setPadding(0, dp(6f), 0, dp(4f))
        Fonts.headline(title, this)
        content.addView(title)

        val note = TextView(this)
        note.text = getString(R.string.radio_note)
        note.textSize = 12f
        note.setTextColor(palette.muted)
        note.setPadding(0, 0, 0, dp(14f))
        Fonts.body(note, this)
        content.addView(note)

        for (station in RadioStations.all) content.addView(stationCard(station))
    }

    private fun stationCard(station: RadioStation): View {
        val playing = RadioService.playingKey == station.key
        val failed = RadioService.lastError != null && !playing

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundResource(R.drawable.card_bg)
        box.setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.bottomMargin = dp(12f)
        box.layoutParams = lp

        val name = TextView(this)
        name.text = getString(station.nameRes)
        name.textSize = 16f
        name.setTextColor(palette.text)
        Fonts.body(name, this, true)
        box.addView(name)

        val detail = TextView(this)
        detail.text = getString(station.detailRes)
        detail.textSize = 12f
        detail.setTextColor(palette.muted)
        detail.setPadding(0, dp(3f), 0, dp(10f))
        Fonts.body(detail, this)
        box.addView(detail)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL

        val action = TextView(this)
        action.text = getString(
            when {
                playing -> R.string.radio_stop
                failed -> R.string.radio_retry
                else -> R.string.radio_play
            }
        )
        action.textSize = 13.5f
        action.gravity = Gravity.CENTER
        action.setTextColor(palette.gold)
        action.setBackgroundResource(R.drawable.chip_bg)
        action.setPadding(dp(16f), dp(9f), dp(16f), dp(9f))
        Fonts.body(action, this, true)
        action.setOnClickListener {
            if (playing) {
                RadioService.stop(this)
            } else {
                RadioService.clearError()
                RadioService.start(this, station.key)
            }
            handler.postDelayed({ render() }, 400)
        }
        row.addView(action)

        if (playing) {
            val live = TextView(this)
            live.text = "  ●  " + getString(R.string.radio_playing_now)
            live.textSize = 12f
            live.setTextColor(palette.gold)
            Fonts.body(live, this)
            row.addView(live)
        }
        box.addView(row)

        if (failed && RadioService.lastError != null) {
            val error = TextView(this)
            error.text = getString(R.string.radio_failed_body)
            error.textSize = 12f
            error.setTextColor(palette.muted)
            error.setPadding(0, dp(8f), 0, 0)
            Fonts.body(error, this)
            box.addView(error)
        }
        return box
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
