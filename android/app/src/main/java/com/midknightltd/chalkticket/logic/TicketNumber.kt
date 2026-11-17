package com.midknightltd.chalkticket.logic

import java.security.SecureRandom
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

data class TicketRef(
    val id: String,
    val number: String,
    val createdAt: String,
    val state: String,
)

/** Ticket numbers (spec 6i): 4 signs from 30, drawn with the secure random source. R17 marks the later duplicate. */
object TicketNumber {
    const val NUMBER_SIGNS = "0123456789BCDFGHJKMNPQRSTVWXYZ"

    private val random = SecureRandom()

    fun secureIndex(): Int {
        val buf = ByteArray(1)
        while (true) {
            random.nextBytes(buf)
            val b = buf[0].toInt() and 0xFF
            if (b < 240) return b % 30
        }
    }

    /** A number not in `taken` (numbers on tickets in this device's cache). `pick` is for tests. */
    fun newNumber(taken: Set<String>, pick: () -> Int = ::secureIndex): String {
        while (true) {
            val sb = StringBuilder()
            repeat(4) { sb.append(NUMBER_SIGNS[pick()]) }
            val n = sb.toString()
            if (n !in taken) return n
        }
    }

    /** Ids of open tickets that share a number with an earlier open ticket (rule R17 goes on these). */
    fun duplicateNumbers(tickets: List<TicketRef>): Set<String> {
        val openStates = Shared.json("rules/enums.json").getValue("OPEN_STATES").jsonArray.map { it.jsonPrimitive.content }
        val open = tickets
            .filter { it.state in openStates }
            .sortedWith { a, b ->
                val c = a.createdAt.compareTo(b.createdAt)
                if (c != 0) c else a.id.compareTo(b.id)
            }
        val seen = mutableSetOf<String>()
        val out = mutableSetOf<String>()
        for (t in open) {
            if (t.number in seen) out.add(t.id)
            seen.add(t.number)
        }
        return out
    }
}
