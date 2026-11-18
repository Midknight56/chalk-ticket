package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlin.test.Test
import kotlin.test.assertEquals

/** Spec 9g: six fields a line (part, op, side, amount, unit, basis); a missing or an extra line counts all six wrong. */
class GoldenScoreTest {
    private val want = Json.parseToJsonElement("""[
        {"part":["waist"],"op":"take_in","side":"none","unit":"cm","basis":["unstated","total"],"amount":2},
        {"part":["leg_hem"],"op":"shorten","side":"left","unit":"cm","basis":["unstated","total"],"amount":1.5}
    ]""").jsonArray

    private val waist = GoldenScore.Got("waist", "take_in", "none", 2.0, "cm", "unstated")
    private val hem = GoldenScore.Got("leg_hem", "shorten", "left", 1.5, "cm", "total")

    @Test fun aPerfectReadingScoresEveryField() = assertEquals(GoldenScore.Score(12, 12), GoldenScore.score(listOf(waist, hem), want))

    @Test fun aWrongSideIsOneField() = assertEquals(GoldenScore.Score(11, 12), GoldenScore.score(listOf(waist, hem.copy(side = "right")), want))

    @Test fun aMissingLineIsSixWrong() = assertEquals(GoldenScore.Score(6, 12), GoldenScore.score(listOf(waist), want))

    @Test fun anExtraLineIsSixWrong() = assertEquals(GoldenScore.Score(12, 18), GoldenScore.score(listOf(waist, hem, hem), want))

    @Test fun noAmountMatchesALabelWithNone() {
        val asBefore = Json.parseToJsonElement("""[{"part":["leg_hem"],"op":"shorten","side":"left","unit":"none","basis":["same_as_before"]}]""").jsonArray
        assertEquals(GoldenScore.Score(6, 6), GoldenScore.score(listOf(GoldenScore.Got("leg_hem", "shorten", "left", null, "none", "same_as_before")), asBefore))
    }

    @Test fun thePercentRoundsDown() = assertEquals(91.6, GoldenScore.Score(11, 12).pct)
}
