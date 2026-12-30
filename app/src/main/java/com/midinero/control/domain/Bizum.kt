package com.midinero.control.domain

import com.midinero.control.data.Category
import com.midinero.control.data.Debt
import com.midinero.control.data.DefaultCategories
import com.midinero.control.data.Expense
import java.time.LocalDate
import kotlin.math.abs

/** Lo que dice el aviso de un Bizum recibido. [from] y [concept] pueden ir vacíos. Sin [bizum], es otro envío entre personas. */
data class ReceivedBizum(val amountCents: Long, val from: String, val concept: String, val bizum: Boolean = true)

/** Un Bizum recibido del que aún no has dicho de qué es. [id] es el de su aviso y [apps], las que lo han contado (la del banco, la de Bizum). */
data class PendingBizum(
    val id: String,
    val amountCents: Long,
    val from: String,
    val concept: String,
    val time: Long,
    val bizum: Boolean = true,
    val apps: Set<String> = emptySet(),
) {
    fun title(): String = when {
        !bizum -> tr("Dinero de $from", "Money from $from")
        from.isBlank() -> tr("Bizum recibido", "Bizum received")
        else -> tr("Bizum de $from", "Bizum from $from")
    }
}

/**
 * Lo que te devuelven los amigos: leer los Bizums recibidos en los avisos del banco y saber de qué gasto pueden ser. Así, si
 * pagas la cena de todos y luego te pasan su parte, la cena cuenta por lo que te ha costado a ti.
 */
object Bizum {
    /** Hasta cuántos días atrás se buscan los gastos de los que te pueden estar pagando una parte. */
    const val WINDOW_DAYS = 60L
    private const val DAY = 24L * 3600 * 1000

    private val word = Regex("""\bbizum\b""", RegexOption.IGNORE_CASE)

    /** Que llega dinero… */
    private val incoming = Regex(
        """\b(?:recibid[oa]s?|te\s+han?\s+(?:enviado|hecho|mandado|pasado|pagado|llegado)|te\s+(?:env[ií]a|manda|ha\s+llegado)|received|sent\s+you|abonad[oa]|ingresad[oa])\b""",
        RegexOption.IGNORE_CASE,
    )

    /** …y no que lo envías tú, que te lo piden, que ha fallado o que es publicidad. */
    private val notIncoming = Regex(
        """\b(?:has\s+(?:enviado|hecho|realizado|mandado|pagado|solicitado|pedido)|you(?:'ve|\s+have)?\s+sent|enviado\s+a|solicit|te\s+(?:pide|han?\s+pedido)|petici[oó]n|request|""" +
            """rechazad|denegad|cancelad|caducad|expirad|devuelt|no\s+se\s+ha|fallid|declined|failed|c[oó]digo|clave|promoci|consigue|gana\b|sorteo|activa\b|reg[ií]strate)""",
        RegexOption.IGNORE_CASE,
    )

    // El nombre acaba donde empieza el importe, el concepto, la fecha o la frase siguiente
    private const val NAME_END = """(?=\s+(?:por|con|en\s+concepto|de\s+\d|el\s+\d|a\s+las|v[ií]a|mediante|for|with|on\s+\d)\b|\s*[,;:(]|\s+[-–·|]|\.\s|\.?\s*$|\n)"""
    private val nameAfter = Regex("""\b(?:de\s+parte\s+de|de|from)\s+(?!un[oa]?\b|bizum\b|tu\b|parte\b)(\p{L}[^\n]*?)$NAME_END""", RegexOption.IGNORE_CASE)
    private val nameBefore = Regex("""(?:^|[.!:]\s+|\n)(\p{L}[^\n.!:]*?)\s+(?:te\s+han?\s+|te\s+env[ií]a|te\s+manda|(?:has\s+)?sent\s+you)""", RegexOption.IGNORE_CASE)
    private val concept = Regex("""(?:\b(?:en\s+)?concepto(?:\s+de)?|\basunto|\bmensaje|\bmotivo|\bmessage|\breference)\s*[:\-]?\s*[«"“']?([^\n»"”]+?)[»"”']?\s*(?:\.\s|\.?$|\n)""", RegexOption.IGNORE_CASE)
    private val initials = Regex("""(?:\p{L}\.)*\p{L}\.?""")
    private val particles = setOf("de", "del", "la", "las", "los", "y", "i", "da", "do", "van", "von")

    /** «Pablo te ha enviado 10 euros»: hay bancos que no dicen que es un Bizum, y otros (Revolut, N26…) que envían a su manera. */
    private val personToPerson = Regex("""\b(?:te\s+han?\s+enviado|te\s+env[ií]a|sent\s+you)\b""", RegexOption.IGNORE_CASE)

    fun isBizum(text: String): Boolean = word.containsMatchIn(text)

    /**
     * Lee el aviso de un Bizum recibido (o de otro envío de una persona); null si no lo es. [fromBizumApp]: viene de la app de
     * Bizum, que no repite su nombre.
     */
    fun received(title: String?, text: String?, fromBizumApp: Boolean = false): ReceivedBizum? {
        val t = title.orEmpty().trim()
        val body = text.orEmpty().trim()
        val all = "$t\n$body"
        val bizum = fromBizumApp || isBizum(all)
        if (!bizum && !personToPerson.containsMatchIn(all)) return null
        if (!incoming.containsMatchIn(all) || notIncoming.containsMatchIn(all)) return null
        val cents = PaymentParser.guessAmount(body) ?: PaymentParser.guessAmount(t) ?: return null
        val from = listOf(body, t).firstNotNullOfOrNull { source ->
            nameBefore.find(source)?.groupValues?.get(1)?.let(::cleanName) ?: nameAfter.findAll(source).firstNotNullOfOrNull { cleanName(it.groupValues[1]) }
        } ?: t.takeIf { it.isNotBlank() && !isBizum(it) && !incoming.containsMatchIn(it) && PaymentParser.guessAmount(it) == null }?.let(::personTitle)
        // Sin la palabra «Bizum» hace falta saber quién lo envía: si no, puede ser cualquier otra cosa
        if (!bizum && from == null) return null
        val about = concept.find(body)?.groupValues?.get(1)?.trim()?.trim('.', '-', ' ').orEmpty()
        return ReceivedBizum(cents, from.orEmpty(), about.take(60), bizum)
    }

    /** Si el título del aviso es un nombre de persona (y no el del banco). */
    private fun personTitle(title: String): String? =
        cleanName(title)?.takeIf { name -> PaymentApps.all.none { Categorizer.normalize(it.name).contains(Categorizer.normalize(name)) || Categorizer.normalize(name).contains(Categorizer.normalize(it.name)) } }

    /** «ANA GARCIA LOPEZ» → «Ana Garcia»; «MARIA DEL CARMEN RUIZ» → «Maria del Carmen». null si no es un nombre. */
    private fun cleanName(raw: String): String? {
        val words = raw.trim().trim('.', ',', '*', '-').split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.isEmpty() || words.any { w -> w.any { it.isDigit() } } || isBizum(raw)) return null
        if (Regex("""(?i)^(?:tu|su|un|una|el|la|has|cuenta|saldo|dinero|euros?|nuevo|nueva)$""").matches(words[0])) return null
        val kept = mutableListOf(words[0])
        var i = 1
        while (i < words.size && words[i].lowercase(SPANISH) in particles) kept += words[i++].lowercase(SPANISH)
        if (i < words.size) kept += words[i]
        return kept.joinToString(" ") { w ->
            when {
                initials.matches(w) -> w.uppercase(SPANISH).trimEnd('.') + "."
                w in particles || w.any { it.isLowerCase() } -> w
                else -> w.lowercase(SPANISH).replaceFirstChar { it.titlecase(SPANISH) }
            }
        }.take(40)
    }

    /** De quién es un ingreso ya apuntado: «BIZUM DE ANA GARCIA» → «Ana Garcia», «Ana» → «Ana». */
    fun personIn(merchant: String): String =
        nameAfter.find(merchant)?.groupValues?.get(1)?.let(::cleanName) ?: if (isBizum(merchant)) "" else cleanName(merchant).orEmpty()

    /** Lo que se apunta en la nota de lo devuelto. */
    fun note(from: String, date: LocalDate, bizum: Boolean): String {
        val who = when {
            bizum && from.isBlank() -> "Bizum"
            bizum -> tr("Bizum de $from", "Bizum from $from")
            from.isBlank() -> tr("Devuelto", "Paid back")
            else -> tr("Devuelto por $from", "Paid back by $from")
        }
        return "$who (${date.shortLabel()})"
    }

    /** Cómo se llama en las listas algo que te han devuelto: un Bizum, un amigo en mano o la devolución de una tienda. */
    fun label(note: String): String = when {
        note.startsWith("Bizum") -> "Bizum"
        note.startsWith("Devuelto") || note.startsWith("Paid back") -> tr("Devuelto", "Paid back")
        else -> tr("Devolución", "Refund")
    }

    /**
     * Los gastos de los que puede ser [bizum], el más probable primero: los que dice el concepto, los que salen a partes iguales
     * por ese importe, aquellos de los que ya te han devuelto otra parte igual y, entre lo demás, lo más reciente. Solo entran
     * los que aún tienen por devolver al menos ese importe.
     */
    fun candidates(bizum: PendingBizum, purchases: List<Expense>, refunded: Map<Long, Long>, categories: Map<Long, Category>): List<Expense> {
        val words = Categorizer.normalize(bizum.concept).split(' ').filter { it.length >= 3 }
        return purchases
            .filter { !it.isIncome && it.amountCents - (refunded[it.id] ?: 0) >= bizum.amountCents && it.timestamp in bizum.time - WINDOW_DAYS * DAY..bizum.time + DAY }
            .sortedWith(compareByDescending<Expense> { score(it, bizum, words, refunded[it.id] ?: 0, categories[it.categoryId]) }.thenByDescending { it.timestamp })
    }

    private val social = listOf(DefaultCategories.RESTAURANTES, DefaultCategories.OCIO, DefaultCategories.COMIDA_DOMICILIO)

    private fun score(e: Expense, bizum: PendingBizum, words: List<String>, refunded: Long, category: Category?): Int {
        val text = Categorizer.normalize("${e.merchant} ${e.note} ${category?.name.orEmpty()}")
        val days = ((bizum.time - e.timestamp) / DAY).toInt().coerceAtLeast(0)
        // La cena, el regalo… rara vez se llaman como el comercio, pero sí como la categoría
        val said = words.any { it in text } || (words.any { it in mealWords } && category != null && social.any { CategoryNames.matches(category.name, it) })
        val evenSplit = (2..12).any { n -> abs(e.amountCents - bizum.amountCents * n) <= n }
        return (if (said) 60 else 0) +
            (if (refunded > 0 && refunded % bizum.amountCents == 0L) 40 else 0) +
            (if (evenSplit) 20 else 0) +
            (if (category != null && social.any { CategoryNames.matches(category.name, it) }) 10 else 0) -
            days
    }

    private val mealWords = setOf("cena", "comida", "almuerzo", "desayuno", "cenita", "copas", "copa", "canas", "cerveza", "cervezas", "pizza", "tapas", "dinner", "lunch", "drinks", "meal", "entradas", "cine")

    /** Lo que pueden tardar dos apps en avisar del mismo Bizum. */
    const val SAME_MILLIS = 3 * 60_000L

    /**
     * ¿[new] es el mismo Bizum que [known], contado por otra app? Si lo cuenta la misma son dos: tras una cena, varios amigos
     * mandan lo mismo casi a la vez.
     */
    fun isSame(known: PendingBizum, new: PendingBizum): Boolean =
        known.amountCents == new.amountCents && abs(known.time - new.time) < SAME_MILLIS && (new.apps - known.apps).isNotEmpty() &&
            (known.from.isBlank() || new.from.isBlank() || sameName(known.from, new.from))

    /** «ANA GARCIA» (como lo pone el banco) y «Ana» son la misma persona. */
    fun sameName(a: String, b: String): Boolean {
        fun first(name: String) = Categorizer.normalize(name).substringBefore(' ')
        return first(a).length >= 2 && first(a) == first(b)
    }

    /** Si quien envía el Bizum te debía dinero (en Cuentas con amigos), su saldo: es más probable que te lo esté pagando. */
    fun debtor(bizum: PendingBizum, debts: List<Debt>): PersonBalance? =
        Split.balances(debts).firstOrNull { it.balanceCents > 0 && sameName(it.person, bizum.from) }
}
