package com.gprayer.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.AdhkarRepository
import com.gprayer.app.core.DhikrItem
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette

/** One chapter of Hisn al-Muslim: the words, how many times, and the source. */
class AdhkarChapterActivity : BaseActivity(), BottomNav.Tabbed {

    /** الشاشة بتعلن تابها بنفسها؛ البار بيقرأ منها مش بيحسبه */
    override val tab = BottomNav.LIBRARY


    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
    }

    private lateinit var palette: Palette
    private var items: List<DhikrItem> = emptyList()

    /** How many times each remembrance has been said since the screen opened. */


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reader_list)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        val id = intent.getIntExtra(EXTRA_ID, AdhkarRepository.MORNING_EVENING)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()

        findViewById<ImageButton>(R.id.btnBack).apply {
            setColorFilter(palette.text)
            setOnClickListener { finish() }
        }
        val header = findViewById<TextView>(R.id.screenTitle)
        header.text = title
        Fonts.headline(header, this)
        val sub = findViewById<TextView>(R.id.screenSub)
        Fonts.body(sub, this)
        // SPEC: the source is one line, always - a long attribution is cut with an ellipsis
        // instead of wrapping into a second line that leaves a stray word behind.
        sub.maxLines = 1
        sub.ellipsize = android.text.TextUtils.TruncateAt.END
        sub.text = getString(R.string.adhkar_source)

        chapterId = id
        // SPEC: the masbaha belongs to the morning and evening adhkar, not to a library card of
        // its own - it opens from the chapter the reader is already counting in.
        if (id == AdhkarRepository.MORNING_EVENING) {
            sub.isClickable = true
            sub.setOnClickListener {
                startActivity(android.content.Intent(this, com.gprayer.app.ui.TasbihActivity::class.java))
            }
            sub.text = getString(R.string.adhkar_source) + " · " + getString(R.string.tools_tasbih)
        }
        // القائمة بتتقري مرة واحدة قبل أي listener: العيب الحقيقي (٢ يناير، من Test Lab)
        // إن زرار التصفير كان بيعمل findViewById وقت الضغط، ولو الشاشة اتعاد بناؤها
        // (دوران/إعادة إنشاء) النداء بيرجع null → NullPointerException على getAdapter.
        // الإشارة المحفوظة هنا مش بتتايم أبدًا، والحماية `?.` بتغطي أي حالة تانية.
        val list = findViewById<ListView?>(R.id.readerList)
        // بند ٢٧: تصفير عدّادات الفصل. الزرار ظاهر في الهيدر، وبيأكّد قبل ما يمسح.
        findViewById<TextView>(R.id.btnReset).apply {
            setTextColor(palette.muted)
            setOnClickListener {
                // زي زرار التصفير في المسبحة بالظبط: ضغطة واحدة + تأكيد مرئي، من غير حوار.
                com.gprayer.app.core.AdhkarCounts.clearChapter(this@AdhkarChapterActivity, id)
                (list?.adapter as? android.widget.BaseAdapter)?.notifyDataSetChanged()
                Toast.makeText(this@AdhkarChapterActivity, R.string.tasbih_reset_done, Toast.LENGTH_SHORT).show()
            }
        }
        val chapter = AdhkarRepository.chapter(this, id)
        items = chapter?.items ?: emptyList()

        list?.adapter = Adapter()
        list?.setOnItemClickListener { _, _, position, _ ->
            val item = items[position]
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(title, item.text))
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
    }

    private var chapterId = 0

    /** بنية الصف المعاد استخدامه — بتتحفظ في tag الصف (بند ٢٨). */
    private class Holder(
        val row: LinearLayout,
        val body: TextView,
        val chip: TextView,
        val repeat: TextView
    )

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = position.toLong()

        /**
         * بند ٢٨ (من المراجعة): الصف كان بيتبني من الأول في كل نداء و`convertView` بيتجاهل،
         * فالتمرير بيقطع. دلوقتي الصف بيتبني مرة وبيتعاد استخدامه: البنية بتتحفظ في tag،
         * والقيم بس اللي بتتغيّر. الشيب بقى موجود دايمًا وبيتخفي لما الذكر مالوش رقم مرجع،
         * عشان صف معاد استخدامه ما يورّثش شيب الصف اللي قبله.
         */
        /** رقم المرجع لكل ذكر — الحساب مش رخيص، فبيتحسب مرة ويفضل (-١ يعني مفيش). */
        private val referenceCache = HashMap<String, Int>()

        private fun referenceOf(item: com.gprayer.app.core.DhikrItem): Int? {
            val cached = referenceCache[item.text]
            if (cached != null) return if (cached < 0) null else cached
            val found = com.gprayer.app.core.AdhkarAttribution.hisnNumber(
                this@AdhkarChapterActivity,
                intent.getIntExtra(EXTRA_ID, AdhkarRepository.MORNING_EVENING),
                item.text
            )
            referenceCache[item.text] = found ?: -1
            return found
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val density = resources.displayMetrics.density
            val item = items[position]
            val holder: Holder
            val row: LinearLayout
            val reused = convertView as? LinearLayout
            val cached = reused?.tag as? Holder
            if (cached != null) {
                holder = cached
                row = reused
            } else {
                // SPEC: design 05 — one flat block per remembrance: the words, then a chip with
                // the book's own entry number, and the counter when the dhikr is repeated.
                row = LinearLayout(this@AdhkarChapterActivity)
                row.orientation = LinearLayout.VERTICAL
                row.setPadding(
                    (20 * density).toInt(), (16 * density).toInt(),
                    (20 * density).toInt(), (16 * density).toInt()
                )
                row.background = androidx.core.content.ContextCompat.getDrawable(
                    this@AdhkarChapterActivity, R.drawable.row_bottom_border
                )

                val body = TextView(this@AdhkarChapterActivity)
                body.textSize = 19f
                body.setTextColor(palette.text)
                body.typeface = Fonts.script(this@AdhkarChapterActivity)
                body.setLineSpacing(0f, 1.95f)
                body.gravity = Gravity.START
                row.addView(body)

                val foot = LinearLayout(this@AdhkarChapterActivity)
                foot.orientation = LinearLayout.HORIZONTAL
                foot.gravity = Gravity.CENTER_VERTICAL
                row.addView(foot, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = (6 * density).toInt() })

                val chipView = chip("")
                foot.addView(chipView)

                val repeat = TextView(this@AdhkarChapterActivity)
                repeat.textSize = 11f
                repeat.typeface = Fonts.regular(this@AdhkarChapterActivity)
                foot.addView(repeat, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = (8 * density).toInt() })

                holder = Holder(row, body, chipView, repeat)
                row.tag = holder
            }

            holder.body.text = item.text

            val reference = referenceOf(item)
            if (reference == null) {
                holder.chip.visibility = View.GONE
            } else {
                holder.chip.visibility = View.VISIBLE
                holder.chip.text = getString(
                    R.string.adhkar_reference,
                    com.gprayer.app.core.Digits.of(reference)
                )
            }

            val done = com.gprayer.app.core.AdhkarCounts.get(
                this@AdhkarChapterActivity, chapterId, item.text
            )
            holder.repeat.text = counterLabel(item)
            holder.repeat.setTextColor(if (done >= item.repeat) palette.accent else palette.muted)
            // SPEC: a small counter beside every remembrance — tap it once for each repetition.
            holder.repeat.isClickable = true
            holder.repeat.setOnClickListener {
                val now = com.gprayer.app.core.AdhkarCounts.get(
                    this@AdhkarChapterActivity, chapterId, item.text
                ) + 1
                val next = if (now > item.repeat) 0 else now
                com.gprayer.app.core.AdhkarCounts.set(
                    this@AdhkarChapterActivity, chapterId, item.text, next
                )
                holder.repeat.text = counterLabel(item)
                holder.repeat.setTextColor(
                    if (next >= item.repeat) palette.accent else palette.muted
                )
            }
            return row
        }

        private fun counterLabel(item: com.gprayer.app.core.DhikrItem): String {
            val done = com.gprayer.app.core.AdhkarCounts.get(this@AdhkarChapterActivity, chapterId, item.text)
            val total = item.repeat
            // بلاغ محمد (٢ يناير): «تُقال مرة واحدة» جنب ذكر المفروض ٧ مرات. العدّاد كان بيعرض
            // «٠ / ٧» والصف بيتقري كأنه مرة واحدة. قبل أول عدّة بقى مكتوب صريح
            // «تُقال ٧ مرات»، وبعدها «١ / ٧» — نفس صياغة المسبحة بالظبط.
            return when {
                total <= 1 -> getString(R.string.adhkar_repeat_once)
                done <= 0 -> getString(R.string.adhkar_repeat_times, com.gprayer.app.core.Digits.of(total))
                else -> getString(R.string.adhkar_counter, com.gprayer.app.core.Digits.of(done), com.gprayer.app.core.Digits.of(total))
            }
        }

        /** The small outlined pill the design uses for a source. */
        private fun chip(text: String): TextView {
            val density = resources.displayMetrics.density
            val view = TextView(this@AdhkarChapterActivity)
            view.text = text
            view.textSize = 11f
            view.setTextColor(palette.muted)
            view.typeface = Fonts.regular(this@AdhkarChapterActivity)
            view.setPadding((8 * density).toInt(), (2 * density).toInt(), (8 * density).toInt(), (2 * density).toInt())
            val background = android.graphics.drawable.GradientDrawable()
            background.cornerRadius = 20f * density
            background.setColor(android.graphics.Color.TRANSPARENT)
            background.setStroke(density.toInt().coerceAtLeast(1), palette.divider)
            view.background = background
            return view
        }
    }
}
