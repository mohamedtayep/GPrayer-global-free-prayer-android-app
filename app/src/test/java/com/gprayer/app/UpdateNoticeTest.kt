package com.gprayer.app

import com.gprayer.app.core.UpdateNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SPEC: update notice — the bar appears only for a release newer than the installed one and
 * not already hidden, and only an https link is ever opened.
 */
class UpdateNoticeTest {

    @Test
    fun nothingWhenTheInstalledVersionIsTheNewest() {
        assertFalse(UpdateNotice.shouldOffer(installedCode = 35, remoteCode = 35, dismissedCode = 0))
        assertFalse(UpdateNotice.shouldOffer(installedCode = 35, remoteCode = 34, dismissedCode = 0))
    }

    @Test
    fun aNewerReleaseIsOfferedOnce() {
        assertTrue(UpdateNotice.shouldOffer(installedCode = 35, remoteCode = 36, dismissedCode = 0))
        assertTrue(UpdateNotice.shouldOffer(installedCode = 35, remoteCode = 36, dismissedCode = 30))
    }

    @Test
    fun hidingOneReleaseDoesNotHideTheNext() {
        assertFalse(UpdateNotice.shouldOffer(installedCode = 35, remoteCode = 36, dismissedCode = 36))
        assertTrue(UpdateNotice.shouldOffer(installedCode = 36, remoteCode = 37, dismissedCode = 36))
    }

    @Test
    fun onlyHttpsLinksSurvive() {
        assertEquals("https://example.org/app.apk", UpdateNotice.safeDownloadUrl("https://example.org/app.apk"))
        assertEquals("", UpdateNotice.safeDownloadUrl("http://example.org/app.apk"))
        assertEquals("", UpdateNotice.safeDownloadUrl("example.org/app.apk"))
        assertEquals("", UpdateNotice.safeDownloadUrl(""))
    }
}
