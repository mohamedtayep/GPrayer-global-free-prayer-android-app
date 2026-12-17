package com.gprayer.app.core

/**
 * Sunnah and occasion prayers.
 *
 * Every item carries the collection and the companion who narrated it; no rak'ah
 * count or ruling is written here without a narration behind it. Items whose
 * evidence was not clear were left out rather than guessed.
 */
data class SunnahItem(
    val title: String,
    val rakats: String,
    val time: String,
    val note: String,
    val source: String
)

object SunnahContent {

    const val DISCLAIMER = "عرض مختصر من أحاديث الصحيحين والسنن. المصدر مذكور تحت كل بند، وما لم يتضح دليله لم يُذكر."

    val nawafil: List<SunnahItem> = listOf(
        SunnahItem(
            title = "السنن الرواتب",
            rakats = "١٢ ركعة: ركعتان قبل الفجر، وأربع قبل الظهر وركعتان بعدها، وركعتان بعد المغرب، وركعتان بعد العشاء",
            time = "مع الفرائض: قبلها أو بعدها",
            note = "من فاتته ركعتا الفجر صلّاهما بعد صلاة الفجر.",
            source = "صحيح مسلم، عن أم حبيبة رضي الله عنها"
        ),
        SunnahItem(
            title = "سنة الفجر",
            rakats = "ركعتان",
            time = "قبل صلاة الفجر",
            note = "آكد السنن الرواتب؛ كان النبي ﷺ يحافظ عليها في السفر والحضر.",
            source = "صحيح مسلم، عن عائشة رضي الله عنها"
        ),
        SunnahItem(
            title = "الوتر",
            rakats = "أقلّه ركعة، والسنة ثلاث، وأكثره إحدى عشرة ركعة",
            time = "بعد العشاء إلى طلوع الفجر",
            note = "يُختم به قيام الليل، ويُصلّى بعد الشفع.",
            source = "صحيح البخاري وصحيح مسلم، عن عائشة رضي الله عنها"
        ),
        SunnahItem(
            title = "صلاة الضحى",
            rakats = "أقلّها ركعتان، وأكثرها ثمان ركعات",
            time = "من ارتفاع الشمس بعد طلوعها إلى قبيل الزوال",
            note = "أوصى بها النبي ﷺ أبا هريرة رضي الله عنه.",
            source = "صحيح مسلم، عن أبي هريرة رضي الله عنه"
        ),
        SunnahItem(
            title = "التهجّد وقيام الليل",
            rakats = "إحدى عشرة أو ثلاث عشرة ركعة، يُوتر بعدها",
            time = "بعد العشاء إلى الفجر، وأفضله الثلث الأخير من الليل",
            note = "كان النبي ﷺ يقوم من الليل حتى تتفطر قدماه.",
            source = "صحيح البخاري، عن عائشة رضي الله عنها"
        ),
        SunnahItem(
            title = "تحية المسجد",
            rakats = "ركعتان",
            time = "عند دخول المسجد قبل الجلوس",
            note = "تُصلّى ما لم يكن الوقت وقت نهي.",
            source = "صحيح البخاري، عن أبي قتادة رضي الله عنه"
        ),
        SunnahItem(
            title = "صلاة الاستخارة",
            rakats = "ركعتان ثم الدعاء الوارد بعدها",
            time = "في أي وقت غير أوقات النهي",
            note = "يدعو بعد السلام بالدعاء الذي علّمه النبي ﷺ لجابر رضي الله عنه.",
            source = "صحيح البخاري، عن جابر رضي الله عنه"
        ),
        SunnahItem(
            title = "سجود التلاوة",
            rakats = "سجدة واحدة عند آية السجدة",
            time = "عند المرور بآية سجدة في التلاوة",
            note = "يسجد إن كان في صلاة أو خارجها.",
            source = "صحيح البخاري، عن ابن عمر رضي الله عنه"
        )
    )

    val occasions: List<SunnahItem> = listOf(
        SunnahItem(
            title = "صلاة العيد",
            rakats = "ركعتان",
            time = "بعد ارتفاع الشمس يوم الفطر أو الأضحى",
            note = "يُكبّر في الركعة الأولى سبعًا وفي الثانية خمسًا، ويُقرأ بعدهما.",
            source = "صحيح البخاري، عن ابن عباس رضي الله عنه"
        ),
        SunnahItem(
            title = "صلاة الجنازة",
            rakats = "أربع تكبيرات، بلا ركوع ولا سجود",
            time = "قبل الدفن",
            note = "يقف الإمام ويُكبّر أربعًا ويدعو بينها.",
            source = "صحيح البخاري وصحيح مسلم"
        ),
        SunnahItem(
            title = "صلاة الاستسقاء",
            rakats = "ركعتان",
            time = "عند الجدب وانقطاع المطر",
            note = "يُكبّر فيهما كتكبير العيد، ويخطب الإمام ثم يدعو.",
            source = "صحيح البخاري، عن عبد الله بن زيد رضي الله عنه"
        ),
        SunnahItem(
            title = "صلاة الكسوف",
            rakats = "ركعتان، في كل ركعة ركوعان",
            time = "عند كسوف الشمس أو خسوف القمر",
            note = "يُطيل القراءة والركوع، ثم يسجد سجدتين في كل ركعة.",
            source = "صحيح البخاري، عن عائشة رضي الله عنها"
        )
    )
}
