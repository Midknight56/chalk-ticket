package com.midknightltd.chalkticket.data

import android.content.Context
import java.io.File

/**
 * What the app keeps on the device outside the Core's in-memory state: the saved work folders (workspace, customers,
 * ledger, job queue, any .damaged copy, the archive), the drawn ticket PDFs, and the key-value file (payload log,
 * consent receipts, install id, delete receipt). Delete my data runs it last. False when something could not go.
 */
object DeviceWipe {
    /** The key-value file the kit's PrefsKeyValueStore uses (MainActivity builds it with the default name). */
    const val PREFS = "hybrid_kit"

    fun folders(context: Context): List<File> = listOf(
        File(context.noBackupFilesDir, "local"),
        File(context.noBackupFilesDir, "archive"),
        File(context.cacheDir, "tickets"),
    )

    fun run(context: Context): Boolean {
        val files = folders(context).all { !it.exists() || it.deleteRecursively() }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        return files && prefs
    }
}
