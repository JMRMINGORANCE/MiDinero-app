package com.midinero.control.domain

import com.midinero.control.domain.TaughtKind.EXPENSE
import com.midinero.control.domain.TaughtKind.IGNORE
import com.midinero.control.domain.TaughtKind.INCOME
import com.midinero.control.domain.TaughtKind.REFUND
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TaughtNoticesTest {
    private val bank = "com.banco.pueblo"

    @After
    fun tearDown() { Currencies.base = Currencies.EUR }

    /** Enseña un aviso marcando el importe y el comercio por su texto, como con el dedo. */
    private fun teach(title: String, text: String, amount: String?, merchant: String? = null, kind: TaughtKind = EXPENSE, name: String = "Banco del Pueblo"): TaughtNotice {
        val words = TaughtNotice.words(title, text)
        val at = amount?.let { a -> words.indexOfFirst { a in it.text }.also { assertTrue("$a no está en $words", it >= 0) } }
        val range = merchant?.let { m ->
            val parts = m.split(' ')
            val first = words.indices.first { i -> parts.indices.all { k -> words.getOrNull(i + k)?.text?.contains(parts[k]) == true } }
            first..first + parts.lastIndex
        }
        return TaughtNotice("1", bank, "Banco del Pueblo", title, text, kind, at, range, name)
    }

    private fun TaughtNotice.check(title: String, text: String, cents: Long?, merchant: String = "") {
        val p = read(title, text)
        if (cents == null) return assertNull("No debía apuntarse: $p", p)
        assertNotNull("No reconoce «$text»", p)
        assertEquals(merchant to cents, p!!.merchant to p.amountCents)
    }

    @Test
    fun conUnEjemploLeeLosSiguientes() {
        val t = teach("Banco del Pueblo", "Tarjeta *1234: operación por 12,50 EUR en MERCADONA VALENCIA con fecha 12/05 14:05. Disponible 1.234,56 EUR", "12,50", "MERCADONA VALENCIA")
        t.check(t.title, t.text, 1_250, "MERCADONA VALENCIA")
        t.check("Banco del Pueblo", "Tarjeta *9876: operación por 1.045,00 EUR en IKEA con fecha 3/06 9:30. Disponible 12,00 EUR", 104_500, "IKEA")
        t.check("Banco del Pueblo", "Tarjeta *9876: operación por 3 EUR en BAR EL PUERTO con fecha 3/06 9:30", 300, "BAR EL PUERTO")
        // Otra cosa del mismo banco
        t.check("Banco del Pueblo", "Tarjeta *9876: retirada de 50,00 EUR en CAJERO 12 con fecha 3/06", null)
        t.check("Banco del Pueblo", "Tu extracto de mayo ya está disponible", null)
        t.check("Otro título", t.text, null)
    }

    /** Lo que importa de verdad: que no apunte lo que no se ha pagado. */
    @Test
    fun unaRechazadaNoSeApuntaAunqueEmpieceIgual() {
        val t = teach("", "Operación de 12,50 € en ZARA", "12,50", "ZARA")
        t.check("", "Operación de 30,00 € en AMAZON.ES", 3_000, "AMAZON.ES")
        t.check("", "Operación de 30,00 € en AMAZON.ES rechazada por falta de saldo", null)
        t.check("", "Operación de 30,00 € en AMAZON.ES. Ha sido denegada", null)
        t.check("", "Operación de 30,00 € en AMAZON.ES. Tu código para autorizarla es 482913", null)
        t.check("", "Operación de 30,00 € en AMAZON.ES devuelta", null)
    }

    @Test
    fun elComercioPuedeIrDelanteEnElTituloOAlFinal() {
        teach("ZARA", "Has usado 12,50€ de tu límite", "12,50", "ZARA").run {
            check("LEROY MERLIN", "Has usado 1.012,50€ de tu límite", 101_250, "LEROY MERLIN")
        }
        teach("Movimiento", "CAFÉ LUNA 3,20 €", "3,20", "CAFÉ LUNA").run {
            check("Movimiento", "RENFE VIAJEROS 45,10 €", 4_510, "RENFE VIAJEROS")
        }
        teach("Movimiento", "Uso de tarjeta: 3,20 € - CAFÉ LUNA. Consulta tu app", "3,20", "CAFÉ LUNA").run {
            check("Movimiento", "Uso de tarjeta: 8 € - E.S. REPSOL 1234. Consulta tu app", 800, "E.S. REPSOL 1234")
            check("Movimiento", "Uso de tarjeta: 8 € - AMAZON.ES", 800, "AMAZON.ES")
        }
        teach("", "Débito «Farmacia Ruiz» 9,95 EUR", "9,95", "Farmacia Ruiz").run {
            check("", "Débito «Óptica Sol» 120 EUR", 12_000, "Óptica Sol")
        }
    }

    @Test
    fun lasCifrasLasFechasYLosMesesCambian() {
        val t = teach("", "El 12 de mayo a las 14:05 se anotó 12,50 € de GAS NATURAL en cuenta ES12***34", "12,50", "GAS NATURAL")
        t.check("", "El 3 de Junio a las 9:30 se anotó 48,20 € de ENDESA XXI en cuenta ES12***34", 4_820, "ENDESA XXI")
        t.check("", "El 3 de junio a las 9:30 se anuló 48,20 € de ENDESA XXI en cuenta ES12***34", null)
    }

    @Test
    fun sinComercioSeApuntaConElNombreQueSeLePuso() {
        val t = teach("Aviso", "Adeudo de cuota mensual: 32,00 EUR", "32,00", name = "Gimnasio")
        t.check("Aviso", "Adeudo de cuota mensual: 35,50 EUR", 3_550, "Gimnasio")
        assertFalse(teach("Aviso", "Adeudo de cuota mensual: 32,00 EUR", "32,00", name = "").read("Aviso", "Adeudo de cuota mensual: 32,00 EUR") != null)
    }

    @Test
    fun devolucionesEIngresos() {
        val refund = teach("", "Devolución de 20,00 € de ZARA en tu tarjeta", "20,00", "ZARA", REFUND)
        assertEquals(ParsedPayment(1_500, "PRIMARK", refund = true), refund.read("", "Devolución de 15,00 € de PRIMARK en tu tarjeta"))
        assertNull(refund.read("", "Devolución de 15,00 € de PRIMARK en tu tarjeta pendiente de aprobar"))
        val pay = teach("Nómina", "Has recibido 1.850,00 € de EMPRESA SL", "1.850,00", "EMPRESA SL", INCOME)
        assertEquals(ParsedPayment(190_000, "EMPRESA SL", income = true), pay.read("Nómina", "Has recibido 1.900,00 € de EMPRESA SL"))
    }

    @Test
    fun elImporteEnOtraMonedaSeApuntaEnEsaMoneda() {
        val t = teach("", "Spent £12.50 at TESCO with card 1234", "12.50", "TESCO")
        assertEquals(ParsedPayment(1_250, "TESCO", "GBP"), t.read(t.title, t.text))
        assertEquals("EUR", t.read("", "Spent €8.00 at LIDL with card 1234")!!.currency)
        val after = teach("", "Cargo por 12,50 USD en UBER con tarjeta", "12,50", "UBER")
        assertEquals(ParsedPayment(900, "LYFT", "USD"), after.read("", "Cargo por 9,00 USD en LYFT con tarjeta"))
    }

    /** Recargar otra cuenta tuya con esa tarjeta no es un gasto. */
    @Test
    fun lasRecargasNoCuentan() {
        val t = teach("", "Operación de 12,50 € en ZARA", "12,50", "ZARA")
        t.check("", "Operación de 50,00 € en REVOLUT**1234", null)
        teach("", "Operación de 12,50 € en REVOLUT**1234", "12,50", "REVOLUT**1234").check("", "Operación de 50,00 € en REVOLUT**9876", 5_000, "REVOLUT")
    }

    @Test
    fun losQueNoSonUnPagoDejanDeEnsenarse() {
        val t = teach("Banco del Pueblo", "Tu recibo de VODAFONE de 35,00 € se cargará el 12/05. Revisa tu saldo", null, kind = IGNORE)
        assertNull(t.read(t.title, t.text))
        assertTrue(t.ignores(t.title, t.text))
        assertTrue(t.ignores("Banco del Pueblo", "Tu recibo de ENDESA ENERGÍA XXI de 60,10 € se cargará el 3/06"))
        assertFalse(t.ignores("Banco del Pueblo", "Tu recibo de ENDESA de 60,10 € ha sido devuelto"))
        assertFalse(t.ignores("Banco del Pueblo", "Operación de 60,10 € en ENDESA"))
    }

    @Test
    fun soloValeParaSuAppYMandaLoUltimo() {
        val first = teach("", "Operación de 12,50 € en ZARA", "12,50", "ZARA")
        val second = first.copy(id = "2", kind = REFUND)
        assertTrue(TaughtNotice.read(listOf(first, second), bank, "", "Operación de 3 € en LIDL")!!.refund)
        assertNull(TaughtNotice.read(listOf(first), "otra.app", "", "Operación de 3 € en LIDL"))
    }

    // ---------- Al marcarlo con el dedo ----------

    @Test
    fun yaVieneMarcadoLoQueParece() {
        val title = "Banco del Pueblo"
        val text = "Tarjeta *1234: operación por 12,50 EUR en MERCADONA VALENCIA el 12/05. Disponible 1.234,56 EUR"
        val words = TaughtNotice.words(title, text)
        val amount = TaughtNotice.guessAmount(words)
        assertEquals("12,50", words[amount!!].text)
        assertEquals("MERCADONA VALENCIA", TaughtNotice.guessMerchant(title, text, words, amount)!!.let { r -> r.joinToString(" ") { words[it].text } })
        assertFalse(TaughtNotice.hasNumber("*1234:"))
        assertFalse(TaughtNotice.hasNumber("12/05."))
    }

    @Test
    fun elComercioSeMarcaTocandoLaPrimeraYLaUltimaPalabra() {
        val words = TaughtNotice.words("", "Pago de 12,50 € en EL CORTE INGLES SA hoy")
        assertEquals(5..8, TaughtNotice.between(5, 8, words, 2))
        assertEquals("En el orden que sea", 5..8, TaughtNotice.between(8, 5, words, 2))
        assertNull("No puede incluir el importe", TaughtNotice.between(5, 1, words, 2))
        val two = TaughtNotice.words("Tu banco", "ZARA 12,50 €")
        assertNull("Ni pasar de una línea a otra", TaughtNotice.between(1, 2, two, 3))
    }

    /** Todo lo que ya se sabe leer se puede enseñar también: con el comercio mal leído, por ejemplo. */
    @Test
    fun losAvisosDeSiempreTambienSePuedenEnsenar() {
        for ((title, text, amount, merchant) in listOf(
            listOf("Mercadona", "12,50 € con Visa •••• 1234", "12,50", "Mercadona"),
            listOf("Santander", "Pago de 5,00€ en CAFETERIA SOL con tu tarjeta.", "5,00", "CAFETERIA SOL"),
            listOf("BBVA", "Has pagado 8,40 € en LIDL. Saldo: 1.200,00 €", "8,40", "LIDL"),
            listOf("Revolut", "🛒 Pagaste 8,40 € en Lidl\nGasto de hoy: 20 €", "8,40", "Lidl"),
        )) {
            val t = teach(title, text, amount, merchant)
            t.check(title, text, parseAmountToCents(amount), merchant)
        }
    }
}
