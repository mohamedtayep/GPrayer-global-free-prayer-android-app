package com.gprayer.app.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Storage

/**
 * SPEC: settings → space and downloads. Tokens 1.0: surface background, flat rows with a
 * 1dp outline rule, one copper accent, no shadow anywhere.
 *
 * The top says what the app weighs altogether and splits it into the APK and the packs; below
 * it every downloaded pack shows its real size and can be deleted after one confirmation.
 * Nothing bundled with the app is offered for deletion, because it cannot come back without
 * a new install.
 */
class SpaceActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var container: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_space)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        container = findViewById(R.id.spaceContainer)
        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        Fonts.headline(findViewById(R.id.screenTitle), this)
        build()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun build() {
        container.removeAllViews()
        val packs = Storage.packs(this)
        val packsBytes = packs.sumOf { it.bytes }
        val appBytes = Storage.appBytes(this)

        summary(appBytes, packsBytes)

        section(getString(R.string.space_section_packs))
        if (packs.isEmpty()) {
            empty()
        } else {
            for (pack in packs) packRow(pack)
        }

        section(getString(R.string.space_section_inside))
        for (pack in Storage.bundled(this)) infoRow(pack.title, Storage.sizeText(this, pack.bytes))
        infoRow(getString(R.string.space_app_row), Storage.sizeText(this, appBytes))
        infoRow(getString(R.string.space_free_row), Storage.sizeText(this, Storage.freeBytes(this)))
        note(getString(R.string.space_inside_note))
    }

    /** The total, with one 2dp bar splitting it: copper for the packs, outline for the app. */
    private fun summary(appBytes: Long, packsBytes: Long) {
        val total = appBytes + packsBytes
        val block = LinearLayout(this)
        block.orientation = LinearLayout.VERTICAL
        container.addView(
            block,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4f) }
        )

        block.addView(caption(getString(R.string.space_total)))

        val value = TextView(this)
        value.text = Storage.sizeText(this, total)
        value.textSize = 24f
        value.setTextColor(palette.gold)
        value.setPadding(0, dp(2f), 0, dp(10f))
        Fonts.headline(value, this)
        block.addView(value)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.addView(segment(palette.gold, packsBytes, total))
        bar.addView(segment(palette.stroke, appBytes, total))
        block.addView(
            bar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2f))
        )

        val breakdown = caption(
            getString(
                R.string.space_breakdown,
                Storage.sizeText(this, appBytes),
                Storage.sizeText(this, packsBytes)
            )
        )
        breakdown.setPadding(0, dp(8f), 0, dp(4f))
        block.addView(breakdown)
    }

    private fun segment(color: Int, part: Long, total: Long): View {
        val weight = if (total <= 0L) 0f else (part.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        val view = View(this)
        view.setBackgroundColor(color)
        view.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
        return view
    }

    private fun caption(text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 14f
        tv.setTextColor(palette.muted)
        Fonts.body(tv, this)
        return tv
    }

    private fun section(title: String) {
        val tv = TextView(this)
        tv.text = title
        tv.textSize = 12.5f
        tv.setTextColor(palette.gold)
        Fonts.body(tv, this, isBold = true)
        container.addView(
            tv,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(24f)
                bottomMargin = dp(6f)
                marginStart = dp(4f)
            }
        )
    }

    /** One pack: name on the start, size in the middle, the delete chip at the end. */
    private fun packRow(pack: Storage.Pack) {
        val row = flatRow()
        val name = TextView(this)
        name.text = pack.title
        name.textSize = 15f
        name.setTextColor(palette.text)
        Fonts.body(name, this)
        row.addView(
            name,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val size = TextView(this)
        size.text = Storage.sizeText(this, pack.bytes)
        size.textSize = 13.5f
        size.gravity = Gravity.END
        size.setTextColor(palette.muted)
        Fonts.body(size, this)
        row.addView(
            size,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(12f) }
        )

        if (pack.deletable) {
            val delete = TextView(this)
            delete.text = getString(R.string.space_delete)
            delete.textSize = 14f
            // tokens: error is the colour of something being removed, never the copper accent.
            delete.setTextColor(ContextCompat.getColor(this, R.color.readiness_missing))
            delete.gravity = Gravity.CENTER
            delete.setPadding(dp(14f), 0, dp(14f), 0)
            delete.background = Ui.rounded(this, 0x00000000, 999f, palette.stroke)
            delete.contentDescription = getString(R.string.space_delete_content, pack.title)
            Fonts.body(delete, this, isBold = true)
            delete.setOnClickListener { confirmDelete(pack) }
            row.addView(
                delete,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(40f)
                )
            )
        }
        container.addView(row)
    }

    private fun infoRow(title: String, value: String) {
        val row = flatRow()
        val name = TextView(this)
        name.text = title
        name.textSize = 15f
        name.setTextColor(palette.text)
        Fonts.body(name, this)
        row.addView(
            name,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val size = TextView(this)
        size.text = value
        size.textSize = 13.5f
        size.gravity = Gravity.END
        size.setTextColor(palette.muted)
        Fonts.body(size, this)
        row.addView(size)
        container.addView(row)
    }

    /** A flat row with the 1dp outline rule under it — the tokens' replacement for cards. */
    private fun flatRow(): LinearLayout {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.minimumHeight = dp(52f)
        row.setPadding(dp(2f), dp(6f), dp(2f), dp(6f))
        row.background = ContextCompat.getDrawable(this, R.drawable.row_bottom_border)
        return row
    }

    private fun empty() {
        val tv = caption(getString(R.string.space_empty))
        tv.setPadding(dp(4f), dp(10f), dp(4f), dp(10f))
        container.addView(
            tv,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun note(text: String) {
        val tv = caption(text)
        tv.setPadding(dp(4f), dp(12f), dp(4f), 0)
        container.addView(
            tv,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun confirmDelete(pack: Storage.Pack) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.space_delete_title))
            .setMessage(
                getString(
                    R.string.space_delete_body,
                    pack.title,
                    Storage.sizeText(this, pack.bytes)
                )
            )
            .setPositiveButton(getString(R.string.space_delete)) { _, _ ->
                val gone = Storage.delete(pack)
                Toast.makeText(
                    this,
                    if (gone) {
                        getString(R.string.space_deleted, pack.title)
                    } else {
                        getString(R.string.space_delete_failed, pack.title)
                    },
                    Toast.LENGTH_SHORT
                ).show()
                build()
            }
            .setNegativeButton(getString(R.string.cancel), null)
            .show()
    }
}
