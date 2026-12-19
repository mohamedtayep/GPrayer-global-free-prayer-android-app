package com.gprayer.app.ui

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.HadithMark
import com.gprayer.app.core.HadithMarks
import com.gprayer.app.core.Palette

/** One hadith: full text, copy, bookmark and share-as-picture. */
object HadithSheet {

    fun show(
        activity: Activity,
        palette: Palette,
        collection: String,
        collectionName: String,
        chapter: Int,
        number: Int,
        text: String
    ) {
        val density = activity.resources.displayMetrics.density
        val column = LinearLayout(activity)
        column.orientation = LinearLayout.VERTICAL

        val reference = TextView(activity)
        reference.text = activity.getString(R.string.share_card_hadith, collectionName, number)
        reference.textSize = 17f
        reference.setTextColor(palette.gold)
        reference.typeface = Fonts.bold(activity)
        reference.setPadding((20 * density).toInt(), (12 * density).toInt(), (20 * density).toInt(), 0)
        column.addView(reference)

        val body = TextView(activity)
        body.text = text
        body.textSize = 18f
        body.setTextColor(palette.text)
        body.typeface = Fonts.script(activity)
        body.setLineSpacing(6f * density, 1.35f)
        body.setPadding((20 * density).toInt(), (10 * density).toInt(), (20 * density).toInt(), (6 * density).toInt())

        column.addView(body)

        // SPEC: translation is Google Translate's own reader, opened with the text — never an
        // API of ours and never a library.
        val translate = TextView(activity)
        translate.text = activity.getString(R.string.translate_action)
        translate.textSize = 13f
        translate.setTextColor(palette.gold)
        translate.typeface = Fonts.bold(activity)
        translate.setPadding((20 * density).toInt(), 0, (20 * density).toInt(), (8 * density).toInt())
        translate.isClickable = true
        translate.setOnClickListener {
            com.gprayer.app.core.TranslateLink.open(activity, text)
        }
        column.addView(translate)

        // SPEC: there is no licensed commentary book on the device, so this opens the hadith
        // encyclopedia online — and says so, rather than looking like a local explanation.
        val explain = TextView(activity)
        explain.text = activity.getString(R.string.hadith_explain_online)
        explain.textSize = 13f
        explain.setTextColor(palette.gold)
        explain.typeface = Fonts.bold(activity)
        explain.setPadding((20 * density).toInt(), (4 * density).toInt(), (20 * density).toInt(), (10 * density).toInt())
        explain.isClickable = true
        explain.setOnClickListener {
            try {
                activity.startActivity(
                    android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(com.gprayer.app.core.HadithExplain.url(text))
                    )
                )
            } catch (e: Exception) {
                Toast.makeText(activity, R.string.error_generic, Toast.LENGTH_SHORT).show()
            }
        }
        column.addView(explain)

        val scroll = ScrollView(activity)
        scroll.addView(column)
        scroll.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (360 * density).toInt()
        )

        val marked = HadithMarks.has(activity, collection, number)
        val dialog = AlertDialog.Builder(activity)
            .setView(scroll)
            .setPositiveButton(R.string.copy_text) { _, _ ->
                val clipboard = activity.getSystemService(android.content.ClipboardManager::class.java)
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(collectionName, text))
                Toast.makeText(activity, R.string.copied, Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton(R.string.share_as_image) { _, _ ->
                ShareCard.shareHadith(activity, palette, number, text, collectionName)
            }
            .setNegativeButton(if (marked) R.string.mark_remove else R.string.mark_add) { _, _ ->
                val added = HadithMarks.toggle(
                    activity,
                    HadithMark(collection, number, chapter, text.take(120))
                )
                Toast.makeText(
                    activity,
                    if (added) R.string.mark_add else R.string.mark_remove,
                    Toast.LENGTH_SHORT
                ).show()
            }
            .create()
        dialog.show()
        val bg = GradientDrawable()
        bg.cornerRadius = 18 * density
        bg.setColor(palette.card)
        bg.setStroke((1 * density).toInt(), palette.stroke)
        dialog.window?.setBackgroundDrawable(bg)
    }
}
