package com.midknightltd.chalkticket

import android.app.Application
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.logic.Shared
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

class ChalkTicketApp : Application() {
    /** Lives as long as the app, so a sync or a queued read is not cut off when the screen turns. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var core: Core? = null

    override fun onCreate() {
        super.onCreate()
        Shared.reader = { path -> assets.open("shared/$path").use { it.readBytes().toString(Charsets.UTF_8) } }
    }
}
