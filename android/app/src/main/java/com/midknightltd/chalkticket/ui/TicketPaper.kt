package com.midknightltd.chalkticket.ui

import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.Looper
import android.print.PrintAttributes
import android.print.PrintManager
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.Ticket
import com.midknightltd.chalkticket.data.Version
import com.midknightltd.chalkticket.data.VersionLine
import com.midknightltd.chalkticket.data.approvedOffline
import com.midknightltd.chalkticket.logic.LengthUnit
import com.midknightltd.chalkticket.logic.Price
import com.midknightltd.chalkticket.logic.Shared
import com.midknightltd.chalkticket.logic.TicketHtml
import com.midknightltd.chalkticket.logic.Units
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

/**
 * C12: the job ticket is the one shared page (shared/ticket-template/ticket.html), filled from the version's
 * ticketSnapshot, never the live ticket (R-10). Print loads it in a WebView and hands it to PrintManager; Share saves it
 * as a PDF for the share sheet. Web (web/src/print/ticketPrint.ts) and iPhone fill the same page from the same data;
 * shared/fixtures/ticket holds the golden page.
 */
object TicketPaper {
    /** A6 in points (105 x 148 mm), the PDF page. The printer scales it to its paper. */
    private const val W = 298
    private const val H = 420
    /** A6 width in CSS pixels (105 mm at 96 per inch): the page lays out as on paper, above the 80 mm roll rule. */
    private const val CSS_W = 397

    private fun shown(file: String, id: String): String =
        Shared.json("rules/$file.json")[file]?.jsonObject?.get(id)?.jsonObject?.get("shown")?.jsonPrimitive?.content ?: id

    /** The work and amount of one line, as on S10 and web's lineCell: "Shorten 2.5 cm". */
    fun cell(l: VersionLine): String {
        val amt = if (l.nm != null && (l.unit == "cm" || l.unit == "in")) Units.amountText(l.nm, LengthUnit.parse(l.unit)) else ""
        return shown("ops", l.op) + if (amt.isNotEmpty()) " $amt" else ""
    }

    /**
     * The second reader's line on the ticket, on screen and on paper (as web ticketPrint.ts). A version approved while
     * the reading was still on its way records "waiting"; the ticket then says what the reading of that fitting says
     * now, so it never calls a reading that is coming, or came, "not run". "Not run" stays for a reader that is off.
     */
    fun secondReaderLine(core: Core, ticketId: String, v: Version): String {
        val now = if (v.secondReader != "waiting") v.secondReader else {
            val reading = core.workspace.value.fittingsOf(ticketId).firstOrNull { it.id == v.fittingId }?.secondReader
            (reading?.get("status") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "waiting"
        }
        if (now == "failed") return S("s9.sr.failed")
        val state = when (now) { "agreed" -> "s10.sr.agrees"; "differs" -> "s10.sr.differs"; "waiting" -> "s6.waitingCloud"; else -> "s10.sr.notRun" }
        return S("s10.sr", "state" to S(state))
    }

    /** The one data object the page is filled from, as web's ticketData. Number, garment, label and due date come from the snapshot. */
    fun ticketData(core: Core, t: Ticket, v: Version, includeName: Boolean, checked: String, online: Boolean): JsonObject = buildJsonObject {
        val s = v.ticketSnapshot
        put("lang", "en")
        put("title", "${S("app.name")} ${s.number}")
        put("number", s.number)
        put("garment", S("garment.${s.garment}"))
        if (s.label.isNotEmpty()) put("label", s.label)
        if (s.rush) put("rush", S("s3.rush"))
        put("dueLabel", S("s3.due"))
        put("due", dayText(s.dueDate))
        // 16.A4: the name only after "Include customer name" in this print or share step.
        if (includeName) core.customerOf(t)?.name?.let { put("customer", it) }
        put("colPart", S("s13.col.part"))
        put("colRight", S("s10.right"))
        put("colLeft", S("s10.left"))
        putJsonArray("rows") {
            for ((part, ls) in v.lines.groupBy { it.part }) ls.forEachIndexed { i, l ->
                addJsonObject {
                    put("part", if (i == 0) shown("parts", part) else "")
                    when (l.side) {
                        "left" -> { put("right", ""); put("left", cell(l)) }
                        "right" -> { put("right", cell(l)); put("left", "") }
                        else -> put("both", cell(l))
                    }
                    when (l.cut) {
                        "cut" -> put("cut", S("s10.cutMark"))
                        "turn_up" -> put("turn", S("s10.noCut"))
                    }
                }
            }
        }
        if (v.remarks.isNotEmpty()) {
            put("notesTitle", S("s10.notes"))
            putJsonArray("notes") { v.remarks.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
        }
        put("total", "${S("s4.total")}: ${Price.formatMoney(v.totalMinor, v.currency)}")
        put("version", S("s10.version", "n" to v.n, "code" to v.code))
        put("versionId", v.id)
        put("approved", S("s10.approvedAt", "time" to timeText(v.approvedAt)))
        if (v.customerAgreedAt == null) put("agreement", S("s10.noAgreement"))
        put("secondReader", secondReaderLine(core, t.id, v))
        put("lastChecked", S("s10.lastChecked", "time" to timeText(checked)))
        if (!online) put("offline", S("s10.offline"))
        if (core.approvedOffline(t.id, v.id)) put("offlineApproval", S("s10.offlineApproval"))
    }

    /** The filled page. Every value is escaped by the fill rule, so HTML in a label or a remark prints as text (R-41). */
    fun html(core: Core, t: Ticket, v: Version, includeName: Boolean, checked: String = core.now(), online: Boolean = core.env.signal.online.value): String =
        TicketHtml.fill(Shared.text("ticket-template/ticket.html"), ticketData(core, t, v, includeName, checked, online))

    /**
     * Print, counted (4h): start, then end when the print system has the job, or fail. A cancelled print dialog counts
     * neither (spec C 4051 "Count the action as cancelled, not printed"; R-50). `done` is called once, false only when
     * the page could not be handed to the print system (the screen says so); a cancel is not an error.
     */
    fun print(context: Context, core: Core, t: Ticket, v: Version, includeName: Boolean, done: (Boolean) -> Unit = {}) {
        core.usage.count("print_start")
        var once = false
        val finish = { outcome: Boolean? ->
            if (!once) {
                once = true
                when (outcome) {
                    true -> core.usage.count("print_end")
                    false -> core.usage.count("print_fail")
                    null -> Unit // cancelled: not printed, not failed
                }
                done(outcome != false)
            }
        }
        runCatching { sendToPrinter(context, jobName(v), html(core, t, v, includeName), finish) }.onFailure { finish(false) }
    }

    /** Share: the filled page as a PDF to the share sheet. `done` is false when the PDF could not be made. */
    fun share(context: Context, core: Core, t: Ticket, v: Version, includeName: Boolean, done: (Boolean) -> Unit = {}) {
        val out = File(File(context.cacheDir, "tickets"), "ticket-${v.ticketSnapshot.number}.pdf")
        val html = runCatching { html(core, t, v, includeName) }.getOrNull() ?: return done(false)
        makePdf(context, html, out) { f ->
            if (f == null) return@makePdf done(false)
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
                val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, S("common.share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.let { done(it.isSuccess) }
        }
    }

    private fun jobName(v: Version) = "${S("app.name")} ${v.ticketSnapshot.number}"

    /**
     * The step that hands the page to the print system, then says how it ended: true printed (the job is queued, started
     * or done), false failed, null the dialog was cancelled. Tests swap it: the test stand-in for Android never loads a page.
     */
    internal var sendToPrinter: (Context, String, String, (Boolean?) -> Unit) -> Unit = ::printHtml

    /** The step that draws the page into a PDF file. Tests swap it for the same reason. */
    internal var makePdf: (Context, String, File, (File?) -> Unit) -> Unit = ::renderPdf

    // A WebView must live until its page has loaded and the print system has its adapter.
    private val alive = ArrayDeque<WebView>()
    private fun keep(v: WebView) { alive.addLast(v); while (alive.size > 3) alive.removeFirst() }

    private var slowDrawOn = false
    private fun webView(context: Context): WebView {
        // A PDF draws the whole page, not only the part on screen; this must come before the first WebView.
        if (!slowDrawOn) { runCatching { WebView.enableSlowWholeDocumentDraw() }; slowDrawOn = true }
        // The paper has a fixed size: the phone's text size is not applied to it, so a large size spills no second page.
        return WebView(context).also { it.settings.textZoom = 100; keep(it) }
    }

    private fun load(view: WebView, html: String, ready: (WebView) -> Unit) {
        view.webViewClient = object : WebViewClient() {
            private var fired = false
            override fun onPageFinished(w: WebView, url: String?) { if (!fired) { fired = true; ready(w) } }
        }
        view.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
    }

    private fun printHtml(context: Context, name: String, html: String, done: (Boolean?) -> Unit) {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return done(false)
        load(webView(context), html) { w ->
            var job: android.print.PrintJob? = null
            val adapter = FinishWatch(w.createPrintDocumentAdapter(name)) { done(printOutcome(job)) }
            job = runCatching { pm.print(name, adapter, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A6).build()) }.getOrNull()
            if (job == null) done(false)
        }
    }

    /** How a print job ended once its dialog closed: null cancelled, false failed or blocked, true queued, started or done. */
    internal fun printOutcome(job: android.print.PrintJob?): Boolean? = when {
        job == null -> false
        job.isCancelled -> null
        job.isFailed || job.isBlocked -> false
        else -> true
    }

    /** The page's own adapter, with a call when the print dialog closes (printed or cancelled). */
    private class FinishWatch(private val inner: android.print.PrintDocumentAdapter, private val onDone: () -> Unit) : android.print.PrintDocumentAdapter() {
        override fun onStart() = inner.onStart()
        override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancel: android.os.CancellationSignal?, cb: LayoutResultCallback?, extras: android.os.Bundle?) =
            inner.onLayout(old, new, cancel, cb, extras)
        override fun onWrite(pages: Array<out android.print.PageRange>?, dest: android.os.ParcelFileDescriptor?, cancel: android.os.CancellationSignal?, cb: WriteResultCallback?) =
            inner.onWrite(pages, dest, cancel, cb)
        override fun onFinish() { inner.onFinish(); onDone() }
    }

    private fun renderPdf(context: Context, html: String, out: File, done: (File?) -> Unit) {
        val view = webView(context)
        val widthPx = (CSS_W * context.resources.displayMetrics.density).toInt()
        // The view is never on screen: it gets its width before the page loads, so the page lays out at A6 width.
        // It starts 1 px tall, because contentHeight is never less than the view's own height.
        view.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        load(view, html) { w ->
            // A view that is not on screen holds its own post() until it joins a window, which never happens here,
            // so the next step runs on the main thread's handler, a moment after the load.
            Handler(Looper.getMainLooper()).postDelayed({
                val f = runCatching {
                    // The page's own height (contentHeight is in CSS pixels): a view off screen keeps its first height.
                    val heightPx = maxOf(1, (w.contentHeight * context.resources.displayMetrics.density).toInt())
                    w.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY))
                    w.layout(0, 0, w.measuredWidth, w.measuredHeight)
                    val scale = W.toFloat() / w.measuredWidth
                    val pagePx = (H / scale).toInt()
                    val doc = PdfDocument()
                    var top = 0
                    var n = 1
                    do {
                        val page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, n++).create())
                        page.canvas.scale(scale, scale)
                        page.canvas.translate(0f, -top.toFloat())
                        w.draw(page.canvas)
                        doc.finishPage(page)
                        top += pagePx
                    } while (top < w.measuredHeight)
                    out.parentFile?.mkdirs()
                    out.outputStream().use { doc.writeTo(it) }
                    doc.close()
                    out
                }.getOrNull()
                done(f)
            }, 300)
        }
    }
}
