package com.gprayer.app.core

import android.content.Context
import android.graphics.Color
import org.json.JSONObject

/**
 * SPEC: design v20 — six rule families, each with one colour. The dark values are the
 * design's own; the light values are the ones checked against the reader's light surface.
 * Nothing here classifies a rule: the category of every rule comes from the shipped
 * `tajweed_categories.json`, which is generated with the annotation pack itself.
 */
object TajweedColors {

    const val MADD = "madd"
    const val GHUNNAH = "ghunnah"
    const val QALQALAH = "qalqalah"
    const val IKHFA = "ikhfa"
    const val IDGHAM = "idgham"
    const val IQLAB = "iqlab"
    const val NONE = "uncoloured"

    /** The surface the reader actually draws on, so contrast is checked on the real paper. */
    const val DARK_PAPER = 0xFF0E1512.toInt()
    const val LIGHT_PAPER = 0xFFF6F1E7.toInt()

    private val DARK = mapOf(
        MADD to 0xFFE3A857.toInt(),
        GHUNNAH to 0xFF6FBF8B.toInt(),
        QALQALAH to 0xFF62A8DB.toInt(),
        IKHFA to 0xFFB48BD6.toInt(),
        IDGHAM to 0xFFD98A6A.toInt(),
        IQLAB to 0xFFE2738C.toInt()
    )

    private val LIGHT = mapOf(
        MADD to 0xFF8F5D18.toInt(),
        GHUNNAH to 0xFF33744A.toInt(),
        QALQALAH to 0xFF256CA0.toInt(),
        IKHFA to 0xFF8948BE.toInt(),
        IDGHAM to 0xFFA64E2A.toInt(),
        IQLAB to 0xFFC3284B.toInt()
    )

    private var byRule: Map<String, String>? = null

    /** rule id -> category, in the pack's own rule order. */
    fun mapping(context: Context): Map<String, String> {
        byRule?.let { return it }
        val out = HashMap<String, String>()
        try {
            val root = JSONObject(Assets.text(context, "tajweed_categories.json"))
            val ids = root.optJSONArray("ruleIds") ?: return out
            val categories = root.optJSONArray("byIndex") ?: return out
            for (i in 0 until minOf(ids.length(), categories.length())) {
                out[ids.optString(i)] = categories.optString(i, NONE)
            }
        } catch (e: Exception) {
            // No map means no colour: the page keeps its own ink rather than a guess.
        }
        byRule = out
        return out
    }

    fun categoryOf(context: Context, ruleId: String): String = mapping(context)[ruleId] ?: NONE

    fun colorFor(category: String, night: Boolean): Int? =
        (if (night) DARK else LIGHT)[category]

    /** WCAG relative luminance, used by the contrast test on the reader's real surface. */
    fun contrast(foreground: Int, background: Int): Double {
        val a = luminance(foreground)
        val b = luminance(background)
        val lighter = maxOf(a, b)
        val darker = minOf(a, b)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun luminance(color: Int): Double {
        fun channel(value: Int): Double {
            val c = value / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(Color.red(color)) +
            0.7152 * channel(Color.green(color)) +
            0.0722 * channel(Color.blue(color))
    }
}
