package com.gprayer.app.ui

import android.app.Activity
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Places
import com.gprayer.app.core.Prefs
import com.gprayer.app.notify.PrayerAlarmScheduler
import com.gprayer.app.widget.PrayerWidgetProvider

/** The saved-places switcher, shared by the settings screen and the main header. */
object PlaceDialogs {

    fun show(activity: Activity, palette: Palette, onApplied: () -> Unit) {
        val density = activity.resources.displayMetrics.density
        val content = LinearLayout(activity)
        content.orientation = LinearLayout.VERTICAL
        content.setPadding((18 * density).toInt(), (8 * density).toInt(), (18 * density).toInt(), (8 * density).toInt())

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.places_title)
            .setView(content)
            .setNegativeButton(R.string.close, null)
            .create()

        fun addRow(name: String, lat: Double, lon: Double) {
            val row = LinearLayout(activity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(0, (10 * density).toInt(), 0, (10 * density).toInt())

            val label = TextView(activity)
            label.text = name
            label.textSize = 15f
            label.setTextColor(palette.text)
            label.typeface = Fonts.bold(activity)
            label.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            row.addView(label)

            val delete = TextView(activity)
            delete.text = "×"
            delete.textSize = 18f
            delete.gravity = Gravity.CENTER
            delete.setTextColor(palette.muted)
            delete.layoutParams = LinearLayout.LayoutParams((34 * density).toInt(), (34 * density).toInt())
            delete.setOnClickListener {
                Places.remove(activity, name)
                dialog.dismiss()
                show(activity, palette, onApplied)
            }
            row.addView(delete)

            row.setOnClickListener {
                Places.apply(activity, com.gprayer.app.core.SavedPlace(name, lat, lon))
                PrayerAlarmScheduler.reschedule(activity)
                PrayerWidgetProvider.refreshAll(activity)
                onApplied()
                dialog.dismiss()
            }
            content.addView(row)
        }

        val saved = Places.all(activity)
        if (saved.isEmpty()) {
            val empty = TextView(activity)
            empty.text = activity.getString(R.string.place_none)
            empty.textSize = 13f
            empty.setTextColor(palette.muted)
            empty.typeface = Fonts.regular(activity)
            content.addView(empty)
        } else {
            for (place in saved) addRow(place.name, place.lat, place.lon)
        }

        val add = TextView(activity)
        add.text = "+ " + activity.getString(R.string.place_add)
        add.textSize = 14f
        add.setTextColor(palette.gold)
        add.typeface = Fonts.bold(activity)
        add.setPadding(0, (14 * density).toInt(), 0, (6 * density).toInt())
        add.setOnClickListener {
            dialog.dismiss()
            askName(activity, palette, onApplied)
        }
        content.addView(add)

        dialog.show()
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = 18 * density
        bg.setColor(palette.card)
        bg.setStroke((1 * density).toInt(), palette.stroke)
        dialog.window?.setBackgroundDrawable(bg)
    }

    private fun askName(activity: Activity, palette: Palette, onApplied: () -> Unit) {
        val density = activity.resources.displayMetrics.density
        val input = EditText(activity)
        input.hint = activity.getString(R.string.place_name_hint)
        input.inputType = InputType.TYPE_CLASS_TEXT
        input.setTextColor(palette.text)
        input.setHintTextColor(palette.muted)
        Fonts.body(input, activity)
        val wrapper = LinearLayout(activity)
        wrapper.setPadding((20 * density).toInt(), (8 * density).toInt(), (20 * density).toInt(), 0)
        wrapper.addView(input)

        AlertDialog.Builder(activity)
            .setTitle(R.string.place_add)
            .setView(wrapper)
            .setPositiveButton(R.string.save) { _, _ ->
                val name = input.text.toString().trim()
                if (name.isNotEmpty()) {
                    Places.save(activity, com.gprayer.app.core.SavedPlace(name, Prefs.lat, Prefs.lon))
                    Toast.makeText(activity, R.string.place_saved, Toast.LENGTH_SHORT).show()
                    show(activity, palette, onApplied)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
