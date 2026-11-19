package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.core.FailureKind
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** A failed read never shows as "Nothing was read": every kind but quota and offline shows s6.readFailed (as web). */
class ReadErrorTest {
    @BeforeTest fun setUp() = TestShared.install()

    @Test fun quotaAndOfflineKeepTheirOwnWords() {
        assertEquals(S("err.quota"), failureText(FailureKind.RATE_LIMITED))
        assertEquals(S("err.quota"), failureText(FailureKind.SERVER_BUSY))
        assertEquals(S("s6.waitingCloud"), failureText(FailureKind.OFFLINE))
    }

    // A timeout says its own sentence now (spec 5c, FailWordsTest).
    @Test fun anyOtherErrorSaysTheReadFailed() {
        for (k in listOf(FailureKind.BAD_OUTPUT, FailureKind.FORBIDDEN, FailureKind.OTHER, null)) {
            assertEquals("This note could not be read. Try again, or add lines by hand.", failureText(k), "$k")
        }
    }

    @Test fun appCheckSaysToUpdateTheApp() {
        assertEquals("This copy of the app could not be checked. Update the app.", failureText(FailureKind.APP_CHECK))
    }
}
