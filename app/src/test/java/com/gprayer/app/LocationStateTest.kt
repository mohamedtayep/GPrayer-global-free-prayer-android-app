package com.gprayer.app

import android.Manifest
import android.content.Context
import android.location.LocationManager
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.LocationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * SPEC: a granted permission is not a working GPS. The helper must say which of the two is missing,
 * and a lookup that never gets a fix must report a timeout instead of handing back an old city.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class LocationStateTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun permissionRefusedIsItsOwnAnswer() {
        shadowOf(context as android.app.Application).denyPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        var state: LocationHelper.FixState? = null
        LocationHelper.requestOnce(context, 100) { location, result ->
            assertNull(location)
            state = result
        }
        assertEquals(LocationHelper.FixState.PERMISSION_DENIED, state)
    }

    @Test
    fun locationSwitchOffIsItsOwnAnswer() {
        shadowOf(context as android.app.Application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(manager).setLocationEnabled(false)
        var state: LocationHelper.FixState? = null
        LocationHelper.requestOnce(context, 100) { location, result ->
            assertNull(location)
            state = result
        }
        assertEquals(LocationHelper.FixState.LOCATION_OFF, state)
    }

    @Test
    fun aLookupWithNoFixTimesOutAndInventsNoCity() {
        shadowOf(context as android.app.Application).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION)
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(manager).setLocationEnabled(true)
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)

        var state: LocationHelper.FixState? = null
        LocationHelper.requestOnce(context, 50) { location, result ->
            assertNull("a timeout must not hand back an old fix", location)
            state = result
        }
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(LocationHelper.FixState.TIMEOUT, state)
    }
}
