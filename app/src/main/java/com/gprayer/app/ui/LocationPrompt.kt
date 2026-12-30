package com.gprayer.app.ui

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.gprayer.app.R
import com.gprayer.app.core.Fonts
import com.gprayer.app.core.LocationHelper
import com.gprayer.app.core.Palette

/**
 * SPEC: the two reasons a place cannot be found are two different problems with two different
 * fixes, so they get two different prompts - and both of them are shown, never swallowed.
 *
 * The prompt is drawn by the app, not by the platform dialog theme: the platform title clipped the
 * first word in Arabic on a right-to-left layout, and a warning whose first word is missing is
 * worse than no warning.
 */
object LocationPrompt {

    private fun dp(activity: Activity, value: Float): Int =
        (value * activity.resources.displayMetrics.density).toInt()

    private fun prompt(
        activity: Activity,
        titleRes: Int,
        bodyRes: Int,
        actionRes: Int,
        onAction: () -> Unit,
        onDismiss: () -> Unit
    ): Dialog {
        val palette = Palette.of(activity)
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20f), dp(activity, 18f), dp(activity, 20f), dp(activity, 12f))
            background = GradientDrawable().apply {
                cornerRadius = dp(activity, 20f).toFloat()
                setColor(palette.bgDeep)
                setStroke(dp(activity, 1f), palette.stroke)
            }
        }
        card.addView(TextView(activity).apply {
            text = activity.getString(titleRes)
            textSize = 17f
            setTextColor(palette.gold)
            typeface = Fonts.bold(activity)
            gravity = Gravity.START
        })
        card.addView(TextView(activity).apply {
            text = activity.getString(bodyRes)
            textSize = 14f
            setTextColor(palette.text)
            setPadding(0, dp(activity, 10f), 0, dp(activity, 16f))
            Fonts.body(this, activity)
        })

        val actions = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(TextView(activity).apply {
            text = activity.getString(actionRes)
            textSize = 14f
            setTextColor(palette.card)
            typeface = Fonts.bold(activity)
            gravity = Gravity.CENTER
            setPadding(dp(activity, 18f), dp(activity, 11f), dp(activity, 18f), dp(activity, 11f))
            background = GradientDrawable().apply {
                cornerRadius = dp(activity, 20f).toFloat()
                setColor(palette.gold)
            }
            setOnClickListener {
                onAction()
                dialog.dismiss()
            }
        })
        actions.addView(TextView(activity).apply {
            text = activity.getString(R.string.loc_cancel)
            textSize = 14f
            setTextColor(palette.muted)
            setPadding(dp(activity, 16f), dp(activity, 11f), dp(activity, 4f), dp(activity, 11f))
            Fonts.body(this, activity)
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(activity, 8f)
        })
        card.addView(actions)

        dialog.setOnDismissListener { onDismiss() }
        dialog.setContentView(card)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        return dialog
    }

    /**
     * The permission is granted but the phone's own location switch is off. The prompt opens the
     * device's location settings, and the moment the switch comes on the lookup runs again by
     * itself - the user turns the GPS on and the app carries on, with no extra step.
     */
    fun off(activity: Activity, retry: (() -> Unit)? = null): Dialog {
        var stopWatching: (() -> Unit)? = null
        if (retry != null) {
            stopWatching = LocationHelper.watchEnabled(activity) {
                stopWatching?.invoke()
                stopWatching = null
                retry()
            }
        }
        return prompt(
            activity,
            R.string.loc_off_title,
            R.string.loc_off_body,
            R.string.loc_off_action,
            onAction = {
                try {
                    activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                } catch (e: Exception) {
                    // A device without that settings page still got the explanation.
                }
            },
            onDismiss = { stopWatching?.invoke() }
        )
    }

    /** The permission itself was refused: the app's own page is where it is granted again. */
    fun denied(activity: Activity): Dialog = prompt(
        activity,
        R.string.loc_denied_title,
        R.string.loc_denied_body,
        R.string.loc_denied_action,
        onAction = {
            try {
                activity.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", activity.packageName, null)
                    )
                )
            } catch (e: Exception) {
            }
        },
        onDismiss = {}
    )

    /**
     * Runs a lookup and answers the two failures the same way everywhere: times, qibla and the
     * city picker all behave alike. A timeout is not a city - onTimeout is the screen's own way of
     * telling the user the place is unknown.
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
