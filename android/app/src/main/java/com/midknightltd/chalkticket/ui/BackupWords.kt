package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.data.BackupPreview

/**
 * The words S15 shows when an opened backup cannot be merged (spec 4g and section 15 point 10), as web S15Settings:
 * a file that is not a Chalk Ticket backup (another app, an unknown schema version, not JSON) is "This is not a Chalk
 * Ticket backup."; a backup whose same id holds different content is "This backup does not match the tickets here.".
 * Null when it can be merged.
 */
fun backupRefusalKey(p: BackupPreview?): String? = when {
    p == null -> "s15.backupNotOurs"
    p.mismatch -> "s15.backupMismatch"
    else -> null
}
