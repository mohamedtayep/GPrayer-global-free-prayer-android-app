package com.gprayer.app.ui

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.IqamaReceiver

/** Counts down the gap between the adhan and the iqama, and notifies when it ends. */
class IqamaActivity : BaseActivity() {

    /** This screen draws its own arrow in the header. */
    override val showsBackArrow: Boolean = false

    private lateinit var palette: Palette
    private lateinit var countdown: TextView
    private lateinit var chips: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8f), dp(12f), dp(16f), dp(4f))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            contentDescription = getString(R.string.back)
            setBackgroundResource(0)
            setColorFilter(palette.text)
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            setOnClickListener { finish() }
        })
        val title = TextView(this).apply {
            text = getString(R.string.iqama_title)
            setTextColor(palette.gold)
            textSize = 21f
            setPadding(dp(6f), 0, 0, 0)
        }
        Fonts.headline(title, this)
        bar.addView(title)
        root.addView(bar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        countdown = TextView(this).apply {
            textSize = 46f
            setTextColor(palette.gold)
            gravity = Gravity.CENTER
            setPadding(0, dp(40f), 0, dp(8f))
        }
        Fonts.headline(countdown, this)
        root.addView(countdown)

        val hint = TextView(this).apply {
            text = getString(R.string.iqama_hint)
            setTextColor(palette.muted)
            textSize = 13f
            gravity = Gravity.CENTER
        }
        Fonts.body(hint, this)
        root.addView(hint)

        chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(24f), 0, dp(12f))
        }
        root.addView(chips)
        buildChips()

        val stop = TextView(this).apply {
            text = getString(R.string.iqama_stop)
            setTextColor(palette.bg)
            background = Ui.rounded(this@IqamaActivity, palette.gold)
            gravity = Gravity.CENTER
            textSize = 15f
            setPadding(dp(24f), dp(12f), dp(24f), dp(12f))
            setOnClickListener { cancel() }
        }
        Fonts.body(stop, this, isBold = true)
        root.addView(stop, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(14f) })

        setContentView(root)
    }

    private fun buildChips() {
        chips.removeAllViews()
        for (minutes in intArrayOf(2, 3, 5, 10)) {
            val chip = TextView(this).apply {
                text = Digits.of(minutes)
                textSize = 16f
                setTextColor(if (Prefs.iqamaMinutes == minutes) palette.bg else palette.gold)
                background = Ui.rounded(this@IqamaActivity, if (Prefs.iqamaMinutes == minutes) palette.gold else palette.card, 16f)
                gravity = Gravity.CENTER
                setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
                setOnClickListener {
                    Prefs.iqamaMinutes = minutes
                    buildChips()
                }
            }
            Fonts.body(chip, this, isBold = true)
            chips.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(5f); marginEnd = dp(5f) })
        }
        val start = TextView(this).apply {
            text = getString(R.string.iqama_start)
            textSize = 15f
            setTextColor(palette.bg)
            background = Ui.rounded(this@IqamaActivity, palette.gold, 16f)
            gravity = Gravity.CENTER
            setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
            setOnClickListener { start() }
        }
        Fonts.body(start, this, isBold = true)
        chips.addView(start, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(10f) })
    }

    private fun start() {
        val endAt = System.currentTimeMillis() + Prefs.iqamaMinutes * 60_000L
        Prefs.iqamaEndAt = endAt
        schedule(endAt)
        render()
    }

    private fun schedule(endAt: Long) {
        val alarm = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        val pi = PendingIntent.getBroadcast(
            this, 8600, Intent(this, IqamaReceiver::class.java), flags
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, pi)
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, endAt, pi)
            }
        } catch (e: SecurityException) {
            alarm.set(AlarmManager.RTC_WAKEUP, endAt, pi)
        }
    }

    private fun cancel() {
        Prefs.iqamaEndAt = 0L
        val alarm = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flags = flags or PendingIntent.FLAG_IMMUTABLE
        alarm.cancel(PendingIntent.getBroadcast(this, 8600, Intent(this, IqamaReceiver::class.java), flags))
        render()
    }

    private fun render() {
        val left = Prefs.iqamaEndAt - System.currentTimeMillis()
        if (left <= 0) {
            countdown.text = getString(R.string.iqama_ready)
            return
        }
        val minutes = (left / 60_000).toInt()
        val seconds = ((left / 1000) % 60).toInt()
        // Both halves from the same switch: a Latin "05" next to an Arabic-Indic minute read
        // as two different clocks on one line.
        countdown.text = Digits.of(minutes) + ":" +
            Digits.of(String.format(java.util.Locale.US, "%02d", seconds))
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
