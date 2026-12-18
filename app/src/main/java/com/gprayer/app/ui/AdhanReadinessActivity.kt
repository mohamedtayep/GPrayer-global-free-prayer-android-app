package com.gprayer.app.ui

import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Readiness
import com.gprayer.app.core.TimesRepository
import java.time.ZonedDateTime

/**
 * SPEC: day 2 — «جاهزية الأذان». Four checks decide whether the adhan can be heard on this
 * phone; each failing one explains itself in a line and offers the exact system screen that
 * fixes it. The same screen exports the on-device log and carries the three measurement
 * steps for the first week, with no analytics and no network.
 */
class AdhanReadinessActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(palette.bg)
        content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(18f), dp(14f), dp(18f), dp(28f))
        scroll.addView(content)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        build()
    }

    private fun build() {
        content.removeAllViews()
        content.addView(title(getString(R.string.readiness_title)))
        content.addView(subtitle(getString(R.string.readiness_subtitle)))

        val items = Readiness.items(this)
        // SPEC: design 02 — the three checks the adhan needs are separated from the one that
        // is only a preference, and every line says the state it is actually in.
        content.addView(sectionLabel(getString(R.string.readiness_required_title)))
        for (item in items.filter { it.check != Readiness.Check.DND }) {
            val (name, hint) = when (item.check) {
                Readiness.Check.NOTIFICATIONS -> getString(R.string.readiness_notifications) to getString(
                    if (item.ok) R.string.readiness_notifications_hint else R.string.readiness_notifications_missing
                )
                Readiness.Check.EXACT_ALARMS -> getString(R.string.readiness_exact) to getString(
                    if (item.ok) R.string.readiness_exact_hint else R.string.readiness_exact_missing
                )
                else -> getString(R.string.readiness_battery) to getString(
                    if (item.ok) R.string.readiness_battery_hint else R.string.readiness_battery_missing
                )
            }
            content.addView(row(name, hint, item.ok) { open(item.check) })
        }
        content.addView(sectionLabel(getString(R.string.readiness_optional_title)))
        for (item in items.filter { it.check == Readiness.Check.DND }) {
            content.addView(
                row(
                    getString(R.string.readiness_dnd),
                    getString(if (item.ok) R.string.readiness_dnd_hint else R.string.readiness_dnd_missing),
                    item.ok
                ) { open(item.check) }
            )
        }

        // SPEC: day 2 — the alarm stream at zero is silence that looks like a working app.
        val sound = Readiness.alarmSound(this)
        if (!sound.audible) {
            val hint = if (sound.silentMode) {
                getString(R.string.readiness_volume_silent)
            } else {
                getString(R.string.readiness_volume_zero, sound.level, sound.max)
            }
            content.addView(row(getString(R.string.readiness_volume), hint, false) {
                startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
            })
        }

        content.addView(sectionLabel(getString(R.string.readiness_measure_title)))
        content.addView(body(getString(R.string.readiness_step_1)))
        content.addView(body(getString(R.string.readiness_step_2)))
        content.addView(body(getString(R.string.readiness_step_3)))

        val next = try {
            TimesRepository.next(ZonedDateTime.now(com.gprayer.app.core.Prefs.zone())).at
        } catch (e: Exception) {
            null
        }
        if (next != null) {
            content.addView(body(getString(R.string.readiness_next_alarm, com.gprayer.app.core.Formats.time(next, this))))
        }

        content.addView(
            button(getString(R.string.readiness_export)) { exportLog() }
        )
        content.addView(summary(items))
    }

    private fun open(check: Readiness.Check) {
        val intent = when (check) {
            Readiness.Check.NOTIFICATIONS ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            Readiness.Check.EXACT_ALARMS ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                } else {
                    Intent(Settings.ACTION_SETTINGS)
                }
            Readiness.Check.BATTERY ->
                @Suppress("BatteryLife")
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            Readiness.Check.DND ->
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (ignored: Exception) {
                // Nothing to open on this device.
            }
        }
    }

    /** SPEC: day 2 — the log leaves the phone only when the user shares it themselves. */
    private fun exportLog() {
        try {
            val file = Readiness.exportLog(this)
            val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, getString(R.string.readiness_export_subject))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, getString(R.string.readiness_export)))
        } catch (e: Exception) {
            // Sharing is a convenience; the checks above still work.
        }
    }

    // ------------------------------------------------------------------ pieces

    private fun row(name: String, hint: String, ok: Boolean, fix: () -> Unit): View {
        val wrapper = LinearLayout(this)
        wrapper.orientation = LinearLayout.VERTICAL

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(0, dp(14f), 0, dp(14f))

        // Right to left, the way the design reads: state dot, the two lines, then the fix button.
        val dot = View(this)
        dot.layoutParams = LinearLayout.LayoutParams(dp(8f), dp(8f))
        dot.setBackgroundResource(if (ok) R.drawable.dot_ok else R.drawable.dot_missing)
        row.addView(dot)

        val texts = LinearLayout(this)
        texts.orientation = LinearLayout.VERTICAL
        val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        params.marginStart = dp(12f)
        params.marginEnd = dp(10f)
        texts.layoutParams = params

        val nameView = TextView(this)
        nameView.text = name
        nameView.textSize = 15f
        nameView.typeface = Fonts.bold(this)
        nameView.setTextColor(palette.text)
        texts.addView(nameView)

        val hintView = TextView(this)
        hintView.text = hint
        hintView.textSize = 12f
        hintView.typeface = Fonts.regular(this)
        hintView.setTextColor(if (ok) palette.muted else palette.accent)
        texts.addView(hintView)
        row.addView(texts)

        if (!ok) {
            val button = TextView(this)
            button.text = getString(R.string.readiness_fix)
            button.textSize = 14f
            button.typeface = Fonts.bold(this)
            button.setTextColor(palette.gold)
            button.gravity = Gravity.CENTER
            button.setPadding(dp(16f), dp(7f), dp(16f), dp(7f))
            button.setBackgroundResource(R.drawable.btn_ghost_bg)
            button.setOnClickListener { fix() }
            row.addView(button)
        }
        wrapper.addView(row)

        val divider = View(this)
        divider.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1f))
        divider.setBackgroundColor(palette.divider)
        wrapper.addView(divider)
        return wrapper
    }

    private fun summary(items: List<Readiness.Item>): View {
        val missing = items.count { !it.ok }
        val view = TextView(this)
        view.text = if (missing == 0) {
            getString(R.string.readiness_summary_ok)
        } else {
            getString(R.string.readiness_summary_missing, missing)
        }
        view.textSize = 14f
        view.typeface = Fonts.bold(this)
        view.gravity = Gravity.CENTER
        view.setTextColor(if (missing == 0) palette.gold else palette.accent)
        view.setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
        view.setBackgroundResource(R.drawable.card_bg)
        val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(14f)
        view.layoutParams = params
        return view
    }

    private fun button(text: String, action: () -> Unit): View {
        val view = TextView(this)
        view.text = text
        view.textSize = 15f
        view.typeface = Fonts.bold(this)
        view.gravity = Gravity.CENTER
        view.setTextColor(palette.gold)
        view.setPadding(dp(14f), dp(13f), dp(14f), dp(13f))
        view.setBackgroundResource(R.drawable.btn_ghost_bg)
        view.setOnClickListener { action() }
        val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.topMargin = dp(10f)
        view.layoutParams = params
        return view
    }

    private fun title(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 24f
        view.typeface = Fonts.display(this)
        view.setTextColor(palette.text)
        view.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL
        view.setPadding(0, dp(6f), 0, dp(4f))
        return view
    }

    private fun subtitle(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 13.5f
        view.typeface = Fonts.regular(this)
        view.setTextColor(palette.muted)
        view.setPadding(0, 0, 0, dp(8f))
        return view
    }

    private fun sectionLabel(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 13f
        view.typeface = Fonts.bold(this)
        view.setTextColor(palette.gold)
        view.setPadding(0, dp(18f), 0, dp(6f))
        return view
    }

    private fun body(text: String): TextView {
        val view = TextView(this)
        view.text = text
        view.textSize = 14f
        view.typeface = Fonts.regular(this)
        view.setTextColor(palette.text)
        view.setLineSpacing(0f, 1.5f)
        view.setPadding(0, dp(3f), 0, dp(3f))
        return view
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
