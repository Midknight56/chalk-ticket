package com.midknightltd.chalkticket

import android.app.Application
import com.midknightltd.chalkticket.logic.Shared

class ChalkTicketApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Shared.reader = { path -> assets.open("shared/$path").use { it.readBytes().toString(Charsets.UTF_8) } }
    }
}
