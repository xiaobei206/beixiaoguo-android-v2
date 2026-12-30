package com.beixiaoguo.mobile.v2.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.Context
import android.provider.Settings
import android.view.OrientationEventListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal fun requestedOrientationForManualTurnV2(landscape: Boolean, dualLocked: Boolean): Int =
    when {
        dualLocked && landscape -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        dualLocked -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        landscape -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    }

internal fun shouldListenForManualOrientationV2(held: Boolean?, dualLocked: Boolean): Boolean =
    held != null && !dualLocked

/** Manual rotation policy with sensor-assisted release once the user has physically turned the phone. */
internal class PlayerRotationV2(private val activity: Activity) : AutoCloseable {
    var held by mutableStateOf<Boolean?>(null)
        private set
    var locked by mutableStateOf(false)
        private set

    private val listener = object : OrientationEventListener(activity.applicationContext) {
        override fun onOrientationChanged(orientation: Int) = phoneTurned(orientation)
    }

    init {
        if (listener.canDetectOrientation()) listener.enable()
    }

    fun turn(landscape: Boolean) {
        held = landscape
        activity.requestedOrientation = requestedOrientationForManualTurnV2(landscape, locked)
    }

    fun setLocked(nextLocked: Boolean): Boolean {
        if (!nextLocked) {
            locked = false
            held = null
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            locked = true
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        }
        return locked
    }

    fun toggleLock(): Boolean = setLocked(!locked)

    fun release() {
        if (held == null && !locked) return
        held = null
        locked = false
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    fun phoneTurned(degrees: Int) {
        if (!shouldListenForManualOrientationV2(held, locked)) return
        if (degrees == OrientationEventListener.ORIENTATION_UNKNOWN) return
        val side = degrees in 60..120 || degrees in 240..300
        val upright = degrees <= 30 || degrees >= 330
        val autoRotate = runCatching {
            Settings.System.getInt(
                activity.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                0,
            ) == 1
        }.getOrDefault(false)
        val target = held ?: return
        if (autoRotate && ((target && side) || (!target && upright))) release()
    }

    override fun close() {
        release()
        listener.disable()
    }
}
