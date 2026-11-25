package com.midknightltd.chalkticket

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.logic.TicketHtml
import com.midknightltd.chalkticket.ui.TicketPaper
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * C12 on a real Android system (Robolectric cannot draw a WebView): the shared ticket page, filled, becomes a one page
 * A6 PDF through the same WebView step Share uses.
 */
@RunWith(AndroidJUnit4::class)
class TicketPdfTest {
    /** The paper is a fixed size, so the phone's own text size never spills the ticket onto a second page. */
    @Test fun theTicketStaysOnePageAtDoubleTextSize() {
        fun shell(command: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
            .let { ParcelFileDescriptor.AutoCloseInputStream(it).use { out -> out.readBytes().toString(Charsets.UTF_8).trim() } }
        val before = shell("settings get system font_scale")
        shell("settings put system font_scale 2.0")
        try {
            Thread.sleep(1_000) // the new size reaches the app's resources
            theFilledTicketPageBecomesAOnePageA6Pdf()
        } finally {
            shell(if (before.toFloatOrNull() != null) "settings put system font_scale $before" else "settings delete system font_scale")
        }
    }

    @Test fun theFilledTicketPageBecomesAOnePageA6Pdf() {
        val inst = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            val html = TicketHtml.fill(Shared.text("ticket-template/ticket.html"), buildJsonObject {
                put("lang", "en"); put("title", "Chalk Ticket 07GQ"); put("number", "07GQ"); put("garment", "Trousers")
                put("dueLabel", "Due"); put("due", "Fri 20 Nov"); put("colPart", "Part"); put("colRight", "Right"); put("colLeft", "Left")
                putJsonArray("rows") { addJsonObject { put("part", "Leg hem"); put("right", "Shorten 1 cm"); put("left", "Shorten 2 cm"); put("cut", "CUT") } }
                put("total", "Total: $43.20"); put("version", "Version 1 · AB12"); put("versionId", "01JZZZZZZZZZZZZZZZZZZZZZZZ")
                put("approved", "Approved"); put("secondReader", "Second reader: agrees"); put("lastChecked", "Last checked")
            })
            val out = File(inst.targetContext.cacheDir, "tickets/test-ticket.pdf").also { it.delete() }
            val latch = CountDownLatch(1)
            var made: File? = null
            scenario.onActivity { a -> TicketPaper.makePdf(a, html, out) { made = it; latch.countDown() } }
            assertTrue("the PDF step finished", latch.await(30, TimeUnit.SECONDS))
            assertNotNull("a PDF file", made)
            val head = out.readBytes().take(4).toByteArray().toString(Charsets.US_ASCII)
            assertEquals("%PDF", head)
            PdfRenderer(ParcelFileDescriptor.open(out, ParcelFileDescriptor.MODE_READ_ONLY)).use { r ->
                // Each page as a picture, for a person to look at: <app external files>/proof/ticket-page-N.png.
                val dir = File(inst.targetContext.getExternalFilesDir(null), "proof").also { it.mkdirs() }
                for (i in 0 until r.pageCount) r.openPage(i).use { p ->
                    val bmp = android.graphics.Bitmap.createBitmap(p.width * 3, p.height * 3, android.graphics.Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    File(dir, "ticket-page-${i + 1}.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                }
                assertEquals("one page for a short ticket", 1, r.pageCount)
                r.openPage(0).use { p ->
                    assertEquals(298, p.width)
                    assertEquals(420, p.height)
                }
            }
            assertTrue("the page drew something (${out.length()} bytes)", out.length() > 2_000)
        }
    }
}
