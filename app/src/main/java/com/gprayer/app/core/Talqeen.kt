package com.gprayer.app.core

/**
 * «التلقين»: الآية بصوت القارئ، وبعدها سكوت قدّ مدتها وزايد رُبع، وبعدين اللي بعدها —
 * لحد آخر المدى، ويقف في أي لحظة.
 *
 * الآية الطويلة على طفل مايصحّش تتسمّع مرة واحدة، فبتتقسم مقاطع قصيرة: القطع عند علامة
 * وقف لو فيه، وإلا كل ٨ كلمات. مدة المقطع بتتوزّع من مدة الآية الكلية بنسبة حروفه منها،
 * لأن التوقيتات اللي معانا هي بداية الآية ونهايتها بس — مفيش توقيت لكل مقطع، ومفيش
 * تسجيل جديد ولا مسار تنزيل جديد.
 *
 * SPEC (محمد، ٢ يناير): التلقين على الآيات، سكوت ١.٢٥× مدة المقطع، بدون حد أقصى،
 * ومقاطع قصيرة للآيات الطويلة.
 */
object Talqeen {

    /** علامات الوقف اللي بيتقطع عندها. علامة الوقف بتفضل في آخر المقطع اللي قبلها. */
    private val WAQF = setOf(
        'ۖ', 'ۗ', 'ۘ', 'ۙ', 'ۚ', 'ۛ', '۞', '؞', '؛', '،', '.', '!', '؟'
    )

    /** أكتر من كده كلمات في المقطع، والنص بيتقسم كل ٨ كلمات. */
    const val MAX_WORDS = 8

    /** السكوت بعد كل مقطع = ١.٢٥ × مدته. */
    const val SILENCE_FACTOR = 1.25

    /** مقطع واحد من الآية: نصه، وحدوده جوه ملف السورة بالملي ثانية. */
    data class Chunk(val text: String, val startMs: Long, val endMs: Long) {
        val lengthMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    }

    fun silenceMs(chunkMs: Long): Long = (chunkMs * SILENCE_FACTOR).toLong()

    /**
     * يقسم [text] إلى مقاطع. الآية القصيرة (٨ كلمات أو أقل) تفضل مقطع واحد زي ما هي،
     * والمدى الزمني بيغطي [totalMs] بالكامل بلا فراغ ولا تراكب.
     */
    fun split(text: String, totalMs: Long, maxWords: Int = MAX_WORDS): List<Chunk> {
        val clean = text.trim()
        if (clean.isEmpty()) return emptyList()
        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size <= maxWords) return listOf(Chunk(clean, 0L, totalMs))

        val pieces = ArrayList<List<String>>()
        var current = ArrayList<String>()
        for (word in words) {
            current.add(word)
            val waqf = word.any { it in WAQF }
            if (waqf || current.size >= maxWords) {
                pieces.add(current)
                current = ArrayList()
            }
        }
        if (current.isNotEmpty()) pieces.add(current)

        val texts = pieces.map { it.joinToString(" ") }
        if (texts.size <= 1) return listOf(Chunk(clean, 0L, totalMs))

        val totalChars = texts.sumOf { it.length }.coerceAtLeast(1)
        var consumed = 0
        return texts.mapIndexed { index, piece ->
            val start = totalMs * consumed / totalChars
            consumed += piece.length
            val end = if (index == texts.lastIndex) totalMs else totalMs * consumed / totalChars
            Chunk(piece, start, maxOf(end, start + 120L))
        }
    }
}
