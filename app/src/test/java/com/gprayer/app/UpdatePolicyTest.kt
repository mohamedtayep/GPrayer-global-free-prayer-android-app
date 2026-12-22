package com.gprayer.app

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.gprayer.app.core.Prefs
import com.gprayer.app.core.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SPEC (محمد, round 1.0.49): the app checks for a newer version and stops there. It never
 * downloads or installs an APK itself, so the store's scanners find no installer path in it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class UpdatePolicyTest {

    @Test
    fun theAppNeverAsksToInstallPackages() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requested = info.requestedPermissions?.toList().orEmpty()
        assertFalse(
            "REQUEST_INSTALL_PACKAGES is back in the manifest: $requested",
            requested.contains("android.permission.REQUEST_INSTALL_PACKAGES")
        )
        // and nothing else crept in with it
        for (banned in listOf(
            "android.permission.INSTALL_PACKAGES",
            "android.permission.DELETE_PACKAGES",
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.REQUEST_DELETE_PACKAGES"
        )) {
            assertFalse("$banned must not be requested", requested.contains(banned))
        }
    }

    @Test
    fun theVersionTheUpdateCheckComparesIsTheInstalledOne() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Prefs.init(context)
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        assertEquals(
            "the check compares the installed versionCode",
            info.versionCode,
            UpdateChecker.currentVersionCode(context)
        )
        assertEquals("this build is 1.0.49 on versionCode 53", 53, info.versionCode)
        assertEquals("1.0.49", info.versionName)
    }
}
