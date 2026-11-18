package com.midknightltd.chalkticket.data

import com.midknightltd.hybridkit.queue.CloudJob
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** Delete my data empties the job queue on this device: the file goes and nothing stays in memory (kit JobStore.clearLocal). */
class FileJobStoreClearTest {
    @Test fun clearLocalDeletesTheFileAndForgetsEveryJob() = runBlocking {
        val dir = Files.createTempDirectory("chalk-jobs").toFile()
        val file = dir.resolve("local/jobs.json")
        val store = FileJobStore(file)
        store.put(CloudJob(id = "j1", kind = "price_list", payload = "Hem trousers 15", deviceId = "d", createdAt = 1, updatedAt = 1))
        assertEquals(1, store.all().size)
        store.clearLocal()
        assertFalse(file.exists(), "the job file is gone")
        assertEquals(0, store.all().size)
        assertEquals(0, FileJobStore(file).all().size, "a new start finds no job")
        dir.deleteRecursively()
        Unit
    }
}
