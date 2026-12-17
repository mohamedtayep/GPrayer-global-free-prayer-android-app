package com.gprayer.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.UpdateLinks

/** Local rating: stars and an optional comment, kept on the device, never uploaded. */
class RateActivity : BaseActivity() {

    private lateinit var palette: Palette
    private lateinit var stars: Array<TextView>
    private lateinit var comment: EditText
    private var rating = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Palette.of(this)
        applyPaletteToStatusBar()

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(palette.bg)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20f), dp(16f), dp(20f), dp(28f))
        scroll.addView(root)
        setContentView(scroll)

        val title = TextView(this)
        title.text = getString(R.string.rate_title)
        title.textSize = 22f
        title.setTextColor(palette.gold)
        Fonts.headline(title, this)
        root.addView(title)

        val note = TextView(this)
        note.text = getString(R.string.rate_note)
        note.textSize = 12f
        note.setTextColor(palette.muted)
        note.setPadding(0, dp(6f), 0, dp(16f))
        Fonts.body(note, this)
        root.addView(note)

        val starRow = LinearLayout(this)
        starRow.orientation = LinearLayout.HORIZONTAL
        starRow.gravity = Gravity.CENTER
        stars = Array(5) { index ->
            val star = TextView(this)
            star.text = "☆"
            star.textSize = 34f
            star.setTextColor(palette.gold)
            star.setPadding(dp(6f), 0, dp(6f), 0)
            star.setOnClickListener {
                rating = index + 1
                paintStars()
            }
            starRow.addView(star)
            star
        }
        root.addView(starRow)

        rating = Prefs.ratingStars
        paintStars()

        comment = EditText(this)
        comment.hint = getString(R.string.rate_comment_hint)
        comment.setText(Prefs.ratingComment)
        comment.setTextColor(palette.text)
        comment.setHintTextColor(palette.muted)
        comment.setBackgroundResource(R.drawable.chip_bg)
        comment.setPadding(dp(14f), dp(10f), dp(14f), dp(10f))
        comment.minLines = 3
        comment.gravity = Gravity.TOP or Gravity.START
        Fonts.body(comment, this)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(16f)
        root.addView(comment, lp)

        root.addView(button(getString(R.string.rate_save)) {
            Prefs.ratingStars = rating
            Prefs.ratingComment = comment.text.toString()
            Toast.makeText(this, R.string.rate_saved, Toast.LENGTH_SHORT).show()
        })

        root.addView(button(getString(R.string.rate_send_whatsapp)) {
            Prefs.ratingStars = rating
            Prefs.ratingComment = comment.text.toString()
            open(Uri.parse(SUPPORT_URL))
        })

        root.addView(button(getString(R.string.rate_share_app)) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, getString(R.string.rate_share_body, UpdateLinks.target()))
            }
            try {
                startActivity(Intent.createChooser(intent, getString(R.string.rate_share_app)))
            } catch (e: Exception) {
                Toast.makeText(this, R.string.update_no_browser, Toast.LENGTH_SHORT).show()
            }
        })
    }

    /** The message WhatsApp opens with: the rating, the user's own words, and what build it came from. */
    private fun whatsappMessage(): String {
        val version = try {
            val info = packageManager.getPackageInfo(packageName, 0)
            info.versionName.orEmpty() + " (" + (if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()) + ")"
        } catch (e: Exception) {
            ""
        }
        val device = (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).trim()
        return buildString {
            append(getString(R.string.rate_whatsapp_body, rating))
            val words = comment.text.toString().trim()
            if (words.isNotEmpty()) {
                append("\n")
                append(words)
            }
            append("\n")
            append(getString(R.string.rate_whatsapp_meta, version, device, android.os.Build.VERSION.RELEASE))
        }
    }

    private fun paintStars() {
        stars.forEachIndexed { index, star ->
            star.text = if (index < rating) "★" else "☆"
            star.setTextColor(if (index < rating) palette.gold else palette.muted)
        }
    }

    private fun open(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.update_no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    private fun button(text: String, action: () -> Unit): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.textSize = 14f
        tv.gravity = Gravity.CENTER
        tv.setTextColor(palette.gold)
        tv.setBackgroundResource(R.drawable.chip_bg)
        tv.setPadding(dp(16f), dp(11f), dp(16f), dp(11f))
        Fonts.body(tv, this, true)
        tv.setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(12f)
        tv.layoutParams = lp
        return tv
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val SUPPORT_URL = "https://mohamedtayep.github.io/GPrayer-global-free-prayer-android-app/support.html"
    }
}
