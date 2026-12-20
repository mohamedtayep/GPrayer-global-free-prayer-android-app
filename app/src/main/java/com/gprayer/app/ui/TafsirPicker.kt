package com.gprayer.app.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Tafsir
import com.gprayer.app.core.TafsirLibrary

/**
 * SPEC: the user's decision (20 Dec) - the commentary is chosen from one list that names every
 * one of them with its author and its size, says which are already on the phone, and fetches the
 * ones that are not. A commentary that is not on the phone cannot be chosen: the row fetches it
 * first, and the sheet only opens on what is really there.
 */
class TafsirPicker(
    private val activity: Activity,
    private val palette: Palette,
    private val onChosen: (Tafsir) -> Unit
) {

    private fun dp(value: Float): Int = (value * activity.resources.displayMetrics.density).toInt()

    fun show() {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
        }
        var dialog: AlertDialog? = null

        for (tafsir in TafsirLibrary.list(activity)) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                isClickable = true
            }
            val labels = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            labels.addView(TextView(activity).apply {
                text = tafsir.name
                textSize = 15f
                setTextColor(palette.text)
                typeface = Fonts.bold(activity)
            })
            val credit = if (tafsir.bytes > 0) {
                tafsir.author + " · " + sizeLabel(tafsir.bytes)
            } else {
                tafsir.author
            }
            labels.addView(TextView(activity).apply {
                text = credit
                textSize = 11.5f
                setTextColor(palette.muted)
                Fonts.body(this, activity)
            })
            row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val chip = TextView(activity).apply {
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(10f), dp(5f), dp(10f), dp(5f))
                setTextColor(palette.gold)
                background = GradientDrawable().apply {
                    cornerRadius = dp(12f).toFloat()
                    setStroke(dp(1f), palette.stroke)
                }
            }
            row.addView(chip)
            paint(tafsir, chip)
            row.setOnClickListener { choose(tafsir, chip) { dialog?.dismiss() } }
            column.addView(row)
        }

        dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.tafsir_pick_title)
            .setView(ScrollView(activity).apply { addView(column) })
            .setNegativeButton(R.string.close, null)
            .create()
        dialog.show()
    }

    /** What the row says on the right: on the phone, downloadable, or not in this build. */
    private fun paint(tafsir: Tafsir, chip: TextView) {
        val ready = TafsirLibrary.isReady(activity, tafsir)
        chip.text = when {
            ready && tafsir.bundled -> activity.getString(R.string.tafsir_state_bundled)
            ready -> activity.getString(R.string.tafsir_state_downloaded)
            tafsir.url.isBlank() -> activity.getString(R.string.tafsir_state_missing)
            else -> activity.getString(R.string.tafsir_state_download)
        }
    }

    private fun choose(tafsir: Tafsir, chip: TextView, dismiss: () -> Unit) {
        if (TafsirLibrary.isReady(activity, tafsir)) {
            onChosen(tafsir)
            dismiss()
            return
        }
        if (tafsir.url.isBlank()) {
            Toast.makeText(activity, R.string.tafsir_not_bundled_toast, Toast.LENGTH_SHORT).show()
            return
        }
        chip.isEnabled = false
        chip.text = activity.getString(R.string.tafsir_state_downloading, Digits.of(0))
        // The download is a worker thread: the dialog keeps answering while the bytes arrive.
        Thread {
            val ok = TafsirLibrary.download(activity, tafsir) { percent ->
                activity.runOnUiThread {
                    if (activity.isFinishing) return@runOnUiThread
                    chip.text = activity.getString(R.string.tafsir_state_downloading, Digits.of(percent))
                }
            }
            activity.runOnUiThread {
                if (activity.isFinishing) return@runOnUiThread
                chip.isEnabled = true
                paint(tafsir, chip)
                if (ok) {
                    onChosen(tafsir)
                    dismiss()
                } else {
                    Toast.makeText(activity, R.string.tafsir_download_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun sizeLabel(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            activity.getString(
                R.string.tafsir_size,
                String.format(java.util.Locale.US, "%.1f", mb),
                activity.getString(R.string.space_unit_mb)
            )
        } else {
            activity.getString(
                R.string.tafsir_size,
                String.format(java.util.Locale.US, "%.0f", bytes / 1024.0),
                activity.getString(R.string.space_unit_kb)
            )
        }
    }
}
