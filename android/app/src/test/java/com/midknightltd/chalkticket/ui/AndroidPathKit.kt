package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.logic.TestShared
import kotlinx.serialization.json.JsonObject

/** PathKit on the PC: the shared folder is read from disk (TestShared). Screen tests under Robolectric extend this. */
abstract class AndroidPathKit : PathKit() {
    override fun installShared() = TestShared.install()
    override fun fixture(name: String): JsonObject = TestShared.fixture(name)
}
