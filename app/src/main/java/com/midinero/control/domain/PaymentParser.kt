package com.midinero.control.domain

data class ParsedPayment(
    /** En céntimos de [currency]. */
    val amountCents: Long,
    val merchant: String,
    val currency: String = Currencies.base,
    /** Devolución de una compra (el importe es lo devuelto, en positivo). */
    val refund: Boolean = false,
    /** Dinero que entra. Solo sale de avisos que se le han enseñado a la app. */
    val income: Boolean = false,
)

/**
 * Extrae importe y comercio del texto de una notificación de pago de Google Pay / Google Wallet.
 *
 * Google no publica el formato exacto y cambia según versión e idioma, así que el parser es
 * tolerante: busca un importe en euros en el título o en el texto y deduce el comercio
 * del título (formato habitual: título = comercio, texto = importe y tarjeta) o de frases
 * como "Has pagado 12,50 € en MERCADONA".
 */
object PaymentParser {

    // Miles con punto, espacio, espacio duro o coma («1.234,56», «1 234,56», «1,234.56» en inglés)
    internal const val NUM = """\d{1,3}(?:[.,\s\u00A0]\d{3})+(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?"""

    /** Cómo se escribe la moneda principal en los avisos: «€», «EUR», «euros»; «$», «USD», «dólares»; «MX$», «pesos». */
    private fun mainSymbol(code: String): String = when (code) {
        // Un «$» pegado a letras es de otra moneda («US$», «MX$», «CA$»)
        Currencies.USD -> """(?:US\$|(?<![A-Za-z])\$|\bUSD\b|\bd[oó]lares?\b|\bdollars?\b)"""
        Currencies.MXN -> """(?:MX\$|MXN\$|(?<![A-Za-z])\$|\bMXN\b|\bpesos?\b)"""
        else -> """(?:€|\bEUR(?:OS?)?\b)"""
    }

    private class Amounts(val after: Regex, val before: Regex)

    private val amountsByCurrency = java.util.concurrent.ConcurrentHashMap<String, Amounts>()

    private val amounts: Amounts
        get() = amountsByCurrency.getOrPut(Currencies.base) {
            val sym = mainSymbol(Currencies.base)
            Amounts(
                Regex("""($NUM)\s?$sym""", RegexOption.IGNORE_CASE),
                // Sin cortar un número a medias («€1,234.56» no es 1,23 €)
                Regex("""$sym\s?($NUM)(?![.,]?\d)""", RegexOption.IGNORE_CASE),
            )
        }

    private val amountAfter: Regex get() = amounts.after
    private val amountBefore: Regex get() = amounts.before

    /** "... en COMERCIO", "... at MERCHANT", "... a COMERCIO" */
    // Un punto solo corta el comercio si acaba la frase («… en MERCADONA. Tu saldo…»), no en «AMAZON.ES» ni «E.S. 1234».
    private const val END = """(?:\s+con\s+|\s+with\s+|\s+usando\s+|\s+mediante\s+|\s+el\s+\d|,?\s+fecha\b|,\s+(?:con|el|a\s+las|tarjeta|saldo)\b|\s+\(|\.(?=\s+\p{Lu}\p{Ll}|\s*$)|[·•|]|$)"""

    private val merchantAfterPreposition = Regex(
        """(?:\ben|\bat|\bto|\ba)\s+(.+?)$END""",
        RegexOption.IGNORE_CASE,
    )

    /** Recibos domiciliados: «recibo de 45,20 € de IBERDROLA». Solo se usa si no hay «en/a/at…». */
    private val merchantAfterDe = Regex("""^\s*de\s+(.+?)$END""", RegexOption.IGNORE_CASE)

    // Hay bancos que ponen el comercio delante del importe
    private const val BEFORE_AMOUNT = """\s*[,:\-–]?\s*(?:(?:por|de|for|of)\s+)?(?:un\s+)?(?:(?:importe|total|valor|amount)\s+(?:de|of)\s+)?[\-−]?\s*$"""

    /** «Compra en MERCADONA por 12,50 €», «Bizum enviado a ANA por 25 €». Salta «en tu tarjeta», «a las 14:05»… */
    private val merchantBeforeAmount = Regex("""(?:\ben|\bat|\bto|\ba)\s+(?!tu\b|su\b|la\s+tarjeta|la\s+cuenta|las\s+\d|el\s+\d|\W*\d)(.+?)$BEFORE_AMOUNT""", RegexOption.IGNORE_CASE)

    /** «Recibo de IBERDROLA por importe de 45,20 €». */
    private val billBeforeAmount = Regex("""\b(?:recibo|adeudo|cargo|domiciliaci[oó]n|factura)\s+(?:de|del)\s+(.+?)$BEFORE_AMOUNT""", RegexOption.IGNORE_CASE)

    /** «Compra realizada: MERCADONA 12,50 €», «MERCADONA: 12,50 €». */
    private val labelBeforeAmount = Regex("""(?:^|\n|[:\-–]\s)\s*([^\n:]+?)$BEFORE_AMOUNT""")

    /** «12,50 EUR. MERCADONA», «Compra 12,50 EUR MERCADONA»: justo detrás y con mayúscula. */
    private val merchantRightAfter = Regex("""^[\s.,;:\-–]*(\p{Lu}.*?)$END""")

    /** «tarjeta acabada en 1234»: ese «en» no lleva a ningún comercio. */
    private val cardEnding = Regex("""\b(?:acabad|terminad|finalizad)[oa]\s+en\s+\W*\d+""", RegexOption.IGNORE_CASE)

    /**
     * Notificaciones que no son un gasto. Se buscan como palabras (o raíces al principio de palabra),
     * para no descartar comercios como «Café Saldoni» o «Gasolinera Abonos».
     */
    private val ignoreWords = Regex(
        """\b(?:reembols|devoluci[oó]n|devuelt|rechazad|denegad|no se ha podido|fallid|refund|declined|failed|""" +
            """cancelad|has recibido|te han enviado|received|ingreso\b|ingresad|abono\b|anulad|not completed|""" +
            """no completad|promoci|oferta\b|cashback|recompensa|gana\b|consigue|transferencia recibida|""" +
            """n[oó]mina\b|l[ií]mite\b)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Frases de los bancos que llevan un importe y todavía no son un pago: una compra por autorizar (con su código), dinero que
     * te piden, un recibo que llegará o una oferta para pagar a plazos.
     */
    private val notYet = Regex(
        """(?:^|[.!¡?¿:\n]\s*)(?:quieres\s+|debes\s+|necesitas\s+|puedes\s+)?(?:autoriza|confirma|valida|firma|aprueba|acepta|autorice|confirme|authori[sz]e|confirm|approve|fracciona|aplaza|financia|divide)(?:r|la|lo)?\s+(?:la|tu|esta|este|el|su|una|un|the|your|this)\b|""" +
            """\bpara\s+(?:autorizar|confirmar|validar|firmar|aprobar)\b|\bpendientes?\s+de\s+(?:autoriza|confirma|aproba|valida|firma|acepta|pago)|\bpagos?\s+pendientes?\b|""" +
            """\bsolicit(?:a|ado|ada|an|ud|udes)\b|\bte\s+(?:pide|piden|ha\s+pedido|han\s+pedido)\b|\brequest(?:s|ed)?\b|""" +
            """\brecibo[^.\n]{0,60}\bse\s+(?:cargar|cobrar)[aá]|\bse\s+(?:cargar|cobrar)[aá][^.\n]{0,30}\brecibo|""" +
            """\bpago[^.\n]{0,40}\bvence\b|\bvence\s+(?:hoy|mañana|pronto|el\s+\d|en\s+\d)""",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Mensajes con un código para autorizar algo: ni se apuntan ni se guardan. No lo es el «código de autorización 123456» (o de
     * operación) que algunos bancos ponen en las compras ya hechas.
     */
    private val withCode = run {
        val code = """(?:c[oó]digo|clave|code|otp|pin)\b(?!\s+(?:de\s+)?(?:autorizaci|operaci|referencia|comercio|postal|authori[sz]ation))"""
        Regex(
            """\b(?:tu|your)\s+$code[^\n.]{0,30}\b\d{4,8}\b|\b$code[^\n.]{0,15}\b\d{4,8}\b\s+(?:para|to|for)\b|\b\d{4,8}\b\s+(?:es\s+tu|is\s+your)\s+$code""",
            RegexOption.IGNORE_CASE,
        )
    }

    /** Mover dinero tuyo, intereses e inversiones: no son un gasto salvo que el aviso hable también de un pago. */
    private val ownMoney = Regex(
        """\b(?:traspas(?:o|ad[oa]|aste)|hucha|vault|pocket|intereses|saveback|round-?ups?|aportaci[oó]n|pr[oó]xim[oa]\s+(?:recibo|cargo|pago|cuota)|""" +
            """plan\s+de\s+inversi[oó]n|savings?\s+plan|orden\s+de\s+(?:compra|venta)|(?:orden|compra|venta)\s+ejecutad[oa])\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Publicidad del banco, con la misma salvedad. */
    private val ads = Regex(
        """\b(?:preconcedid|pre-?aprobad|pre-?approved|sorteo)|\b(?:tienes|disfruta|aprovecha|ll[eé]vate|te\s+regalamos)\b[^.\n]{0,40}\bde\s+(?:descuento|regalo)\b|""" +
            """\bhasta\s+(?:$NUM)\s?(?:€|EUR)|\bup\s+to\s+[€$£]\s?\d""",
        RegexOption.IGNORE_CASE,
    )

    /** De [ownMoney] y [ads] se mira solo el texto: el título de Google Wallet es el comercio, y puede llamarse «La Hucha». */
    private fun hasWords(words: Regex, title: String, body: String): Boolean = words.containsMatchIn(body.ifBlank { title })

    /** Lo que solo se dice de un pago hecho: «Has pagado…», «Compra de…». */
    private val paidWords = Regex(
        """\b(?:has\s+pagado|ha\s+pagado|pagaste|has\s+gastado|(?:compra|pago|cargo)\s+(?:de|por|en|con|realizad[oa]|aceptad[oa])|you(?:'ve)?\s+(?:paid|spent)|payment\s+(?:of|at|to)|purchase\s+(?:of|at))\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Devoluciones de una compra: se apuntan restando, salvo que el aviso diga que algo ha fallado. */
    private val refundWords = Regex("""\b(?:reembols|devoluci[oó]n|devuelt|refund)""", RegexOption.IGNORE_CASE)

    /** Lo que, junto a una devolución, sigue sin ser un movimiento (fallos, promociones, nóminas). */
    private val refundIgnoreWords = Regex(
        """\b(?:rechazad|denegad|no se ha podido|fallid|declined|failed|cancelad|anulad|not completed|no completad|""" +
            """promoci|oferta\b|cashback|recompensa|gana\b|consigue|n[oó]mina\b|l[ií]mite\b|solicitud|solicitad|requested|en tr[aá]mite|pendiente|pending)""",
        RegexOption.IGNORE_CASE,
    )

    /** Primer importe en euros que aparezca en el texto, para proponerlo al apuntar a mano un aviso no reconocido. */
    fun guessAmount(text: String): Long? =
        (amountAfter.find(text) ?: amountBefore.find(text))?.groupValues?.get(1)?.let { parseAmountToCents(it) }?.takeIf { it > 0 }

    /**
     * ¿Merece la pena enseñar en «Avisos no reconocidos» un aviso que no se ha apuntado? Los que llevan un código no se guardan
     * nunca, y la publicidad solo estorba.
     */
    fun worthReviewing(title: String?, text: String?): Boolean {
        val all = "${title.orEmpty()}\n${text.orEmpty()}"
        return PaymentApps.looksLikeMoney(all) && !withCode.containsMatchIn(all) && !(hasWords(ads, title.orEmpty(), text.orEmpty()) && !paidWords.containsMatchIn(all))
    }

    /** ¿El texto (de un aviso o de una fila del banco) es una devolución que sí se ha hecho? */
    fun isRefundText(text: String): Boolean = refundWords.containsMatchIn(text) && !refundIgnoreWords.containsMatchIn(text)

    /** Lo que en un aviso puede decir que no es un pago hecho: una compra rechazada, por confirmar, un código, una devolución, publicidad… */
    internal fun cautions(text: String): Set<String> =
        listOf(ignoreWords, notYet, withCode, refundWords, refundIgnoreWords, ownMoney, ads).flatMap { words -> words.findAll(text).map { it.value.lowercase(SPANISH).trim() } }.toSet()

    /** El comercio, aunque el aviso no se dé por bueno; null si no se ve. */
    internal fun guessMerchant(title: String, text: String): String? = findMerchant(withoutBalance(title.trim()).trim(), withoutBalance(text.trim()).trim())?.takeUnless { PaymentApps.isAppName(it) }

    internal fun cleanMerchant(raw: String): String? = clean(raw)

    /** Frases de saldo o balance: se quitan y, si no queda nada más, el aviso no es un gasto. */
    private val balanceSentence = Regex("""\b(?:saldo|balance)\b""", RegexOption.IGNORE_CASE)

    /** Quita las frases que hablan del saldo («… en AMAZON. Tu saldo es 1.234,00 EUR»). */
    private fun withoutBalance(text: String): String {
        if (!balanceSentence.containsMatchIn(text)) return text
        return text.split(Regex("""\.\s+|\n|\s[·|]\s""")).filterNot { balanceSentence.containsMatchIn(it) }.joinToString("\n")
    }

    /** Títulos genéricos que no son el nombre de un comercio. */
    private val genericTitles = listOf(
        "google pay", "google wallet", "wallet", "pago", "pagado", "compra", "payment",
        "transacción", "transaccion", "tarjeta", "visa", "mastercard",
        "devolución", "devolucion", "reembolso", "refund", "has recibido",
    )

    /** Palabras de banco: si un texto solo tiene de estas («Cargo en cuenta», «Compra con tarjeta 1234»), no es un comercio. */
    private val bankWords = Regex(
        """(?i)(?:nuev[oa]|pago|pagado|compra|cargo|cargado|recibo|adeudo|movimientos?|operaci[oó]n|transacci[oó]n|aviso|alerta|notificaci[oó]n|domiciliaci[oó]n|transferencia|bizum|""" +
            """tarjeta|cuenta|saldo|disponible|importe|total|fecha|hora|ref|plazos|comercio|establecimiento|internet|cr[eé]dito|d[eé]bito|visa|mastercard|contactless|m[oó]vil|online|banco|has|he|se|ha|hemos|""" +
            """realizad[oa]|efectuad[oa]|aceptad[oa]|aprobad[oa]|autorizad[oa]|confirmad[oa]|enviad[oa]|hecho|listo|en|con|de|del|a|al|por|tu|su|la|el|un|una|card|payment|purchase|account|new|with|your|[\W\d]+)""",
    )

    /** ¿Parece el nombre de un comercio («BURGER KING», «El Corte Inglés») y no una frase («Consulta tu app»)? */
    private fun looksLikeName(text: String): Boolean =
        ':' !in text && text.split(Regex("""\s+""")).all { w -> w.lowercase(SPANISH) in nameParticles || w.firstOrNull { it.isLetterOrDigit() }?.isLowerCase() != true }

    private val nameParticles = setOf("de", "del", "la", "las", "el", "los", "y", "e", "a", "en", "of", "the", "and", "&")

    private fun onlyBankWords(text: String): Boolean = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }.all { bankWords.matches(it.trim('.', ',', ':', ';', '!', '¡')) }

    private val leadingVerb = Regex(
        """(?i)^\s*(has\s+)?(pagado|pago|compra|compraste|cargo|paid|payment|purchase)(\s+(realizad[oa]|de))?\s+(en|a|at|to)\s+""",
    )

    /** «Devolución de AMAZON», «Reembolso en Zara», «Refund from Uber» → solo el comercio. */
    private val leadingRefund = Regex("""(?i)^\s*(devoluci[oó]n|reembolso|refund)\s+(de|en|from|at)\s+""")

    /** «… a favor de IBERDROLA», «… a nombre de ANA». */
    private val leadingFavor = Regex("""(?i)^\s*(?:favor|nombre)\s+de\s+""")

    private val notMerchant = Regex(
        """(?i)^(las?|el|hoy|ayer)\s+\d.*|^(tu|su)\s+(tarjeta|cuenta|card)\b.*""",
    )

    /**
     * Recargas de la cuenta de Revolut pagadas con la tarjeta de otro banco («REVOLUT**1234», «Revolut Ltd»):
     * es mover dinero entre cuentas propias, no un gasto.
     */
    fun isTopUp(merchant: String): Boolean = merchant.lowercase(SPANISH).contains("revolut")

    fun parse(title: String?, text: String?): ParsedPayment? {
        val payment = parseRaw(title, text) ?: return null
        if (isTopUp(payment.merchant)) return null
        // Sin comercio reconocible pero el aviso habla de Revolut (p. ej. «Recarga Revolut · 50 €»)
        if (payment.merchant == fallbackMerchant() && "$title $text".lowercase(SPANISH).contains("revolut")) return null
        return payment
    }

    private fun fallbackMerchant() = tr("Pago con Google Pay", "Google Pay payment")

    private fun parseRaw(title: String?, text: String?): ParsedPayment? {
        val t = withoutBalance(title.orEmpty().trim()).trim()
        val body = withoutBalance(text.orEmpty().trim()).trim()
        val all = "$t\n$body"
        if (all.isBlank()) return null
        val refund = refundWords.containsMatchIn(all)
        if (refund) {
            if (refundIgnoreWords.containsMatchIn(all)) return null
        } else if (ignoreWords.containsMatchIn(all) || notYet.containsMatchIn(all) || withCode.containsMatchIn(all)) return null
        else if ((hasWords(ownMoney, t, body) || hasWords(ads, t, body)) && !paidWords.containsMatchIn(all)) return null

        val amountMatch = amountAfter.find(body) ?: amountBefore.find(body)
            ?: amountAfter.find(t) ?: amountBefore.find(t) ?: return parseForeign(t, body)
        val amount = parseAmountToCents(amountMatch.groupValues[1]) ?: return null
        if (amount <= 0) return null

        val merchant = findMerchant(t, body) ?: if (refund) tr("Devolución", "Refund") else fallbackMerchant()
        return ParsedPayment(amount, merchant, refund = refund)
    }

    /** Pago en otra moneda ("\$12.50 at Starbucks"): se devuelve en esa moneda para convertirlo luego. */
    private fun parseForeign(title: String, body: String): ParsedPayment? {
        val (code, cents) = Currencies.findForeignAmount(body) ?: Currencies.findForeignAmount(title) ?: return null
        val refund = refundWords.containsMatchIn("$title\n$body")
        val merchant = merchantAfterPreposition.find(body)?.groupValues?.get(1)?.let { clean(it) }
            ?.takeIf { Currencies.findForeignAmount(it) == null }
            ?: title.takeIf { t -> t.isNotBlank() && genericTitles.none { t.lowercase(SPANISH).startsWith(it) } && Currencies.findForeignAmount(t) == null }
                ?.let { clean(it) }
            ?: tr("Pago en $code", "Payment in $code")
        return ParsedPayment(cents, merchant, code, refund = refund)
    }

    private fun findMerchant(title: String, body: String): String? {
        // 1) "Has pagado 12,50 € en MERCADONA"
        for (source in listOf(body, title)) {
            val afterAmount = amountAfter.find(source)?.let { source.substring(it.range.last + 1) }
                ?: amountBefore.find(source)?.let { source.substring(it.range.last + 1) }
            if (afterAmount != null) {
                merchantAfterPreposition.find(afterAmount)?.groupValues?.get(1)?.let { candidate ->
                    clean(candidate)?.let { return it }
                }
                merchantAfterDe.find(afterAmount)?.groupValues?.get(1)?.let { candidate ->
                    clean(candidate)?.let { return it }
                }
            }
        }
        // 2) «Compra en MERCADONA por 12,50 €», «Recibo de IBERDROLA de 45,20 €»: el comercio va delante
        for (source in listOf(body, title)) {
            val before = beforeAmount(source)?.replace(cardEnding, "") ?: continue
            (merchantBeforeAmount.find(before) ?: billBeforeAmount.find(before))?.groupValues?.get(1)
                ?.let { clean(it) }?.takeUnless { onlyBankWords(it) }?.let { return it }
        }
        // 3) Título = comercio (formato habitual de Google Wallet)
        val named = title.isNotBlank() && amountAfter.find(title) == null && amountBefore.find(title) == null
        val lt = title.lowercase(SPANISH)
        val generic = onlyBankWords(title) || genericTitles.any { lt == it || lt.startsWith("$it ") && lt.length < it.length + 12 }
        val fromBank = PaymentApps.isAppName(title)
        if (named && !generic && !fromBank) clean(title)?.let { return it }
        // 4) El título solo dice qué banco es: «Compra realizada: MERCADONA 12,50 €», «12,50 EUR. MERCADONA»
        if (generic || fromBank) {
            val around = listOfNotNull(
                beforeAmount(body)?.let { labelBeforeAmount.find(it) },
                (amountAfter.find(body) ?: amountBefore.find(body))?.let { merchantRightAfter.find(body.substring(it.range.last + 1)) },
            )
            around.firstNotNullOfOrNull { m -> clean(m.groupValues[1])?.takeIf { looksLikeName(it) && !onlyBankWords(it) && !paidWords.containsMatchIn(it) } }?.let { return it }
        }
        // 5) Primera línea del texto que no sea el importe ni la tarjeta
        body.lines().map { it.trim() }.firstOrNull { line ->
            line.isNotEmpty() && amountAfter.find(line) == null && amountBefore.find(line) == null &&
                !line.contains("••") && !line.contains("**")
        }?.let { clean(it)?.takeUnless { m -> onlyBankWords(m) }?.let { m -> return m } }
        // Sin nada mejor, el banco
        return if (named && fromBank) clean(title) else null
    }

    /** Lo que hay delante del importe, en su misma línea. */
    private fun beforeAmount(text: String): String? =
        (amountAfter.find(text) ?: amountBefore.find(text))?.let { text.substring(0, it.range.first).substringAfterLast('\n') }?.takeIf { it.isNotBlank() }

    private fun clean(raw: String): String? {
        val s = raw
            // Emojis delante o detrás del nombre
            .replace(Regex("""^[\p{So}\p{Sk}\uFE0F\u200D\s]+|[\p{So}\p{Sk}\uFE0F\u200D\s]+$"""), "")
            .replace(Regex("""\s+"""), " ")
            .replace(Regex("""(?i)\s*(con|with)\s+(visa|mastercard|tarjeta|card).*$"""), "")
            .replace(Regex("""[•*]{2,}\s*\d{2,4}"""), "")
            // "… at Lidl was successful", "… en Zara ha sido aprobado": el final no es parte del comercio
            .replace(Regex("""(?i)\s+(was|has been|is)\s+(successful|approved|completed|declined)\b.*$"""), "")
            .replace(Regex("""(?i)\s+(ha sido|se ha|fue|est[aá])\s+(aprobad[oa]|realizad[oa]|completad[oa]|autorizad[oa]|confirmad[oa]|exitos[oa])\b.*$"""), "")
            // "Pagado en MERCADONA", "Compra en Zara", "Payment at Starbucks" -> solo el comercio
            .replace(leadingVerb, "")
            .replace(leadingRefund, "")
            .replace(leadingFavor, "")
            .trim()
            .trim('.', ',', ':', ';', '-', '·', '•', '|', ' ')
        if (s.length < 2) return null
        if (s.none { it.isLetter() }) return null
        // "a las 13:05", "el 12/05": no son comercios
        if (notMerchant.matches(s)) return null
        return s.take(60)
    }
}
