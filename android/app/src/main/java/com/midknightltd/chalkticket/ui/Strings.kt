package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.logic.Shared
import kotlinx.serialization.json.jsonPrimitive

/** Every word on screen, from shared/rules/strings.en.json (the one place the words live). */
object S {
    private val table: Map<String, String> by lazy {
        Shared.json("rules/strings.en.json").filterKeys { !it.startsWith("$") }.mapValues { it.value.jsonPrimitive.content }
    }

    /** The text for [key], with each {name} filled from [args]. A missing key shows the key, so a test can catch it. */
    operator fun invoke(key: String, vararg args: Pair<String, Any?>): String {
        var text = table[key] ?: return key
        for ((name, value) in args) text = text.replace("{$name}", value?.toString() ?: "")
        return text
    }

    fun has(key: String): Boolean = key in table

    /** A string that holds a list split by "|" (for example the shorthand chips of the note screen). */
    fun list(key: String): List<String> = invoke(key).split('|').map { it.trim() }.filter { it.isNotEmpty() }

    val keys: Set<String> get() = table.keys
}
