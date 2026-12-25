package com.midinero.control.domain

/** Una cifra ya escrita, partida para darle más tamaño a los enteros: «1.284», «,50» y « €». */
data class MoneyParts(val before: String, val whole: String, val decimals: String, val after: String)

fun moneyParts(money: String): MoneyParts {
    val first = money.indexOfFirst { it.isDigit() }
    val last = money.indexOfLast { it.isDigit() }
    // Con los importes ocultos no hay cifras
    if (first < 0) return MoneyParts("", money, "", "")
    val number = money.substring(first, last + 1)
    val cut = number.length - 3
    val hasDecimals = cut > 0 && !number[cut].isDigit()
    return MoneyParts(
        before = money.substring(0, first),
        whole = if (hasDecimals) number.substring(0, cut) else number,
        decimals = if (hasDecimals) number.substring(cut) else "",
        after = money.substring(last + 1),
    )
}
