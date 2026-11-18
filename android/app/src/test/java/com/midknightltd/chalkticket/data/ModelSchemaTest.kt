package com.midknightltd.chalkticket.data

import com.midknightltd.chalkticket.ai.MAX_LINES
import com.midknightltd.chalkticket.ai.MAX_PRICE_ROWS
import com.midknightltd.hybridkit.core.FailureKind
import com.midknightltd.hybridkit.core.Side
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The server refuses a long nested list limit in the model schema ("too many states for serving"), so the long
 * lists go to the model with no limit and code applies the shared cap after (the same as web).
 */
class ModelSchemaTest {
    @Test fun anAnswerAtTheCapPassesAndOneMoreIsABadAnswer() {
        val at = Mapped.Ok(List(MAX_LINES) { it }, Side.CLOUD, "m").capped(MAX_LINES)
        assertTrue(at is Mapped.Ok)
        val over = Mapped.Ok(List(MAX_LINES + 1) { it }, Side.CLOUD, "m").capped(MAX_LINES)
        assertEquals(Mapped.Failed(FailureKind.BAD_OUTPUT), over)
        assertEquals(24, MAX_LINES)
        assertEquals(60, MAX_PRICE_ROWS)
    }

    @Test fun noLongListLimitGoesToTheModel() {
        val src = File("src/main/kotlin/com/midknightltd/chalkticket/ai/Answers.kt").readText()
        val limits = Regex("""maxItems\s*=\s*(\d+)""").findAll(src).map { it.groupValues[1].toInt() }.toList()
        assertTrue(limits.isNotEmpty(), "the short lists keep their limit")
        assertTrue(limits.all { it <= 6 }, "a long limit is back in the model schema: $limits")
    }

    /** Each short list limit is the shared wire schema's (a small read part holds 4 lines, spec 6c), as web. */
    @Test fun eachShortListLimitIsTheSharedWireSchemas() {
        val src = File("src/main/kotlin/com/midknightltd/chalkticket/ai/Answers.kt").readText()
        fun limitIn(cls: String) = Regex("""data class $cls\(\s*@Guide\([^)]*maxItems\s*=\s*(\d+)""").find(src)?.groupValues?.get(1)?.toInt()
        fun wire(name: String): Int? {
            val shared = listOf(File("../../shared"), File("../shared")).first { it.isDirectory }
            return Regex(""""maxItems"\s*:\s*(\d+)""").find(File(shared, "schemas/ai/$name").readText())?.groupValues?.get(1)?.toInt()
        }
        assertEquals(wire("read.wire.json"), limitIn("ReadAnswer"))
        assertEquals(4, limitIn("ReadAnswer"))
        assertEquals(wire("copy.wire.json"), limitIn("CopyAnswer"))
    }
}
