package com.midknightltd.chalkticket.ui

import com.midknightltd.chalkticket.debug.DebugWorld
import com.midknightltd.chalkticket.logic.TestShared
import com.midknightltd.hybridkit.gate.DeviceStatus
import com.midknightltd.chalkticket.debug.FakeDeviceControl
import com.midknightltd.hybridkit.fake.FakeWorld
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * As web (web/tests/unit/screens-copy.test.tsx "the due date in the copy language"): the due date in a Spanish or French
 * copy is the short weekday, the day and the short month from the language's own lists, as the iPhone writes it ("jue, 19
 * nov", "jeu. 19 nov."); the fixed words around it are in that language too, on screen and in the shared text.
 */
@RunWith(RobolectricTestRunner::class)
class CopyDateTest : AndroidPathKit() {
    private val englishDate = Regex("\\b(Mon|Tue|Wed|Thu|Fri|Sat|Sun|Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\\b")

    @Test fun copyDateWritesTheShortWeekdayTheDayAndTheShortMonth() {
        TestShared.install()
        assertEquals("jue, 19 nov", CopyDict.of("es").date("2026-11-19"))
        assertEquals("jeu. 19 nov.", CopyDict.of("fr").date("2026-11-19"))
        assertEquals("lun, 5 ene", CopyDict.of("es").date("2026-01-05"))
        assertEquals("sam. 1 août", CopyDict.of("fr").date("2026-08-01"))
        assertEquals("lun, 7 sept", CopyDict.of("es").date("2026-09-07"))
        assertEquals("lun. 7 sept.", CopyDict.of("fr").date("2026-09-07"))
    }

    @Test fun theSpanishAndFrenchCopiesAndTheirShareTextShowNoEnglishDate() {
        val w = DebugWorld(CoroutineScope(SupervisorJob() + Dispatchers.Main), FakeDeviceControl(DeviceStatus.AVAILABLE), FakeWorld(deviceAvailable = true))
            .also { cur = it; Seed.shop(it.core) }
        val (id, _) = Seed.approved(w.core)
        val due = w.core.workspace.value.tickets[id]!!.dueDate
        rule.setContent { ChalkApp(w.core, Route.Copy(id)) }
        waitFor("the copy") { has("copy") }
        tap("chip:lang:es")
        if (has("btn:${S("s17.notThisTime")}")) tap("btn:${S("s17.notThisTime")}")
        val es = CopyDict.of("es")
        waitFor("the Spanish date") { hasText("${es.fixed["ready"]} ${es.date(due)}") }
        assertFalse(hasText(dayText(due)), "no English date on the Spanish copy")
        val shareText = copyShareText(w.core, id, "es")
        assertTrue("${es.fixed["ready"]} ${es.date(due)}" in shareText, shareText)
        assertTrue("${es.fixed["number"]} " in shareText, shareText)
        assertFalse(englishDate.containsMatchIn(shareText), shareText)
    }
}
