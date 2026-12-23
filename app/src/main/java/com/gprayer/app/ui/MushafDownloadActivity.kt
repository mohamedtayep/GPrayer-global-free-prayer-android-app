package com.gprayer.app.ui

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.AppTheme
import com.gprayer.app.core.Digits
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.MushafImages
import com.gprayer.app.core.MushafParts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import kotlin.concurrent.thread

/**
 * The pages as parts of twenty, for the reading that is on now.
 *
 * SPEC (محمد): «مجموعتين منفصلتين (نهاري وليلي)… كل ثيم يتقسم أجزاء (~٢٠ صفحة/جزء، ~٣.٥ ميجا)
 * تنزيل تدريجي عند الحاجة… اعرض للمستخدم حجم كل جزء قبل ما ينزّل». So the list is the parts of
 * the active reading only, each with its own size, and nothing is fetched until it is asked for.
 */
class MushafDownloadActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var progress: android.widget.ProgressBar
    private lateinit var state: TextView
    private lateinit var action: TextView
    private lateinit var list: ListView
    private var busy = false

    private val night: Boolean get() = Prefs.theme != AppTheme.WHITE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()
        setContentView(R.layout.activity_mushaf_download)

        progress = findViewById(R.id.packProgress)
        state = findViewById(R.id.packState)
        action = findViewById(R.id.packAction)
        list = findViewById(R.id.partList)
        progress.max = 100
        list.adapter = Adapter()
        list.setOnItemClickListener { _, _, position, _ -> download(position + 1) }
        action.setOnClickListener { downloadAll() }
        paint()
    }

    private fun paint() {
        val total = (1..MushafParts.PART_COUNT).sumOf { MushafParts.sizeBytes(this, it, night) }
        val ready = MushafParts.readyCount(this, night)
        findViewById<TextView>(R.id.packTitle).text = getString(R.string.mushaf_download_title)
        Fonts.body(findViewById(R.id.packTitle), this)
        findViewById<TextView>(R.id.packSize).text = getString(
            R.string.mushaf_parts_size,
            getString(if (night) R.string.mushaf_parts_night else R.string.mushaf_parts_day),
            MushafParts.sizeLabel(total),
            Digits.of(MushafParts.PART_COUNT.toString())
        )
        Fonts.body(findViewById(R.id.packSize), this)
        Fonts.body(state, this)
        Fonts.body(action, this)
        state.text = getString(
            R.string.mushaf_parts_ready,
            Digits.of(ready.toString()),
            Digits.of(MushafParts.PART_COUNT.toString())
        )
        progress.progress = ready * 100 / MushafParts.PART_COUNT
        action.text = getString(if (ready == MushafParts.PART_COUNT) R.string.mushaf_parts_done else R.string.mushaf_parts_all)
        (list.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun download(part: Int) {
        if (busy) return
        if (MushafParts.isReady(this, part, night)) return
        busy = true
        val dark = night
        thread {
            val ok = MushafParts.fetchPart(this, part, dark) { pct ->
                runOnUiThread { progress.progress = pct; state.text = getString(R.string.mushaf_parts_working, Digits.of(part.toString())) }
            }
            runOnUiThread {
                busy = false
                paint()
                if (!ok) state.text = getString(R.string.mushaf_download_failed)
            }
        }
    }

    private fun downloadAll() {
        if (busy) return
        busy = true
        val dark = night
        thread {
            for (part in 1..MushafParts.PART_COUNT) {
                if (MushafParts.isReady(this, part, dark)) continue
                val ok = MushafParts.fetchPart(this, part, dark) { pct ->
                    runOnUiThread {
                        progress.progress = ((part - 1) * 100 + pct) / MushafParts.PART_COUNT
                        state.text = getString(R.string.mushaf_parts_working, Digits.of(part.toString()))
                    }
                }
                if (!ok) break
            }
            runOnUiThread { busy = false; paint() }
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount(): Int = MushafParts.PART_COUNT
        override fun getItem(position: Int): Any = position + 1
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val part = position + 1
            val row = LinearLayout(this@MushafDownloadActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(4f), dp(12f), dp(4f), dp(12f))
            }
            val name = TextView(this@MushafDownloadActivity).apply {
                text = getString(
                    R.string.mushaf_part_row,
                    Digits.of(part.toString()),
                    Digits.of(MushafParts.firstPage(part).toString()),
                    Digits.of(MushafParts.lastPage(part).toString())
                )
                textSize = 14.5f
                setTextColor(palette.text)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                Fonts.body(this, this@MushafDownloadActivity)
            }
            val size = TextView(this@MushafDownloadActivity).apply {
                text = if (MushafParts.isReady(this@MushafDownloadActivity, part, night)) getString(R.string.mushaf_part_ready)
                else getString(R.string.mushaf_part_size, MushafParts.sizeLabel(MushafParts.sizeBytes(this@MushafDownloadActivity, part, night)))
                textSize = 12.5f
                setTextColor(palette.muted)
                gravity = Gravity.END
                Fonts.body(this, this@MushafDownloadActivity)
            }
            row.addView(name)
            row.addView(size)
            return row
        }
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
}
