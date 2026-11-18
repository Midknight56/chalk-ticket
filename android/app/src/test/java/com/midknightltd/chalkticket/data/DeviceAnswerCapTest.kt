package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The device model's answer cap per call. READ: spec C line 1477 (OnDeviceConfig maxOutputTokens = 256). COPY: iPhone's 120 (CopyService.swift:38); spec C gives only an estimate. */
class DeviceAnswerCapTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun readAndCopyCapTheDeviceAnswer() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        assertEquals(256, w.core.router.feature(Features.READ).deviceAnswerTokens)
        assertEquals(120, w.core.router.feature(Features.COPY).deviceAnswerTokens)
    }
}
