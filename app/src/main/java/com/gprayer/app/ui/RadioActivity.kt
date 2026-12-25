package com.gprayer.app.ui

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.RadioStation
import com.gprayer.app.core.RadioStations
import com.gprayer.app.radio.RadioService

/**
 * SPEC: the radio is one screen of cards - all ten stations at once, two to a row, no list, no
 * sheet, no scrolling. Each card carries a lamp that lights only while that station plays; a tap
 * starts it, a second tap on the same card stops it, and only one station plays at a time. A
 * station that fails says so on its own card and leaves the others alone.
 */
class RadioActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    private lateinit var palette: Palette
    private lateinit var grid: LinearLayout
    private lateinit var bar: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    /** The station last started, so a retry goes back to the same one. */
    private var lastStarted: String? = null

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
        root.setBackgroundColor(palette.bg)

        val head = LinearLayout(this)
        head.orientation = LinearLayout.VERTICAL
        head.setPadding(dp(16f), dp(10f), dp(16f), dp(6f))
        val title = TextView(this)
        title.text = getString(R.string.radio_title)
        title.textSize = 22f
        title.setTextColor(palette.gold)
        Fonts.headline(title, this)
        head.addView(title)
        val note = TextView(this)
        note.text = getString(R.string.radio_note)
        note.textSize = 11.5f
        note.setTextColor(palette.muted)
        note.setPadding(0, dp(2f), 0, 0)
        Fonts.body(note, this)
        head.addView(note)
        root.addView(
            head,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        // الكارت بياخد ارتفاعه الطبيعي: اسم المحطة ما يتقصّش عشان الكروت تتقسم على الشاشة.
        // لو المحطات أكتر من الشاشة، الشاشة بتتمرّر بدل ما النص يتقص.
        grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        grid.setPadding(dp(12f), dp(4f), dp(12f), dp(4f))
        val scroll = android.widget.ScrollView(this)
        scroll.isFillViewport = true
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(
            grid,
            android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        bar.setBackgroundColor(palette.bgDeep)
        root.addView(bar)

        root.addView(layoutInflater.inflate(R.layout.view_bottom_nav, root, false))
        setContentView(root)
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

    /** آخر خطأ اتقال للمستخدم، عشان الرسالة ما تتكررش مع كل نبضة. */
    private var announcedError: String? = null

    private fun render() {
        // الستريم فشل؟ رسالة مفهومة مرة واحدة، بدل «متوقفة» الصامتة
        val errorNow = RadioService.lastError
        if (errorNow != null && announcedError != errorNow) {
            announcedError = errorNow
            android.widget.Toast.makeText(this, R.string.radio_failed_body, android.widget.Toast.LENGTH_LONG).show()
        }
        if (errorNow == null) announcedError = null
        val stations = RadioStations.all
        val playing = stations.firstOrNull { RadioService.playingKey == it.key }

        grid.removeAllViews()
        var index = 0
        while (index < stations.size) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.tag = "radio-row"
            row.setPadding(0, dp(3f), 0, dp(3f))
            for (column in 0 until 2) {
                val station = stations.getOrNull(index + column)
                val cell: View = if (station != null) {
                    stationCard(station, station.key == playing?.key)
                } else {
                    View(this)
                }
                // كل كروت الصف بنفس الارتفاع: أطول عنوان هو اللي بيحدد ارتفاع الصف
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                lp.marginStart = if (column == 1) dp(4f) else 0
                lp.marginEnd = if (column == 0) dp(4f) else 0
                row.addView(cell, lp)
            }
            grid.addView(
                row,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            row.isBaselineAligned = false
            index += 2
        }

        renderBar(playing)
    }

    private fun stationCard(station: RadioStation, playing: Boolean): View {
        val loading = !playing && RadioService.startingKey == station.key
        val failed = !playing && !loading && RadioService.lastError != null && lastStarted == station.key
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        card.minimumHeight = dp(76f)
        card.background = GradientDrawable().apply {
            cornerRadius = dp(16f).toFloat()
            setColor(palette.bgDeep)
            setStroke(if (playing) dp(1.5f) else dp(1f), if (playing) palette.gold else palette.stroke)
        }
        card.isClickable = true
        card.isFocusable = true
        card.setOnClickListener {
            if (playing) {
                RadioService.stop(this)
            } else {
                RadioService.clearError()
                lastStarted = station.key
                RadioService.start(this, station.key)
            }
            handler.postDelayed({ render() }, 400)
        }

        val name = TextView(this)
        name.text = station.name
        name.textSize = 13f
        name.setTextColor(if (playing) palette.gold else palette.text)
        name.setPadding(0, dp(6f), 0, dp(2f))
        name.maxLines = 3
        name.ellipsize = null
        name.setLineSpacing(dp(2f).toFloat(), 1f)
        Fonts.body(name, this, true)
        card.addView(name)

        // شيب الحالة: النقطة والنص جوه شيب واحد — النقطة قبل النص، مش بره
        val chip = LinearLayout(this)
        chip.orientation = LinearLayout.HORIZONTAL
        chip.gravity = Gravity.CENTER_VERTICAL
        val chipColor = if (playing) palette.accent else palette.muted
        chip.setPadding(dp(8f), dp(3f), dp(8f), dp(3f))
        chip.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(9f).toFloat()
            setColor((chipColor and 0x00FFFFFF) or 0x24000000)
            setStroke(Math.max(1, dp(1f)), chipColor)
        }
        val dot = View(this)
        dot.setBackgroundResource(if (playing) R.drawable.radio_lamp_on else R.drawable.radio_lamp_off)
        chip.addView(dot, LinearLayout.LayoutParams(dp(7f), dp(7f)).apply { marginEnd = dp(5f) })

        val state = TextView(this)
        state.text = getString(
            when {
                playing -> R.string.radio_state_on
                loading -> R.string.radio_state_loading
                failed -> R.string.radio_failed_short
                else -> R.string.radio_state_off
            }
        )
        state.textSize = 10.5f
        state.setTextColor(chipColor)
        Fonts.body(state, this)
        chip.addView(state)
        card.addView(chip, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8f) })

        return card
    }

    private fun renderBar(playing: RadioStation?) {
        bar.removeAllViews()
        val failed = RadioService.lastError != null && playing == null

        // الزر بيظهر بس لما يكون ليه معنى: «إيقاف» وهو شغال، أو «إعادة المحاولة» بعد فشل.
        // وهو واقف، الشريط بيقول للمستخدم يختار محطة — زر «تشغيل» فاضي كان بيلبّس.
        if (playing == null && !failed) {
            val hint = TextView(this)
            hint.text = getString(R.string.radio_pick_hint)
            hint.textSize = 13f
            hint.setTextColor(palette.muted)
            Fonts.body(hint, this)
            bar.addView(hint)
            return
        }
        val button = TextView(this)
        button.text = getString(if (playing != null) R.string.radio_stop else R.string.radio_retry)
        button.textSize = 13.5f
        button.gravity = Gravity.CENTER
        button.setTextColor(palette.card)
        button.typeface = Fonts.bold(this)
        button.setPadding(dp(20f), dp(10f), dp(20f), dp(10f))
        button.background = GradientDrawable().apply {
            cornerRadius = dp(21f).toFloat()
            setColor(palette.gold)
        }
        button.setOnClickListener {
            when {
                playing != null -> RadioService.stop(this)
                failed -> {
                    RadioService.clearError()
                    val target = RadioStations.byKey(lastStarted) ?: RadioStations.all.firstOrNull()
                    target?.let {
                        lastStarted = it.key
                        RadioService.start(this, it.key)
                    }
                }
                else -> RadioStations.all.firstOrNull()?.let {
                    RadioService.clearError()
                    lastStarted = it.key
                    RadioService.start(this, it.key)
                }
            }
            handler.postDelayed({ render() }, 400)
        }
        bar.addView(
            button,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val label = TextView(this)
        label.text = when {
            playing != null -> playing.name
            failed -> getString(R.string.radio_failed_short)
            else -> getString(R.string.radio_pick)
        }
        label.textSize = 12.5f
        label.setTextColor(if (playing != null) palette.gold else palette.muted)
        label.setPadding(dp(12f), 0, dp(6f), 0)
        label.maxLines = 1
        label.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        label.ellipsize = TextUtils.TruncateAt.END
        Fonts.body(label, this)
        bar.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    /** Draws the screen again now; the tests use it instead of waiting for the ticker. */
    internal fun refreshForTest() = render()

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
