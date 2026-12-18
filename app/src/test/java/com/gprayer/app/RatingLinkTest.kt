package com.gprayer.app

import com.gprayer.app.core.UpdateLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SPEC: the app is not on Google Play, so the rating button must open the app's own Uptodown
 * page — a real page where a review can be left, not a search or a marketing site.
 */
class RatingLinkTest {

    @Test
    fun theRatingButtonOpensTheUptodownAppPage() {
        val target = UpdateLinks.ratingTarget()
        assertEquals("https://com-gprayer-app.ar.uptodown.com/android", target)
        assertTrue("the link is not an https page", target.startsWith("https://"))
    }
}
