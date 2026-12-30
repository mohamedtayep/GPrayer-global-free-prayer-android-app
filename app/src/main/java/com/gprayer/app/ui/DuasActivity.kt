package com.gprayer.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette

/** Duas and ruqya, chapter by chapter, from Hisn al-Muslim (bundled). */
class DuasActivity : BaseActivity(), BottomNav.Tabbed {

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
        val chapters = AdhkarRepository.chapters(this)
        setContentView(build(chapters))
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    private fun build(chapters: List<com.gprayer.app.core.DhikrChapter>): View {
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
        back.background = null
        back.setColorFilter(palette.text)
        back.setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
        back.setOnClickListener { finish() }
        header.addView(back, LinearLayout.LayoutParams(dp(44f), dp(44f)))

        val title = TextView(this)
        title.text = getString(R.string.duas_title)
        title.setTextColor(palette.gold)
        title.textSize = 24f
        Fonts.headline(title, this)
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)

        val hint = TextView(this)
        hint.text = getString(R.string.duas_hint) +
            if (com.gprayer.app.core.LocaleHelper.tag() == "en") "\n" + getString(R.string.arabic_only_note) else ""
        hint.setTextColor(palette.muted)
        hint.textSize = 12f
        Fonts.body(hint, this)
        hint.setPadding(dp(20f), 0, dp(20f), dp(10f))
        root.addView(hint)

        val list = ListView(this)
        list.divider = null
        list.dividerHeight = dp(6f).toInt()
        list.setPadding(dp(16f), 0, dp(16f), dp(24f))
        list.clipToPadding = false
        list.adapter = Adapter(chapters)
        list.setOnItemClickListener { _, _, position, _ ->
            val chapter = chapters[position]
            startActivity(
                Intent(this, AdhkarChapterActivity::class.java)
                    .putExtra(AdhkarChapterActivity.EXTRA_ID, chapter.id)
                    .putExtra(AdhkarChapterActivity.EXTRA_TITLE, chapter.title)
            )
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return root
    }

    private inner class Adapter(private val chapters: List<com.gprayer.app.core.DhikrChapter>) : BaseAdapter() {
        override fun getCount(): Int = chapters.size
        override fun getItem(position: Int): Any = chapters[position]
        override fun getItemId(position: Int): Long = chapters[position].id.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = LinearLayout(this@DuasActivity)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setBackgroundColor(palette.card)
            row.setPadding(dp(14f), dp(14f), dp(14f), dp(14f))

            val text = TextView(this@DuasActivity)
            text.text = chapters[position].title
            text.setTextColor(palette.text)
            text.textSize = 15f
            Fonts.body(text, this@DuasActivity)
            row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val count = TextView(this@DuasActivity)
            count.text = Digits.of(chapters[position].items.size)
            count.setTextColor(palette.gold)
            count.textSize = 12f
            Fonts.body(count, this@DuasActivity, isBold = true)
            row.addView(count)
            return row
        }
    }
}
