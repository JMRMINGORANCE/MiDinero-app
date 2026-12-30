package com.midinero.control.domain

import com.midinero.control.data.Category
import com.midinero.control.data.Debt
import com.midinero.control.data.Expense
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BizumTest {
    private fun read(text: String, title: String = "Banco") = Bizum.received(title, text)

    @Test
    fun leeLosAvisosDeCadaBanco() {
        // La de Cajamar y la de CaixaBank son literales de sus webs; las demás, variantes de las mismas partes
        assertEquals(ReceivedBizum(1_000, "Manuel A.E.", "Cena"), read("Has recibido un Bizum de 10.00 EUR de Manuel A.E. Concepto: Cena. Tu dinero ya está en tu cuenta.", "Grupo Cajamar"))
        assertEquals(ReceivedBizum(1_000, "Pablo", "", bizum = false), read("Pablo te ha enviado 10 euros", "CaixaBankNow"))
        assertEquals(ReceivedBizum(2_500, "Ana Garcia", "Cena del viernes"), read("Has recibido un Bizum de 25,00€ de ANA GARCIA LOPEZ con concepto Cena del viernes"))
        assertEquals(ReceivedBizum(2_500, "Ana G.", "CENA"), read("Has recibido un Bizum de ANA G. L. de 25,00 EUR. Concepto: CENA", "Santander"))
        assertEquals(ReceivedBizum(2_500, "Ana Garcia", ""), read("ANA GARCIA te ha enviado un Bizum de 25,00 €"))
        assertEquals(ReceivedBizum(2_500, "Ana", ""), read("¡Te ha llegado un Bizum! Ana te ha enviado 25 €", "imagin"))
        assertEquals(ReceivedBizum(2_500, "Ana García", "regalo"), read("25,00 € de Ana García. Concepto: «regalo»", "Bizum recibido"))
        assertEquals(ReceivedBizum(123_456, "Ana", ""), read("Has recibido 1.234,56 € por Bizum de Ana"))
        assertEquals(ReceivedBizum(2_500, "Maria del Carmen", ""), read("Has recibido un Bizum de 25,00 € de MARIA DEL CARMEN RUIZ"))
        assertEquals(ReceivedBizum(2_500, "", ""), read("Has recibido un Bizum de 25,00 €"))
        assertEquals(ReceivedBizum(2_500, "", ""), read("Has recibido un Bizum de 25,00 € del 600123123"))
        assertEquals(ReceivedBizum(2_500, "Ana", "dinner"), read("You've received a Bizum of €25.00 from Ana. Message: dinner"))
        assertEquals(ReceivedBizum(2_500, "Ana García", "", bizum = false), read("Te ha enviado 25 €", "Ana García"))
        assertEquals(ReceivedBizum(2_500, "Ana", ""), Bizum.received("Bizum Pay", "Has recibido 25 € de Ana", fromBizumApp = true))
    }

    @Test
    fun noConfundeLosQueEnviasTuNiLosQueTePidenNiLaPublicidad() {
        for (text in listOf(
            "Has enviado un Bizum de 25,00 € a Ana", "Bizum enviado a Ana: 25,00 €", "You've sent €25.00 to Ana with Bizum",
            "Ana te ha solicitado un Bizum de 25 €", "Has recibido una solicitud de Bizum de 25 € de Ana", "Ana te pide 25 € por Bizum", "Te han pedido 25 € por Bizum",
            "El Bizum de 25 € que te ha enviado Ana ha sido cancelado", "No se ha podido completar el Bizum de 25 € recibido de Ana",
            "Tu código para el Bizum de 25 € es 123456. ¿No te lo han enviado?", "Activa Bizum y consigue 10 € para tu primer envío recibido",
            "Has recibido 1.500,00 € de EMPRESA SL", "Has recibido una transferencia de 300 € de Ana", "Te hemos enviado tu tarjeta. Cuota: 0 €",
        )) assertNull(text, read(text))
    }

    @Test
    fun lasComprasSiguenSiendoCompras() {
        for (text in listOf("Compra de 12,50 € en MERCADONA", "Has pagado 25 € en Bar Bizum Bizum", "Pago de 9,99 € en NETFLIX")) assertNull(text, read(text))
    }

    // ---------- De qué gasto es ----------

    private val day = 24L * 3600 * 1000
    private val now = 1_798_600_000_000L
    private val food = Category(id = 1, name = "Restaurantes", emoji = "🍽️", colorHex = "#000000")
    private val shop = Category(id = 2, name = "Supermercado", emoji = "🛒", colorHex = "#000000")
    private val categories = mapOf(1L to food, 2L to shop)
    private fun expense(id: Long, merchant: String, cents: Long, daysAgo: Long, category: Long = 2, note: String = "") =
        Expense(id = id, amountCents = cents, merchant = merchant, categoryId = category, timestamp = now - daysAgo * day, note = note)
    private fun bizum(cents: Long, concept: String = "", from: String = "Ana") = PendingBizum("x", cents, from, concept, now)
    private fun best(b: PendingBizum, vararg e: Expense, refunded: Map<Long, Long> = emptyMap()) = Bizum.candidates(b, e.toList(), refunded, categories).map { it.id }

    @Test
    fun primeroElGastoMasProbable() {
        val dinner = expense(1, "Pizzería Roma", 10_000, 3, category = 1)
        val groceries = expense(2, "Mercadona", 6_480, 1)
        val gift = expense(3, "El Corte Inglés", 8_000, 10, note = "regalo de Marta")
        // Sale a partes iguales entre cuatro
        assertEquals(1L, best(bizum(2_500), dinner, groceries, gift).first())
        // Lo dice el concepto, aunque sea más antiguo
        assertEquals(3L, best(bizum(2_000, "Regalo Marta"), dinner, groceries, gift).first())
        assertEquals("la cena suele ser en un restaurante", 1L, best(bizum(3_100, "cena"), dinner, groceries, gift).first())
        // Otro amigo ya ha pagado su parte de esa misma cena
        assertEquals(1L, best(bizum(3_000), dinner, groceries, gift, refunded = mapOf(1L to 3_000)).first())
        // A igualdad, lo más reciente
        assertEquals(listOf(2L, 5L), best(bizum(1_111), expense(5, "Lidl", 5_000, 2), groceries))
    }

    @Test
    fun soloLosQueAunTienenAlgoPorDevolver() {
        val dinner = expense(1, "Pizzería Roma", 10_000, 3, category = 1)
        assertEquals(emptyList<Long>(), best(bizum(2_500), dinner, refunded = mapOf(1L to 8_000)))
        assertEquals(listOf(1L), best(bizum(2_500), dinner, refunded = mapOf(1L to 7_500)))
        assertEquals("más caro que el gasto", emptyList<Long>(), best(bizum(12_000), dinner))
        assertEquals("de hace meses", emptyList<Long>(), best(bizum(2_500), expense(1, "Pizzería Roma", 10_000, 61, category = 1)))
        assertEquals("un ingreso no es", emptyList<Long>(), best(bizum(2_500), dinner.copy(isIncome = true)))
    }

    @Test
    fun siTeDebiaDineroEsLoPrimeroQueSeOfrece() {
        val debts = listOf(Debt(person = "Ana", amountCents = 2_500, note = "Cena"), Debt(person = "Luis", amountCents = -900))
        assertEquals(2_500L, Bizum.debtor(bizum(2_500, from = "ANA Garcia"), debts)?.balanceCents)
        assertNull("a Luis le debes tú", Bizum.debtor(bizum(900, from = "Luis"), debts))
        assertNull(Bizum.debtor(bizum(2_500, from = ""), debts))
    }

    @Test
    fun laNotaDiceDeQuienYCuando() {
        val d = LocalDate.of(2027, 1, 2)
        assertEquals("Bizum de Ana (${d.shortLabel()})", Bizum.note("Ana", d, bizum = true))
        assertEquals("Devuelto por Ana (${d.shortLabel()})", Bizum.note("Ana", d, bizum = false))
        assertEquals("Bizum (${d.shortLabel()})", Bizum.note("", d, bizum = true))
        assertEquals(listOf("Bizum", "Devuelto", "Devolución"), listOf(Bizum.note("Ana", d, true), Bizum.note("Ana", d, false), "Devolución de la compra del 3 ene").map(Bizum::label))
        assertEquals(listOf("Ana Garcia", "Ana", ""), listOf("BIZUM RECIBIDO DE ANA GARCIA", "Ana", "Bizum recibido").map(Bizum::personIn))
    }
}
