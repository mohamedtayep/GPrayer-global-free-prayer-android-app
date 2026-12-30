package com.gprayer.app

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.LocaleHelper
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Every language the app offers has to carry every string. A missing key falls back to the
 * Arabic file, which is how an English screen ends up with an Arabic row in the middle of it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class LocaleCoverageTest {

    /**
     * Keys whose value is the same in every language on purpose: names and content, not UI.
     * أسماء الأعلام والمناسبات لا تُترجم: «حفص» اسم راوٍ، و«رمضان» شهر — بتتكتب زي ما هي
     * بالفارسية والعربية. اللي مش اسم علم بيتترجم فعلًا (زي delete و size_medium).
     */
    private val allowed = setOf(
        "app_name", "about_app_name", "quran_uthmani", "basmala",
        "riwaya_hafs", "occasion_ramadan", "imsakiyya_ramadan_day",
        // أسماء الكتب والمصطلحات اللي بتتكتب زي ما هي بالأردو والفارسية
        "lib_tab_hisn", "lib_tab_muslim", "mark_tadabbur", "mark_wird",
        "mushaf_section_hifz", "sheet_tab_hifz", "tajweed_madd"
    )

    private fun contextFor(tag: String): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return base.createConfigurationContext(config)
    }

    @Test
    fun everyLanguageCarriesEveryString() {
        val base = contextFor("ar")
        val baseId = base.resources.getIdentifier("first_run_next", "string", base.packageName)
        val problems = ArrayList<String>()
        // اللغات اللي ليها موارد فعلًا (المنزّلة). المنتظرة (PLANNED) مالهاش ملفات لسه
        // وبتنزل هنا أول ما ملف الترجمة يوصل.
        for (tag in LocaleHelper.SHIPPED) {
            if (tag == "ar") continue
            val localized = contextFor(tag)
            val missing = ArrayList<String>()
            val arabic = ArrayList<String>()
            for (name in allKeys()) {
                val id = localized.resources.getIdentifier(name, "string", localized.packageName)
                if (id == 0) {
                    missing.add(name)
                    continue
                }
                val value = localized.resources.getString(id)
                val arabicId = base.resources.getIdentifier(name, "string", base.packageName)
                if (arabicId == 0) continue
                // A value that is still the Arabic file's text means the key was never
                // translated: the screen would show Arabic under an English label.
                if (name !in allowed && value == base.resources.getString(arabicId) && hasArabic(value)) {
                    arabic.add(name)
                }
            }
            if (missing.isNotEmpty()) problems.add("$tag missing ${missing.size}: ${missing.take(12)}")
            if (arabic.isNotEmpty()) problems.add("$tag still Arabic ${arabic.size}: ${arabic.take(12)}")
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
        assertTrue("no string was checked at all", baseId != 0)
    }

    /** Every string key the app ships, taken from the generated R class. */
    private fun allKeys(): List<String> =
        R.string::class.java.fields.map { it.name }.sorted()

    private fun hasArabic(text: String): Boolean = text.any { it.code in 0x0600..0x06FF }
}
