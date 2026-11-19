package com.midknightltd.chalkticket.logic

/**
 * Spec C 5c, call C1: the plan before a read, plain code (T-22). Web shared/logic/planRead.ts is the same rule.
 * gate: the model gate state. cloud: remote config cloud_enabled (false until the first good fetch) and not Device model
 * only. online: the signal check. preview: the What goes up answer; NONE when no sheet is shown (the cloud is off, or
 * this note already has a consent receipt).
 */
object PlanRead {
    enum class Gate { READY, CAN_DOWNLOAD, DOWNLOADING, MISSING }
    enum class Preview { NONE, SEND, NOT_NOW, DEVICE_ONLY }
    enum class Kind { CALL, QUEUE, HAND }
    enum class Shape { SMALL, WHOLE }
    enum class ReadMode { PREFER_ON_DEVICE, ONLY_ON_DEVICE, ONLY_IN_CLOUD }

    data class Plan(val kind: Kind, val shape: Shape?, val mode: ReadMode?, val setDeviceOnly: Boolean, val storeConsent: Boolean)

    fun plan(gate: Gate, cloudOn: Boolean, online: Boolean, preview: Preview): Plan {
        var cloud = cloudOn
        val setDeviceOnly = cloud && preview == Preview.DEVICE_ONLY
        val storeConsent = cloud && preview == Preview.SEND
        // "Not this time": cloud off for this read only. "Device model only": set, and cloud off.
        if (cloud && (preview == Preview.NOT_NOW || preview == Preview.DEVICE_ONLY)) cloud = false
        fun p(kind: Kind, shape: Shape? = null, mode: ReadMode? = null) = Plan(kind, shape, mode, setDeviceOnly, storeConsent)
        return when {
            gate == Gate.READY -> p(Kind.CALL, Shape.SMALL, if (cloud) ReadMode.PREFER_ON_DEVICE else ReadMode.ONLY_ON_DEVICE)
            // 16.A12: a shape too big for the device is never sent as PREFER_ON_DEVICE.
            cloud && online -> p(Kind.CALL, Shape.WHOLE, ReadMode.ONLY_IN_CLOUD)
            cloud -> p(Kind.QUEUE) // a read_note job carrying the consent; lines by hand for now
            else -> p(Kind.HAND) // no model call
        }
    }
}
