package com.midknightltd.chalkticket.debug

import android.app.Activity
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.hybridkit.gate.DeviceStatus
import kotlinx.coroutines.CoroutineScope

/**
 * Debug builds only. Started with the extra "world", the app runs on the in memory test world instead of Firebase:
 * "nomodel" (no on device model, cloud on), "device" (model ready), "offline" (no model, no signal),
 * "notoffered" (no model, the cloud not offered here). Example:
 * adb shell am start -n com.midknightltd.chalkticket/.MainActivity --es world nomodel
 */
object DebugHook {
    fun core(activity: Activity, scope: CoroutineScope): Core? {
        val name = activity.intent?.getStringExtra("world") ?: return null
        val w = when (name) {
            "device" -> DebugWorld(scope, FakeDeviceControl(DeviceStatus.AVAILABLE))
            "offline" -> DebugWorld(scope, online = false)
            "notoffered" -> DebugWorld(scope, config = mutableMapOf("cloud_enabled" to "false"))
            else -> DebugWorld(scope)
        }
        return w.core
    }
}
