package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.preview.Payload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Spec C 16.A7 (line 3441) and R-16, as web (web/tests/unit/remember.test.ts): a yes is bound to the exact payload and
 * the account. Only C7, the customer copy, may remember a yes; the read, the second reading and the price list never
 * store one.
 */
class RememberTest {
    @BeforeTest fun setUp() = TestShared.install()

    private fun world() = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Test fun onlyTheCustomerCopyMayRememberAYes() {
        val g = world().core.whatGoesUp
        for (f in listOf(Features.READ, Features.SECOND, Features.PRICES)) assertEquals(false, g.canRemember(f), f)
        assertEquals(true, g.canRemember(Features.COPY))
    }

    @Test fun doNotShowAgainOnAReadStoresNothing() {
        val g = world().core.whatGoesUp
        g.setSkip(Features.READ, true)
        assertFalse(g.skipFor(Features.READ))
    }

    @Test fun theReceiptHoldsTheSignedInAccount() {
        val p = Payload(Features.READ, "Shorten left leg 2 cm.")
        val signedOut = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), signedIn = false).core.whatGoesUp.receipt(p)
        val signedIn = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), signedIn = true).core.whatGoesUp.receipt(p)
        assertFalse(signedOut == signedIn, "another account is asked again")
    }
}
