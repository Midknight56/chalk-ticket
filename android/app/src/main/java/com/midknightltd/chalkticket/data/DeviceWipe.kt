package com.midknightltd.chalkticket.data

import android.content.Context
import java.io.File

/**
 * What the app keeps on the device outside the Core's in-memory state: the saved work folders (workspace, customers,
 * ledger, job queue, any .damaged copy, the archive), the drawn ticket PDFs, and the key-value file (payload log,
 * consent receipts, install id, delete receipt). Delete my data runs it last. False when something could not go.
 */
object DeviceWipe {
    fun folders(context: Context): List<File> = listOf(
        File(context.noBackupFilesDir, "local"),
        File(context.noBackupFilesDir, "archive"),
        File(context.cacheDir, "tickets"),
    )

    /** The key-value file is the kit's (deleteDeviceData clears it); this removes the app's folders. */
    fun run(context: Context): Boolean = folders(context).all { !it.exists() || it.deleteRecursively() }
}
