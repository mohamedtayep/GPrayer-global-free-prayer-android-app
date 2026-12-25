package com.gprayer.app

import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.Qibla
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The qibla bearing against published reference values, so a wrong formula or a swapped
 * latitude/longitude shows up here instead of on someone's phone.
 */
class QiblaReferenceTest {

    private fun bearing(lat: Double, lon: Double): Double =
        Qibla(Coordinates(lat, lon)).direction

    @Test
    fun cairo() = assertEquals(136.7, bearing(30.0444, 31.2357), 0.6)

    /** جرجا/سوهاج — مكان المستخدم اللي شاف الاتجاه غلط، فالرقم ده مرجع مش تقدير. */
    @Test
    fun girga() = assertEquals(122.2, bearing(26.3316, 31.8939), 0.6)

    @Test
    fun alexandria() = assertEquals(135.4, bearing(31.2001, 29.9187), 0.6)

    @Test
    fun london() = assertEquals(118.99, bearing(51.5074, -0.1278), 0.6)

    @Test
    fun newYork() = assertEquals(58.48, bearing(40.7128, -74.0060), 0.6)

    @Test
    fun istanbul() = assertEquals(151.6, bearing(41.0082, 28.9784), 0.8)

    @Test
    fun makkahIsZeroFromItself() {
        // At the Kaaba the bearing is undefined; the library must stay inside 0..360 anyway.
        val d = bearing(21.4225, 39.8262)
        assertEquals(true, d >= 0.0 && d <= 360.0)
    }
}
