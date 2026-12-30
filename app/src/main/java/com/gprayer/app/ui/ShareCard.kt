package com.gprayer.app.ui

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.core.content.FileProvider
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.Palette
import java.io.File
import java.io.FileOutputStream

/**
 * Renders a verse or a hadith as a picture, then hands it to the share sheet.
 * Drawn here rather than in XML so the text always fits and the theme travels with it.
 */
object ShareCard {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350

    /**
     * SPEC: the shared picture carries the verse, its commentary and where both came from —
     * a picture of the verse alone leaves the reader unable to tell what the explanation was
     * based on once it is out of the app.
     */
    fun shareAyah(
        activity: Activity,
        palette: Palette,
        surahName: String,
        ayah: Int,
        text: String,
        tafsir: String? = null,
        tafsirSource: String? = null
    ) {
        val place = activity.getString(R.string.share_card_ayah, surahName, ayah)
        val footer = buildString {
            append(place)
            val source = tafsirSource?.takeIf { it.isNotBlank() }
            if (source != null) {
                append(" · ")
                append(source)
            }
        }
        share(
            activity, palette, text, footer,
            "ayah_${ayah}_${System.currentTimeMillis()}",
            commentary = tafsir?.takeIf { it.isNotBlank() }
        )
    }

    fun shareHadith(activity: Activity, palette: Palette, number: Int, text: String, source: String) {
        val footer = activity.getString(R.string.share_card_hadith, source, number)
        share(activity, palette, text, footer, "hadith_${number}_${System.currentTimeMillis()}")
    }

    fun share(
        activity: Activity,
        palette: Palette,
        body: String,
        footer: String,
        name: String,
        commentary: String? = null
    ) {
        val bitmap = render(activity, palette, body, footer, commentary)
        val dir = File(activity.cacheDir, "shared")
        dir.mkdirs()
        val file = File(dir, "$name.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val uri: Uri = FileProvider.getUriForFile(activity, activity.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.startActivity(Intent.createChooser(intent, activity.getString(R.string.share_via)))
    }

    /** Shares a picture the caller has already drawn, through the same chooser. */
    fun shareBitmap(activity: Activity, bitmap: Bitmap, name: String) {
        val dir = File(activity.cacheDir, "shared")
        dir.mkdirs()
        val file = File(dir, "$name.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri: Uri = FileProvider.getUriForFile(activity, activity.packageName + ".files", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        activity.startActivity(Intent.createChooser(intent, activity.getString(R.string.share_via)))
    }

    private fun render(
        activity: Activity,
        palette: Palette,
        body: String,
        footer: String,
        commentary: String? = null
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.bgDeep)

        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = palette.gold
            alpha = 150
        }
        canvas.drawRoundRect(RectF(36f, 36f, WIDTH - 36f, HEIGHT - 36f), 40f, 40f, frame)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.text
            textSize = 52f
            typeface = Fonts.displayLight(activity)
            textAlign = Paint.Align.RIGHT
        }
        val maxWidth = WIDTH - 160f
        val lines = wrap(body, paint, maxWidth)
        val lineHeight = 88f
        var y = 220f
        for (line in lines) {
            canvas.drawText(line, WIDTH - 80f, y, paint)
            y += lineHeight
        }

        // The commentary sits under the verse, smaller and quieter, so the verse stays the point.
        val note = commentary?.let {
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.text
                textSize = 34f
                typeface = Fonts.regular(activity)
                textAlign = Paint.Align.RIGHT
            } to it
        }
        if (note != null) {
            var noteY = y + 30f
            for (line in wrap(note.second, note.first, maxWidth).take(8)) {
                canvas.drawText(line, WIDTH - 80f, noteY, note.first)
                noteY += 56f
            }
        }

        val foot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.gold
            textSize = 36f
            typeface = Fonts.bold(activity)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(footer, WIDTH / 2f, HEIGHT - 130f, foot)

        val brand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.muted
            textSize = 28f
            typeface = Fonts.regular(activity)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(activity.getString(R.string.app_name), WIDTH / 2f, HEIGHT - 74f, brand)
        return bitmap
    }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(' ')
        val lines = ArrayList<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }
}
