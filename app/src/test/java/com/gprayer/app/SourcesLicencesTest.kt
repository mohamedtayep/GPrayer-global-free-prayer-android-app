package com.gprayer.app

import com.gprayer.app.core.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * صفحة المصادر لازم تعرض إسناد كل ترجمة من ملف التراخيص نفسه:
 * شرط QuranEnc وTanzil إن المترجم والمصدر والترخيص مذكورين، وممنوع سطر «Public domain».
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class SourcesLicencesTest {

    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun thereIsATranslationsGroup() {
        val group = Sources.groups(context).firstOrNull {
            it.title == context.getString(R.string.lic_translations)
        }
        assertNotNull("مفيش جروب ترجمات في صفحة المصادر", group)
        assertTrue("الجروب فيه أقل من ٢٦ ترجمة", (group?.rows?.size ?: 0) >= 26)
    }

    @Test
    fun everyTranslationRowNamesItsTranslatorAndLicence() {
        val group = Sources.groups(context).first {
            it.title == context.getString(R.string.lic_translations)
        }
        for (row in group.rows) {
            assertTrue("سطر بلا اسم: $row", row.name.isNotBlank())
            assertTrue("سطر بلا ترخيص: ${row.name}", row.licence.isNotBlank())
            assertTrue("سطر بلا رابط: ${row.name}", row.url.isNotBlank())
        }
    }

    @Test
    fun noTranslationIsCalledPublicDomain() {
        val group = Sources.groups(context).first {
            it.title == context.getString(R.string.lic_translations)
        }
        assertEquals(0, group.rows.count { it.licence.contains("Public domain", true) })
    }

    @Test
    fun theOldPickthallLineIsGone() {
        val all = Sources.groups(context).flatMap { it.rows }
        assertEquals(0, all.count { it.name.contains("Pickthall") })
    }
}
