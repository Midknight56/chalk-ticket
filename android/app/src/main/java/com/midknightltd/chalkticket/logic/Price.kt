package com.midknightltd.chalkticket.logic

import java.math.BigDecimal
import java.math.BigInteger
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

data class PriceRow(
    val id: String,
    val label: String? = null,
    val garment: String,
    val part: String,
    val op: Op,
    val priceMinor: Long,
    val currency: String? = null,
    val chargeScope: String,
    val updatedAt: String? = null,
)

sealed interface Match {
    data class Row(val row: PriceRow) : Match
    data class Choose(val rows: List<PriceRow>) : Match
    data object None : Match
}

data class TotalsOptions(val rush: Boolean, val rushPct: Double, val taxPct: Double)

data class Totals(
    val subtotalMinor: Long,
    val rushMinor: Long,
    val taxMinor: Long,
    val totalMinor: Long,
    val capOk: Boolean,
)

/** Prices (spec 6g with 16.A5). Whole minor units; percentages as integer thousandths. */
object Price {
    fun halfUp(x: Long, pct: Double): Long {
        val milli = Math.round(pct * 1000.0)
        val num = BigInteger.valueOf(x) * BigInteger.valueOf(milli) + BigInteger.valueOf(50000L)
        return (num / BigInteger.valueOf(100000L)).toLong()
    }

    fun totals(subtotal: Long, o: TotalsOptions): Totals {
        val rushMinor = if (o.rush) halfUp(subtotal, o.rushPct) else 0L
        val taxMinor = halfUp(subtotal + rushMinor, o.taxPct)
        val totalMinor = subtotal + rushMinor + taxMinor
        val maxMinor = Shared.json("rules/limits.json").getValue("maxMinor").jsonObject
        val cSubtotal = maxMinor.getValue("subtotal").jsonPrimitive.long
        val cRush = maxMinor.getValue("rush").jsonPrimitive.long
        val cTax = maxMinor.getValue("tax").jsonPrimitive.long
        val cTotal = maxMinor.getValue("total").jsonPrimitive.long
        val capOk = subtotal <= cSubtotal && rushMinor <= cRush && taxMinor <= cTax && totalMinor <= cTotal
        return Totals(
            subtotalMinor = subtotal,
            rushMinor = rushMinor,
            taxMinor = taxMinor,
            totalMinor = totalMinor,
            capOk = capOk,
        )
    }

    fun matchRow(rows: List<PriceRow>, garment: Garment, part: Part, op: Op): Match {
        data class Scored(val r: PriceRow, val s: Int)
        val scored = rows
            .filter { r ->
                r.op == op &&
                    (r.garment == garment.name || r.garment == "any") &&
                    (r.part == part.name || r.part == "any")
            }
            .map { r ->
                val s = (if (r.garment == garment.name) 2 else 0) + (if (r.part == part.name) 1 else 0)
                Scored(r, s)
            }
        if (scored.isEmpty()) return Match.None
        val best = scored.maxOf { it.s }
        val top = scored.filter { it.s == best }.map { it.r }
        return if (top.size == 1) Match.Row(top[0]) else Match.Choose(top)
    }

    fun linePrice(side: Side, priceMinor: Long, chargeScope: String): Long {
        return if (side == Side.both && chargeScope == "each_side") priceMinor * 2 else priceMinor
    }

    fun currencyDigits(code: String): Int {
        return try {
            val d = Currency.getInstance(code).defaultFractionDigits
            if (d < 0) 2 else d
        } catch (_: Exception) {
            2
        }
    }

    fun formatMoney(minor: Long, currency: String, locale: Locale = Locale.US): String {
        val d = currencyDigits(currency)
        val factor = BigDecimal.TEN.pow(d)
        val amount = BigDecimal(minor).divide(factor)
        return try {
            val format = NumberFormat.getCurrencyInstance(locale)
            format.currency = Currency.getInstance(currency)
            format.minimumFractionDigits = d
            format.maximumFractionDigits = d
            format.format(amount)
        } catch (_: Exception) {
            "${amount.setScale(d)} $currency"
        }
    }
}
