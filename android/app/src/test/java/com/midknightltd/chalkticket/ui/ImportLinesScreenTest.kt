package com.midknightltd.chalkticket.ui

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.midknightltd.chalkticket.data.Features
import com.midknightltd.chalkticket.data.ImportResult
import com.midknightltd.chalkticket.data.importPrices
import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.PriceImport
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.preview.Decision
import com.midknightltd.hybridkit.fake.FakeAnswer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * 16.A6 on S13, as web (web/tests/unit/import-lines.test.tsx): the review shows every nonempty line of the pasted list
 * (a kept row, a heading, or "Not imported."), and a row whose price needs a pick starts with Keep off.
 */
@RunWith(RobolectricTestRunner::class)
class ImportLinesScreenTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = TestShared.install()

    private val list = "Alterations\nHem trousers \$15\nTake in waist 20\nOpen 9 to 5"
    private val answer = """{"rows":[
        {"label":"Hem trousers","garment":"trousers","part":"leg_hem","op":"shorten","price":15,"quote":"Hem trousers ${'$'}15"},
        {"label":"Take in waist","garment":"any","part":"waist","op":"take_in","price":20,"quote":"Take in waist 20"}]}"""

    private fun world(): DebugWorld {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Default), answers = listOf(FakeAnswer(Features.PRICES, text = answer)))
        w.scope.launch { w.core.sheet.collect { it?.answer?.complete(Decision.SEND) } }
        runBlocking { w.core.start(); w.core.startShop("cm", "USD") }
        return w
    }

    @Test fun theImportKnowsEveryLineAndAPickRowStartsWithKeepOff() = runBlocking {
        val r = assertIs<ImportResult.Rows>(world().core.importPrices(list))
        assertEquals(listOf("Alterations", "Hem trousers \$15", "Take in waist 20", "Open 9 to 5"), r.lines.map { it.line })
        assertIs<PriceImport.Line.Heading>(r.lines[0])
        assertIs<PriceImport.Line.Kept>(r.lines[1])
        assertIs<PriceImport.Line.Kept>(r.lines[2])
        assertIs<PriceImport.Line.NotImported>(r.lines[3])
        assertEquals(listOf(true, false), r.rows.map { it.keep })
        assertEquals(listOf(false, true), r.rows.map { it.check })
    }

    @Test fun theReviewShowsTheHeadingTheRowsAndTheLineNotImported() {
        val w = world()
        w.core.queuedPrices.value = runBlocking { w.core.importPrices(list) } as ImportResult.Rows
        rule.setContent { ChalkApp(w.core, Route.Prices) }
        rule.waitForIdle()
        rule.onNodeWithTag("import-heading:0").performScrollTo().assertExists()
        CaptureKit.save(rule, "import-lines/S13-review")
        rule.onNodeWithTag("import-skipped:3").performScrollTo().assertExists()
        rule.onNodeWithText(S("s13.notImported")).assertExists()
        rule.onNodeWithTag("found:0").performScrollTo()
        rule.onAllNodesWithTag("switch:${S("s13.keep")}")[0].assertIsOn()
        rule.onAllNodesWithTag("switch:${S("s13.keep")}")[1].assertIsOff()
    }
}
