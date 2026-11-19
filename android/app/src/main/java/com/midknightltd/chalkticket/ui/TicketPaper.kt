package com.midknightltd.chalkticket.ui

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.midknightltd.chalkticket.data.Core
import com.midknightltd.chalkticket.data.Ticket
import com.midknightltd.chalkticket.data.Version
import java.io.File
import java.io.FileOutputStream

/** The paper that goes on the garment, as a PDF: printed with PrintManager, or handed to the share sheet. */
object TicketPaper {
    /** A6 in points (105 x 148 mm). The printer scales it to its paper. */
    private const val W = 298
    private const val H = 420

    fun pdf(context: Context, core: Core, t: Ticket, v: Version, includeName: Boolean = false): File? = runCatching {
        val doc = PdfDocument()
        val ink = Paint().apply { isAntiAlias = true; color = android.graphics.Color.BLACK }
        val big = Paint(ink).apply { textSize = 40f; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) }
        val body = Paint(ink).apply { textSize = 10f }
        val bold = Paint(body).apply { typeface = Typeface.DEFAULT_BOLD }
        val mono = Paint(body).apply { typeface = Typeface.MONOSPACE; textSize = 9f }
        var page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, 1).create())
        var c = page.canvas
        var y = 50f
        var n = 1
        fun line(text: String, p: Paint, gap: Float = 4f) {
            for (part in wrap(text, p, W - 32f)) {
                if (y > H - 24) {
                    doc.finishPage(page)
                    page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, ++n).create())
                    c = page.canvas
                    y = 24f
                }
                c.drawText(part, 16f, y, p)
                y += p.textSize + gap
            }
        }
        c.drawText(v.ticketSnapshot.number, 16f, y, big)
        y += 22f
        line("${S("garment.${v.ticketSnapshot.garment}")}${if (v.ticketSnapshot.label.isNotBlank()) " · ${v.ticketSnapshot.label}" else ""}", bold)
        line("${S("fixed.ready")} ${dayText(v.ticketSnapshot.dueDate)}", body, 10f)
        for (l in v.lines) {
            line(l.sentence, body)
            if (l.cut == "cut") line(S("s10.cutMark"), bold)
            if (l.cut == "turn_up") line(S("s10.noCut"), bold)
        }
        if (v.remarks.isNotEmpty()) {
            y += 4f
            line(S("s10.notes"), bold)
            v.remarks.forEach { line(it, body) }
        }
        y += 6f
        line(S("s10.version", "n" to v.n, "code" to v.code), bold)
        line(v.id, mono)
        if (v.customerAgreedAt == null) line(S("s10.noAgreement"), body)
        line(S("s10.approvedAt", "time" to timeText(v.approvedAt)), body)
        line("${S("s4.total")} ${money(core, v.totalMinor)}", bold)
        if (includeName) core.customerOf(t)?.let { line(it.name, body) } // 16.A4: only after the switch in this step
        doc.finishPage(page)
        val dir = File(context.cacheDir, "tickets").apply { mkdirs() }
        val f = File(dir, "ticket-${v.ticketSnapshot.number}-v${v.n}.pdf")
        FileOutputStream(f).use { doc.writeTo(it) }
        doc.close()
        f
    }.getOrNull()

    private fun wrap(text: String, p: Paint, width: Float): List<String> {
        val out = mutableListOf<String>()
        var cur = ""
        for (word in text.split(' ')) {
            val next = if (cur.isEmpty()) word else "$cur $word"
            if (p.measureText(next) > width && cur.isNotEmpty()) {
                out += cur
                cur = word
            } else {
                cur = next
            }
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    fun share(context: Context, core: Core, t: Ticket, v: Version, includeName: Boolean = false): Boolean {
        val f = pdf(context, core, t, v, includeName) ?: return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, S("common.share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    /** Print, counted (4h): start, then end when the print system has the job, or fail. */
    fun print(context: Context, core: Core, t: Ticket, v: Version, includeName: Boolean = false): Boolean {
        core.usage.count("print_start")
        val ok = runCatching { sendToPrinter(context, core, t, v, includeName) }.getOrDefault(false)
        if (ok) core.usage.count("print_end") else core.usage.count("print_fail")
        return ok
    }

    /** The step that hands the page to the print system. Tests swap it: the test stand-in for Android cannot draw a PDF. */
    internal var sendToPrinter: (Context, Core, Ticket, Version, Boolean) -> Boolean = ::printRaw

    private fun printRaw(context: Context, core: Core, t: Ticket, v: Version, includeName: Boolean): Boolean {
        val f = pdf(context, core, t, v, includeName) ?: return false
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        pm.print("${S("app.name")} ${v.ticketSnapshot.number}", object : PrintDocumentAdapter() {
            override fun onLayout(old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?, cb: LayoutResultCallback, extras: Bundle?) {
                if (cancel?.isCanceled == true) return cb.onLayoutCancelled()
                cb.onLayoutFinished(PrintDocumentInfo.Builder(f.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
            }
            override fun onWrite(pages: Array<out PageRange>?, dest: ParcelFileDescriptor, cancel: CancellationSignal?, cb: WriteResultCallback) {
                runCatching { f.inputStream().use { i -> FileOutputStream(dest.fileDescriptor).use { o -> i.copyTo(o) } } }
                    .onSuccess { cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                    .onFailure { cb.onWriteFailed(it.message) }
            }
        }, null)
        return true
    }
}
