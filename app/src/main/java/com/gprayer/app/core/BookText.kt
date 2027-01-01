package com.gprayer.app.core

/**
 * تنظيف نص الكتب قبل عرضه (عيب بصري من Test Lab، ٢ يناير):
 * - `<br>` كان بيطلع حرفيًا في وش القارئ ويكسر السطر.
 * - مراجع الحديث كانت بتطلع خام: `[رقم:13]` بأقواس إنجليزية ونقطتين.
 * - الأقواس المربعة في سطر المراجع كانت بتتعكس في العرض من اليمين للشمال
 *   (`الْبُخَارِيُّ ]، [وَمُسْلِمٌ`) — الأقواس العربية «» بتترسم صح في الاتجاهين.
 *
 * التنظيف هنا مش في الأصول: المحتوى زي ما هو، والعرض هو اللي بيتصلّح.
 */
object BookText {

    private val BR = Regex("""<\s*br\s*/?\s*>""", RegexOption.IGNORE_CASE)
    private val REF = Regex("""\[\s*رقم\s*:\s*([0-9٠-٩]+)\s*]""")

    fun clean(raw: String): String {
        var text = raw.replace("\r", "")
        text = BR.replace(text, "\n")
        // [رقم:13] ← (١٣) بأرقام عربية، من غير كلمة «رقم» ومكررة في كل سطر
        text = REF.replace(text) { m ->
            "(" + Digits.of(m.groupValues[1]) + ")"
        }
        // أي أقواس مربعة باقية (سطر المراجع) بتتحول لأقواس عربية بتترسم صح في RTL
        text = text.replace('[', '«').replace(']', '»')
        return text
    }
}
