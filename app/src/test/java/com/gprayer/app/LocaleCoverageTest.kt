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

    /** Keys whose value is the same in every language on purpose: names and content, not UI. */
    private val allowed = setOf(
        "app_name", "about_app_name", "quran_uthmani", "basmala"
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
        for (tag in LocaleHelper.SUPPORTED) {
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
                if (name !in allowed && tag != "ur" && value == base.resources.getString(arabicId) && hasArabic(value)) {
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
