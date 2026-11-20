package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A shop is started once (20 Nov: the Highwater preview ran its setup again over a saved list). As web work.ts. */
class ShopOnceTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun aSecondStartWritesNothingAndKeepsTheSavedShop() {
        val core = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default)).core
        assertTrue(core.startShop("cm", "USD"))
        val first = core.shop!!
        assertTrue(core.updateShop { it.copy(shopName = "Hem and Haw") })
        assertFalse(core.startShop("in", "CAD"))
        assertEquals(first.shopId, core.shop!!.shopId)
        assertEquals("cm", core.shop!!.unit)
        assertEquals("Hem and Haw", core.shop!!.shopName)
    }
}
