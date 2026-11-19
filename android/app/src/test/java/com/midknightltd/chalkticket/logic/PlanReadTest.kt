package com.midknightltd.chalkticket.logic

import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

// T-22 (spec C 5c): PlanRead gives the shape and mode written for every row of the plan. "Not this time" with a ready
// model gives ONLY_ON_DEVICE for that read only. Fixture: shared/fixtures/plan-read.json (web shared/logic/planRead.test.ts).
class PlanReadTest {
    private val fx = TestShared.fixture("plan-read.json")

    @BeforeTest fun setUp() = TestShared.install()

    @Test fun everyRowOfThePlan() {
        val cases = TestShared.cases(fx, "cases")
        assertEquals(40, cases.size, "every gate, cloud, signal and preview answer")
        val fails = mutableListOf<String>()
        for (c in cases) {
            fun s(k: String) = c.getValue(k).jsonPrimitive.content
            val got = PlanRead.plan(
                PlanRead.Gate.valueOf(s("gate").uppercase()), c.getValue("cloud").jsonPrimitive.boolean,
                c.getValue("online").jsonPrimitive.boolean, PlanRead.Preview.valueOf(s("preview").uppercase()),
            )
            val e = c.getValue("expect").jsonObject
            val want = PlanRead.Plan(
                PlanRead.Kind.valueOf(e.getValue("kind").jsonPrimitive.content.uppercase()),
                e["shape"]?.jsonPrimitive?.content?.let { PlanRead.Shape.valueOf(it.uppercase()) },
                e["mode"]?.jsonPrimitive?.content?.let { PlanRead.ReadMode.valueOf(it) },
                e.getValue("setDeviceOnly").jsonPrimitive.boolean, e.getValue("storeConsent").jsonPrimitive.boolean,
            )
            if (got != want) fails += "${s("gate")} cloud=${s("cloud")} online=${s("online")} preview=${s("preview")}: $got, want $want"
        }
        assertEquals(emptyList(), fails)
    }

    @Test fun notThisTimeWithAReadyModelIsOnlyOnDeviceForThatReadOnly() {
        assertEquals(PlanRead.ReadMode.ONLY_ON_DEVICE, PlanRead.plan(PlanRead.Gate.READY, true, true, PlanRead.Preview.NOT_NOW).mode)
        assertEquals(false, PlanRead.plan(PlanRead.Gate.READY, true, true, PlanRead.Preview.NOT_NOW).setDeviceOnly)
        assertEquals(PlanRead.ReadMode.PREFER_ON_DEVICE, PlanRead.plan(PlanRead.Gate.READY, true, true, PlanRead.Preview.SEND).mode)
    }
}
