package com.gprayer.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.appcompat.app.AlertDialog
import com.gprayer.app.R
import com.gprayer.app.core.LocationHelper

/**
 * SPEC: the two reasons a place cannot be found are two different problems with two different
 * fixes, so they get two different prompts - and both of them are shown, never swallowed.
 */
object LocationPrompt {

    /**
     * The permission is granted but the phone's own location switch is off. The prompt opens the
     * device's location settings, and the moment the switch comes on the lookup runs again by
     * itself - the user turns the GPS on and the app carries on, with no extra step.
     */
    fun off(activity: Activity, retry: (() -> Unit)? = null) {
        var stopWatching: (() -> Unit)? = null
        if (retry != null) {
            stopWatching = LocationHelper.watchEnabled(activity) {
                stopWatching?.invoke()
                stopWatching = null
                retry()
            }
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.loc_off_title)
            .setMessage(R.string.loc_off_body)
            .setPositiveButton(R.string.loc_off_action) { _, _ ->
                try {
                    activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                } catch (e: Exception) {
                    // A device without that settings page still gets the explanation above.
                }
            }
            .setNegativeButton(R.string.loc_cancel) { _, _ -> stopWatching?.invoke() }
            .setOnCancelListener { stopWatching?.invoke() }
            .show()
    }

    /** The permission itself was refused: the app's own page is where it is granted again. */
    fun denied(activity: Activity) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.loc_denied_title)
            .setMessage(R.string.loc_denied_body)
            .setPositiveButton(R.string.loc_denied_action) { _, _ ->
                try {
                    activity.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", activity.packageName, null)
                        )
                    )
                } catch (e: Exception) {
                }
            }
            .setNegativeButton(R.string.loc_cancel, null)
            .show()
    }

    /**
     * Runs a lookup and answers the two failures the same way everywhere: times, qibla and the
     * city picker all behave alike. A timeout is not a city - onTimeout is the screen's own way of
     * telling the user the place is unknown and offering the list.
     */
    fun resolve(
        activity: Activity,
        onFix: (android.location.Location) -> Unit,
        onTimeout: () -> Unit = {}
    ) {
        if (!LocationHelper.hasPermission(activity)) {
            denied(activity)
            return
        }
        if (!LocationHelper.locationEnabled(activity)) {
            // the retry is the same lookup: turning the GPS on continues where the user left off
            off(activity) { resolve(activity, onFix, onTimeout) }
            return
        }
        LocationHelper.requestOnce(activity) { location, state ->
            when (state) {
                LocationHelper.FixState.OK -> location?.let(onFix)
                LocationHelper.FixState.PERMISSION_DENIED -> denied(activity)
                LocationHelper.FixState.LOCATION_OFF -> off(activity) {
                    resolve(activity, onFix, onTimeout)
                }
                LocationHelper.FixState.TIMEOUT -> onTimeout()
            }
        }
    }
}
