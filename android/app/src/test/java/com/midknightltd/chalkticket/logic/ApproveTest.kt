package com.midknightltd.chalkticket.logic

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ApproveTest {
    @BeforeTest
    fun setUp() = TestShared.install()

    private fun line(
        id: String = "l",
        part: Part = Part.leg_hem,
        op: Op = Op.shorten,
        side: Side = Side.both,
        unit: LineUnit = LineUnit.cm,
        basis: Basis = Basis.total,
        quote: String = "",
        quoteStart: Int = -1,
        quoteEnd: Int = -1,
        status: LineStatus = LineStatus.confirmed,
        origin: LineOrigin = LineOrigin.device,
        amount: Double? = 2.0,
        nm: Long? = 20000000L,
    ): Line = Line(
        id = id,
        part = part,
        op = op,
        side = side,
        amount = amount,
        nm = nm,
        unit = unit,
        basis = basis,
        quote = quote,
        quoteStart = quoteStart,
        quoteEnd = quoteEnd,
        status = status,
        origin = origin,
    )

    // findForks tests
    @Test
    fun testOneChainIsNotAFork() {
        val r = Approve.findForks(listOf(Linked(id = "f1"), Linked(id = "f2", basedOn = "f1"), Linked(id = "f3", basedOn = "f2")))
        assertFalse(r.forked)
        assertEquals(listOf("f3"), r.heads)
    }

    @Test
    fun testTwoRecordsOnOneParentAreAForkWithEachBranchToRoot() {
        val r = Approve.findForks(listOf(
            Linked(id = "f1"),
            Linked(id = "f2", basedOn = "f1"),
            Linked(id = "f3", basedOn = "f1"),
            Linked(id = "f4", basedOn = "f3"),
        ))
        assertTrue(r.forked)
        assertEquals(listOf("f2", "f4"), r.heads.sorted())
        assertEquals(listOf("f4", "f3", "f1"), r.branches["f4"])
        assertEquals("f1", r.base)
    }

    @Test
    fun testTwoFirstRecordsWithNoParentAreAFork() {
        val r = Approve.findForks(listOf(Linked(id = "a"), Linked(id = "b")))
        assertTrue(r.forked)
        assertNull(r.base)
    }

    @Test
    fun testUseThisOneClosesTheForkThroughMergedFrom() {
        val r = Approve.findForks(listOf(
            Linked(id = "f1"),
            Linked(id = "f2", basedOn = "f1"),
            Linked(id = "f3", basedOn = "f1"),
            Linked(id = "f5", basedOn = "f2", mergedFrom = listOf("f3")),
        ))
        assertFalse(r.forked)
        assertEquals(listOf("f5"), r.heads)
    }

    @Test
    fun testNoRecordsNoFork() {
        assertFalse(Approve.findForks(emptyList()).forked)
    }

    // R14 cut choices tests
    @Test
    fun testShortenLineWithNoChoiceNeedsOnePerSide() {
        val hem = line(id = "h")
        assertEquals(listOf("leg_hem|left|LENGTH", "leg_hem|right|LENGTH"), Approve.cutsNeeded(listOf(hem), emptyList()))
    }

    @Test
    fun testChoiceForTheSameInstructionCounts() {
        val hem = line(id = "h")
        val choices = listOf("left", "right").map { s ->
            val key = "leg_hem|$s|LENGTH"
            CutChoice(
                key = key,
                choice = "cut",
                nm = 20000000L,
                instructionDigest = Approve.cutDigest(key, "shorten", 20000000L),
            )
        }
        assertEquals(emptyList(), Approve.cutsNeeded(listOf(hem), choices))
    }

    @Test
    fun testChoiceMadeForAnotherAmountDoesNotCount() {
        val choices = listOf(
            CutChoice(
                key = "leg_hem|left|LENGTH",
                choice = "cut",
                nm = 10000000L,
                instructionDigest = Approve.cutDigest("leg_hem|left|LENGTH", "shorten", 10000000L),
            )
        )
        assertEquals(listOf("leg_hem|left|LENGTH"), Approve.cutsNeeded(listOf(line(side = Side.left)), choices))
    }

    @Test
    fun testLengthenAndFinishedLinesNeedNoChoice() {
        val lines = listOf(
            line(op = Op.lengthen),
            line(basis = Basis.finished, amount = 70.0, nm = 700000000L),
        )
        assertEquals(emptyList(), Approve.cutsNeeded(lines, emptyList()))
    }

    @Test
    fun testDigestIsSha256OfKeyOpNm() {
        assertEquals(
            Digest.sha256Hex("leg_hem|left|LENGTH|shorten|5"),
            Approve.cutDigest("leg_hem|left|LENGTH", "shorten", 5L),
        )
    }

    // R13 stale tests
    @Test
    fun testConfirmedFittingAfterApprovedOneMakesTicketStale() {
        assertTrue(Approve.isStale(1, listOf(FittingSeqStatus(1, "confirmed"), FittingSeqStatus(2, "confirmed"))))
    }

    @Test
    fun testLaterDraftDoesNotMakeTicketStale() {
        assertFalse(Approve.isStale(1, listOf(FittingSeqStatus(1, "confirmed"), FittingSeqStatus(2, "draft"))))
    }

    @Test
    fun testNeverApprovedIsNeverStale() {
        assertFalse(Approve.isStale(0, listOf(FittingSeqStatus(1, "confirmed"))))
    }
}
