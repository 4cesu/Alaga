package io.github.x4cesu.alaga.domain

import java.math.BigDecimal
import java.util.Locale

/** Money is whole centavos, so nothing is lost to rounding. */
const val MAX_MONEY = 1_000_000_000L
const val MAX_ODOMETER = 9_999_999

private val MONEY = Regex("""\d{1,9}(\.\d{1,2})?""")

/** 1,000 and 12,500.50, but not 0,250 or 85,50. */
private val THOUSANDS = Regex("""[1-9]\d{0,2}(,\d{3})+(\.\d+)?""")

private fun withoutThousands(text: String) = if (THOUSANDS.matches(text)) text.replace(",", "") else text

fun parseMoney(text: String): Long? {
    val clean = withoutThousands(text.trim())
    if (!MONEY.matches(clean)) return null
    return BigDecimal(clean).movePointRight(2).toLong().takeIf { it <= MAX_MONEY }
}

fun parseOdometer(text: String): Int? = withoutThousands(text.trim()).takeIf { it.length <= 7 }?.toIntOrNull()?.takeIf { it in 0..MAX_ODOMETER }

fun moneyText(centavos: Long, symbol: String): String =
    symbol + "%,d".format(Locale.US, centavos / 100) + if (centavos % 100 == 0L) "" else ".%02d".format(Locale.US, centavos % 100)

/** For a text field: no symbol and no commas. */
fun plainMoney(centavos: Long): String = moneyText(centavos, "").replace(",", "")
