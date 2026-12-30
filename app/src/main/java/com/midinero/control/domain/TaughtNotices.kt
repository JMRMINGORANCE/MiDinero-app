package com.midinero.control.domain


/** Una palabra de un aviso y en qué línea está (0 es el título). */
data class NoticeWord(val text: String, val line: Int)

/** Qué era el aviso con el que se enseña a la app. */
enum class TaughtKind { EXPENSE, REFUND, INCOME, IGNORE }

/**
 * Un aviso del que se ha dicho qué palabra es el importe y cuáles el comercio. Con él se leen los que se le parecen: los que dicen lo
 * mismo con otras cifras y otro comercio, y detrás lo que sea (el saldo, la tarjeta, la hora…). Se prefiere que alguno no se
 * reconozca, y se pueda enseñar también, a que se apunte algo que no era.
 */
data class TaughtNotice(
    val id: String,
    val packageName: String,
    /** Nombre de la app, para la lista. */
    val app: String,
    val title: String,
    val text: String,
    val kind: TaughtKind,
    /** Qué palabra lleva el importe (null solo en los que no son un pago). */
    val amount: Int? = null,
    /** De qué palabra a cuál va el comercio; null si el aviso no lo dice. */
    val merchant: IntRange? = null,
    /** Cómo se llama lo que se apunta cuando el aviso no dice el comercio. */
    val name: String = "",
) {
    private val words = words(title, text)
    private val example = "$title\n$text"
    private val pattern: Regex? by lazy { runCatching { if (kind == TaughtKind.IGNORE) ignorePattern() else paymentPattern() }.getOrNull() }

    /** Lee un aviso de la misma app; null si no se parece al que se enseñó. */
    fun read(title: String, text: String): ParsedPayment? {
        if (kind == TaughtKind.IGNORE) return null
        val notice = "$title\n$text"
        val match = pattern?.find(notice) ?: return null
        // «Compra de 12 € en Zara rechazada»: si dice algo que el ejemplo no decía, no es lo mismo
        if (!PaymentParser.cautions(example).containsAll(PaymentParser.cautions(notice))) return null
        val amountFirst = merchant == null || amount!! < merchant.first
        val number = match.groups[if (amountFirst) 1 else 2] ?: return null
        val cents = parseAmountToCents(number.value)?.takeIf { it > 0 } ?: return null
        val found = if (merchant == null) null else match.groups[if (amountFirst) 2 else 1]?.value
        val shop = found?.let { PaymentParser.cleanMerchant(it) ?: it.trim() } ?: name
        if (shop.isBlank()) return null
        // Recargar la cuenta no es un gasto, salvo que sea justo lo que se ha enseñado
        if (found != null && PaymentParser.isTopUp(shop) && !PaymentParser.isTopUp(merchantText())) return null
        // El símbolo va pegado al importe, delante o detrás
        val around = notice.substring((number.range.first - 5).coerceAtLeast(0), (number.range.last + 7).coerceAtMost(notice.length)).lines().first { number.value in it }
        val foreign = Currencies.findForeignAmount(around)?.takeIf { (code, value) -> code != Currencies.base && value == cents }?.first
        return ParsedPayment(cents, shop.take(60), foreign ?: Currencies.base, refund = kind == TaughtKind.REFUND, income = kind == TaughtKind.INCOME)
    }

    /** Es de los que se dijo que no son un pago. */
    fun ignores(title: String, text: String): Boolean = kind == TaughtKind.IGNORE && pattern?.containsMatchIn("$title\n$text") == true

    /** El comercio tal como está en el ejemplo. */
    fun merchantText(): String = merchant?.let { range -> words.subList(range.first, range.last + 1).joinToString(" ") { it.text } }.orEmpty()

    /** «Pago de ___ en ___ con tu tarjeta», para reconocerlo en la lista. */
    fun summary(): String = words.mapIndexedNotNull { i, w ->
        when {
            i == amount || i == merchant?.first -> "___"
            merchant != null && i in merchant -> null
            else -> w.text
        }
    }.joinToString(" ").take(120)

    // ---------- El patrón ----------

    private fun paymentPattern(): Regex? {
        val at = amount?.takeIf { it in words.indices } ?: return null
        if (merchant != null && (merchant.first !in words.indices || merchant.last !in words.indices || at in merchant)) return null
        // «12,50 EUR»: la moneda va con el importe
        val money = if (at + 1 < words.size && at + 1 != merchant?.first && currency.matches(words[at + 1].text.trimEnd(*STOPS))) at + 1 else at
        val lastMark = maxOf(money, merchant?.last ?: -1)
        val end = tailEnd(lastMark)
        val p = StringBuilder("""^\s*""")
        var i = 0
        while (i <= end) {
            if (i > 0) p.append("""\s+""")
            when (i) {
                at -> {
                    val unit = if (money > at) words[money].text else words[at].text.replaceFirst(NUMBER, "").trimStart(*OPENERS)
                    p.append(literal(words[at].text.takeWhile { it in OPENERS })).append("""(?:$MONEY\s?)?[-−+]?(?:$MONEY\s?)?($NUM)(?:\s?$MONEY)?""")
                    p.append(literal(unit.takeLastWhile { it in STOPS }))
                    i = money
                }
                merchant?.first -> {
                    val first = words[merchant.first].text
                    val last = words[merchant.last].text
                    val stop = last.takeLastWhile { it in STOPS }
                    p.append(literal(first.takeWhile { it in OPENERS })).append("(.+?)")
                    // Acaba donde acabe la frase o la línea, o en lo que le siga
                    if (stop == ".") p.append("""(?:$SENTENCE_STOP|(?=\s*(?:\n|\z)))""")
                    else if (stop.isEmpty() && merchant.last == end) p.append("""(?=\s*(?:\n|\z)|$SENTENCE_STOP)""")
                    else p.append(literal(stop))
                    i = merchant.last
                }
                else -> p.append(similar(words[i].text))
            }
            i++
        }
        if (merchant == null || merchant.last != end) p.append("""(?![\p{L}\d])""")
        return Regex(p.toString(), RegexOption.IGNORE_CASE)
    }

    /** Hasta qué palabra se exige que coincida detrás de la última marcada: lo justo para saber dónde acaba el comercio. */
    private fun tailEnd(mark: Int): Int {
        var end = mark
        while (end + 1 < words.size && end - mark < TAIL && words[end + 1].line == words[mark].line && words[end].text.last() !in SENTENCE_END) end++
        return end
    }

    /**
     * Para no enseñar más los que no son un pago basta la primera frase, y ahí los nombres y las cifras pueden ser otros: «Tu recibo de
     * VODAFONE de 35 €» y «Tu recibo de ENDESA de 60 €» son el mismo aviso.
     */
    private fun ignorePattern(): Regex? {
        if (words.isEmpty()) return null
        val first = words.takeWhile { it.line == 0 }
        val body = words.drop(first.size).let { rest -> rest.take(rest.indexOfFirst { it.text.last() in SENTENCE_END }.let { if (it < 0) rest.size else it + 1 }) }
        fun line(list: List<NoticeWord>): String {
            val parts = mutableListOf<String>()
            list.forEachIndexed { i, w ->
                val named = w.text.any { it.isDigit() } || (i > 0 && w.text.trim(*OPENERS).firstOrNull()?.isUpperCase() == true) || (w.text.length > 2 && w.text.all { !it.isLetter() || it.isUpperCase() })
                if (!named) parts += similar(w.text) else if (parts.lastOrNull() != ANY_WORDS) parts += ANY_WORDS
            }
            return parts.joinToString("""\s+""")
        }
        return Regex("""^\s*""" + listOf(line(first), line(body)).filter { it.isNotEmpty() }.joinToString("""\s+"""), RegexOption.IGNORE_CASE)
    }

    /** La misma palabra con otras cifras; un mes o un día de la semana, con cualquier otro. */
    private fun similar(word: String): String {
        val core = word.trim(*OPENERS, *STOPS)
        if (Categorizer.normalize(core) in CALENDAR) return literal(word.takeWhile { it in OPENERS }) + """\p{L}+""" + literal(word.takeLastWhile { it in STOPS })
        val p = StringBuilder()
        var from = 0
        for (m in DIGITS.findAll(word)) {
            p.append(literal(word.substring(from, m.range.first))).append("""\d(?:[\d.,:/\-]*\d)?""")
            from = m.range.last + 1
        }
        return p.append(literal(word.substring(from))).toString()
    }

    private fun literal(text: String) = if (text.isEmpty()) "" else Regex.escape(text)

    companion object {
        /** Cuántas palabras se exigen detrás de la última marcada. */
        private const val TAIL = 3

        /** Cuántas palabras puede tener el nombre de un comercio. */
        private const val MAX_NAME = 10
        private const val NUM = PaymentParser.NUM
        private const val MONEY = """(?:\p{Sc}|[A-Z]{1,3}\$|EUR(?:OS?)?|USD|MXN|GBP|CHF|d[oó]lares|pesos|libras)"""

        /** Un punto que acaba la frase, y no el de «E.S. REPSOL» ni el de «AMAZON.ES». */
        private const val SENTENCE_STOP = """\.(?=\s*(?:\n|\z)|\s+(?-i:[¡¿]?\p{Lu}\p{Ll}))"""
        private const val ANY_WORDS = """\S+(?:\s+\S+){0,5}?"""
        private val NUMBER = Regex("""[-−+]?(?:$NUM)""")
        private val DIGITS = Regex("""\d(?:[\d.,:/\-]*\d)?""")
        private val currency = Regex(MONEY, RegexOption.IGNORE_CASE)
        private val OPENERS = charArrayOf('«', '"', '“', '\'', '(', '[', '*', ':')
        private val STOPS = charArrayOf('.', ',', ';', ':', '!', '?', '»', '"', '”', '\'', ')', ']')
        private const val SENTENCE_END = ".!?;"

        private val CALENDAR = (
            "enero febrero marzo abril mayo junio julio agosto septiembre setiembre octubre noviembre diciembre lunes martes miercoles jueves viernes sabado domingo " +
                "ene feb mar abr may jun jul ago sep sept oct nov dic lun mie jue vie sab dom hoy ayer " +
                "january february march april june july august september october november december monday tuesday wednesday thursday friday saturday sunday " +
                "jan apr aug dec mon tue wed thu fri sat sun today yesterday"
            ).split(' ').toSet()

        fun words(title: String, text: String): List<NoticeWord> =
            "$title\n$text".lines().flatMapIndexed { line, l -> l.split(Regex("""\s+""")).filter { it.isNotEmpty() }.map { NoticeWord(it, line) } }

        /** ¿Puede ser el importe? */
        fun hasNumber(word: String): Boolean = NUMBER.containsMatchIn(word) && word.none { it in ":/*•" }

        /** Lo que parece el importe, para empezar con ello marcado: el primer número con moneda o, si no, con céntimos. */
        fun guessAmount(words: List<NoticeWord>): Int? {
            fun has(i: Int) = hasNumber(words[i].text)
            fun money(i: Int) = has(i) && (words[i].text.any { it.category == CharCategory.CURRENCY_SYMBOL } || words.getOrNull(i + 1)?.let { currency.matches(it.text.trimEnd(*STOPS)) } == true || words.getOrNull(i - 1)?.let { currency.matches(it.text) } == true)
            // El texto, antes que el título: ahí suele estar la frase entera
            val order = words.indices.sortedBy { if (words[it].line == 0) 1 else 0 }
            return order.firstOrNull(::money) ?: order.firstOrNull { has(it) && Regex("""\d[.,]\d{2}(?!\d)""").containsMatchIn(words[it].text) }
        }

        /** Lo que parece el comercio, si la app ya sabe cuál es. */
        fun guessMerchant(title: String, text: String, words: List<NoticeWord>, amount: Int?): IntRange? {
            val name = Categorizer.normalize(PaymentParser.guessMerchant(title, text) ?: return null)
            for (first in words.indices) for (last in first until minOf(first + 8, words.size)) {
                if (words[last].line != words[first].line || (amount != null && amount in first..last)) break
                if (Categorizer.normalize(words.subList(first, last + 1).joinToString(" ") { it.text }) == name) return first..last
            }
            return null
        }

        /** De una palabra a otra, para marcar el comercio con dos toques; null si no pueden ser el mismo nombre (otra línea, muy lejos o con el importe en medio). */
        fun between(a: Int, b: Int, words: List<NoticeWord>, amount: Int?): IntRange? =
            (minOf(a, b)..maxOf(a, b)).takeIf { words[a].line == words[b].line && it.last - it.first < MAX_NAME && (amount == null || amount !in it) }

        /** Lee un aviso con lo que se ha enseñado de esa app, primero lo último. */
        fun read(taught: List<TaughtNotice>, packageName: String, title: String, text: String): ParsedPayment? =
            taught.asReversed().firstNotNullOfOrNull { t -> if (t.packageName == packageName) t.read(title, text) else null }

        fun ignored(taught: List<TaughtNotice>, packageName: String, title: String, text: String): Boolean =
            taught.any { it.packageName == packageName && it.ignores(title, text) }
    }
}
