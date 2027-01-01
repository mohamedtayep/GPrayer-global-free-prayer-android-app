package com.gprayer.app.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.NamesRepository
import com.gprayer.app.core.Palette

/** The names of Allah as narrated in Jami' at-Tirmidhi 3507, bundled offline. */
class NamesActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    /** This screen draws its own arrow in the header. */
    // بند ٧ (3.0.0): الشاشة بترسم سهمها بنفسها (ic_arrow_back) — العلم ده للشاشات اللي
    // مابترسمش سهم، وإلا الشاشة تطلع بسهمين. الشاشات دي مش محتاجاه.
    override val showsBackArrow: Boolean = false

    private lateinit var palette: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val names = NamesRepository.names(this)
        setContentView(build(names))
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun build(names: List<String>): View {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(palette.bg)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(8f), dp(14f), dp(20f), dp(6f))

        val back = ImageButton(this)
        back.setImageResource(R.drawable.ic_arrow_back)
        back.contentDescription = getString(R.string.back)
        back.setBackgroundResource(android.R.drawable.btn_default)
        back.background = null
        back.setColorFilter(palette.text)
        back.setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
        back.setOnClickListener { finish() }
        header.addView(back, LinearLayout.LayoutParams(dp(44f), dp(44f)))

        val title = TextView(this)
        title.text = getString(R.string.names_title)
        title.setTextColor(palette.gold)
        title.textSize = 24f
        Fonts.headline(title, this)
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)

        val note = TextView(this)
        note.text = getString(R.string.names_note, names.size, reference()) +
            if (com.gprayer.app.core.LocaleHelper.tag() == "en") "\n" + getString(R.string.arabic_only_note) else ""
        note.setTextColor(palette.muted)
        note.textSize = 12f
        note.setLineSpacing(dp(3f).toFloat(), 1f)
        Fonts.body(note, this)
        note.setPadding(dp(20f), 0, dp(20f), dp(8f))
        root.addView(note)

        val grid = GridView(this)
        grid.numColumns = 3
        grid.horizontalSpacing = dp(4f).toInt()
        grid.verticalSpacing = dp(4f).toInt()
        grid.setPadding(dp(12f), dp(4f), dp(12f), dp(20f))
        grid.clipToPadding = false
        grid.adapter = Adapter(names)
        grid.setOnItemClickListener { _, _, position, _ -> showName(position) }
        root.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    /** The hadith reference in the language on screen, so a screen never mixes scripts. */
    private fun reference(): String =
        if (com.gprayer.app.core.LocaleHelper.tag() == "en") {
            NamesRepository.REFERENCE_EN
        } else {
            NamesRepository.REFERENCE
        }

    /**
     * الدوس على الاسم بيفتح معناه (سطرين عربي) + دليله من القرآن أو السنة لو موجود.
     * لو ملف المعاني لسه مش في الـassets، بيرجع لنص المرجع القديم بدل حوار فاضي.
     */
    private fun showName(position: Int) {
        val name = NamesRepository.names(this).getOrNull(position) ?: return
        val key = NamesRepository.keys(this).getOrNull(position).orEmpty()
        val meaning = NamesRepository.meanings(this)[key]
        if (meaning == null) {
            legacyDialog(name)
            return
        }
        val dialog = AlertDialog.Builder(this).setTitle(name).setPositiveButton(R.string.close, null).create()
        val body = TextView(this)
        body.text = meaning.meaning
        body.setTextColor(palette.text)
        body.textSize = 16f
        body.setLineSpacing(dp(4f).toFloat(), 1f)
        Fonts.body(body, this)
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(20f), dp(4f), dp(20f), dp(8f))
        wrap.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        if (meaning.evidence.isNotBlank()) {
            val proof = TextView(this)
            proof.text = "الدليل: " + meaning.evidence
            proof.setTextColor(palette.muted)
            proof.textSize = 13f
            proof.setLineSpacing(dp(3f).toFloat(), 1f)
            proof.setPadding(0, dp(10f), 0, 0)
            Fonts.body(proof, this)
            wrap.addView(proof, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        dialog.setView(wrap)
        dialog.show()
        val density = resources.displayMetrics.density
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = 18 * density
        bg.setColor(palette.card)
        bg.setStroke((1 * density).toInt(), palette.stroke)
        dialog.window?.setBackgroundDrawable(bg)
    }

    /** الحوار القديم: اسم + مرجع الحديث، لما مفيش معنى محفوظ للاسم. */
    private fun legacyDialog(name: String) {
        val dialog = AlertDialog.Builder(this)
            .setTitle(name)
            .setMessage(getString(R.string.names_dialog_body, reference()))
            .setPositiveButton(R.string.close, null)
            .create()
        dialog.show()
        val density = resources.displayMetrics.density
        val bg = android.graphics.drawable.GradientDrawable()
        bg.cornerRadius = 18 * density
        bg.setColor(palette.card)
        bg.setStroke((1 * density).toInt(), palette.stroke)
        dialog.window?.setBackgroundDrawable(bg)
    }

    private inner class Adapter(private val names: List<String>) : BaseAdapter() {
        override fun getCount(): Int = names.size
        override fun getItem(position: Int): Any = names[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val cell = TextView(this@NamesActivity)
            cell.text = names[position]
            cell.gravity = Gravity.CENTER
            cell.textSize = 15f
            cell.setTextColor(palette.text)
            cell.setPadding(dp(4f), dp(12f), dp(4f), dp(12f))
            cell.setBackgroundColor(palette.card)
            Fonts.body(cell, this@NamesActivity, isBold = true)
            return cell
        }
    }
}
