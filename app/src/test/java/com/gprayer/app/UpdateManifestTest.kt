package com.gprayer.app

import com.gprayer.app.core.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: the manifest lives on the user's own Drive and carries no secret. Both addresses are
 * https, the Drive one is the direct download for the file id, and the repo copy is only the
 * fallback. The body below is what Drive actually returned when it was checked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UpdateManifestTest {

    private val liveBody = """
        {
         "versionCode": 23,
         "versionName": "1.0.25",
         "downloadUrl": "https://mohamedtayep.github.io/GPrayer-global-free-prayer-android-app/download/GPrayer-1.0.25.apk",
         "notes": "المكتبة: كل الأقسام بقت شبكة مربعات صغيرة",
         "sha256": "6c62e576c6909becc931661bd2cd0c020fe5a1d6dae284a09209da4f2c2126d0",
         "size": 6734947
        }
    """.trimIndent()

    @Test
    fun theManifestIsReadFromDriveFirstAndTheRepoSecond() {
        assertEquals(2, UpdateChecker.MANIFEST_URLS.size)
        assertTrue(UpdateChecker.MANIFEST_URL.startsWith("https://drive.google.com/uc?export=download&id="))
        assertTrue(UpdateChecker.MANIFEST_FALLBACK_URL.startsWith("https://raw.githubusercontent.com/"))
        assertTrue(UpdateChecker.MANIFEST_URLS.all { it.startsWith("https://") })
        assertEquals(UpdateChecker.MANIFEST_URL, UpdateChecker.MANIFEST_URLS[0])
        assertEquals(UpdateChecker.MANIFEST_FALLBACK_URL, UpdateChecker.MANIFEST_URLS[1])
    }

    @Test
    fun theManifestCarriesNoSecretAndParses() {
        val remote = UpdateChecker.parse(liveBody) ?: throw AssertionError("the manifest did not parse")
        assertEquals(23, remote.versionCode)
        assertEquals("1.0.25", remote.versionName)
        assertTrue(remote.downloadUrl.startsWith("https://"))
        assertTrue("the manifest must not carry a token", !liveBody.contains("token", ignoreCase = true))
    }
}
