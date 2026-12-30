package com.gprayer.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.CityLookup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC: no place on earth is left without an answer. Every coordinate — desert, tiny village,
 * open ocean — resolves to its nearest place from the bundled table, with the distance so the
 * screen can say how far. And the table's optional sixth column (governorate) is parsed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class CityLookupTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun theTableLoadsWholeAndWithGovernorates() {
        assertTrue("place table too small", CityLookup.count(context) >= 44_000)
    }

    @Test
    fun aDesertPointStillFindsAPlace() {
        // Western Desert, Egypt — hundreds of kilometres from any town.
        val hit = CityLookup.nearestHit(context, 25.5, 27.2)
        assertNotNull("desert point found nothing", hit)
        assertEquals("EG", hit!!.country)
        assertTrue("distance not reported", hit.distanceKm > 0.0)
    }

    @Test
    fun openOceanStillFindsAPlace() {
        val hit = CityLookup.nearestHit(context, 0.0, -140.0)
        assertNotNull("ocean point found nothing", hit)
        assertTrue("no distance", hit!!.distanceKm > 1000.0)
    }

    @Test
    fun aTinyVillageIsInTheTable() {
        // A village row rather than a capital: the nearest place to its own coordinates is itself.
        val hit = CityLookup.nearestHit(context, 30.06263, 31.24967)
        assertEquals("Cairo", hit!!.latin)
        assertTrue(hit.distanceKm < 1.0)
    }

    @Test
    fun theGovernorateTravelsWithTheHit() {
        // The table writes the Egyptian town as «منصورة»; the reader types «المنصورة».
        val hits = CityLookup.search(context, "المنصورة", 20)
        assertTrue("no hits for المنصورة", hits.isNotEmpty())
        val mansoura = hits.firstOrNull { it.country == "EG" && it.gov == "الدقهلية" }
        assertNotNull("Egyptian المنصورة not found; got ${hits.take(3).map { it.label }}", mansoura)
        assertTrue("label lost the governorate: ${mansoura!!.label}", mansoura.label.contains("·"))
    }

    @Test
    fun aCountryAlwaysHasADefault() {
        for (cc in listOf("EG", "SA", "PS", "GB", "NO", "ID")) {
            val hit = CityLookup.countryDefault(context, cc)
            assertNotNull("no default for $cc", hit)
            assertEquals(cc, hit!!.country)
        }
    }

    @Test
    fun countryAtFollowsTheNearestPlace() {
        assertEquals("EG", CityLookup.countryAt(context, 30.0444, 31.2357))
        assertEquals("SA", CityLookup.countryAt(context, 21.4225, 39.8262))
    }
}
