package com.midknightltd.chalkticket.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val timeFmt = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH)

/** One date style everywhere: "Tue 17 Nov". Takes a day ("2026-11-17") or a moment ("2026-11-17T20:00:00Z"). */
fun dayText(iso: String, zone: ZoneId = ZoneId.systemDefault()): String =
    runCatching { LocalDate.parse(iso).format(dayFmt) }
        .recoverCatching { Instant.parse(iso).atZone(zone).format(dayFmt) }
        .getOrDefault(iso)

/** A moment with its time: "Tue 17 Nov, 4:00 PM". */
fun timeText(iso: String, zone: ZoneId = ZoneId.systemDefault()): String =
    runCatching { Instant.parse(iso).atZone(zone).format(timeFmt) }.getOrDefault(iso)
