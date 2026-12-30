package com.midinero.control.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cómo escriben sus avisos los bancos y neobancos españoles. Ninguno publica sus textos: son las formas habituales, para que
 * el lector entienda el mismo pago dicho de muchas maneras y no apunte lo que no es un pago.
 */
class BankNoticesTest {

    @Test
    fun entiendeElMismoPagoDichoDeMuchasManeras() {
        for ((title, text) in listOf(
            "Pago con tarjeta" to "Has realizado una compra de 12,50€ en MERCADONA, con tu tarjeta ****1234.",
            "Compra con tarjeta" to "Has pagado 12,50 € en MERCADONA con tu tarjeta •1234",
            "BBVA" to "Compra de 12,50€ en MERCADONA, con la tarjeta *1234",
            "CaixaBankNow" to "Compra por 12,50 EUR en MERCADONA. Tarjeta acabada en 1234. 14:05",
            "BancSabadell" to "Pago con tarjeta acabada en 1234 de 12,50 EUR en MERCADONA, fecha 12/05",
            "Bankinter" to "Compra tarjeta 1234: 12,50 EUR. MERCADONA",
            "Bankinter" to "Compra con tarjeta 1234 en MERCADONA por importe de 12,50 EUR",
            "ING" to "¡Pago realizado! Has pagado 12,50 € en MERCADONA con tu tarjeta",
            "imagin" to "Has pagado 12,50 € en MERCADONA 🛒",
            "Unicaja" to "Compra con tarjeta *1234 por 12,50 EUR en MERCADONA",
            "Kutxabank" to "Operacion con tarjeta ***1234 por 12,50 EUR en MERCADONA el 12/05/2026 14:05",
            "Ibercaja" to "Compra 12,50 EUR MERCADONA. Tarjeta 1234",
            "ABANCA" to "compra de 12,50€ en MERCADONA (tarjeta 1234)",
            "Grupo Cajamar" to "Compra en MERCADONA por 12,50 €",
            "Grupo Cajamar" to "Compra en MERCADONA de 12,50 € con tu tarjeta 1234",
            "MyInvestor" to "Compra realizada: MERCADONA 12,50 €",
            "Trade Republic" to "Has pagado 12,50 € en MERCADONA",
            "MERCADONA" to "-12,50 €",
            "N26" to "Pagaste 12,50 € en MERCADONA",
            "MERCADONA" to "🛒 12,50 € pagados con tu tarjeta. Saldo: 1.234,00 €",
            "Openbank" to "Compra con tarjeta 12,50 EUR en MERCADONA",
            "WiZink" to "Compra de 12,50€ en MERCADONA con tu tarjeta WiZink terminada en 1234 el 12/05 a las 14:05",
            "PayPal" to "Has pagado 12,50 € EUR a MERCADONA",
            "PayPal" to "Has enviado un pago de 12,50 € EUR a MERCADONA.",
            "Klarna" to "Tu compra de 12,50 € en MERCADONA está confirmada",
            "Klarna" to "Tu compra en MERCADONA de 12,50 € está confirmada",
            "Santander" to "Recibo de MERCADONA de 12,50 € cargado en tu cuenta",
            "Santander" to "Se ha cargado un recibo de MERCADONA por importe de 12,50 EUR en tu cuenta",
            "BBVA" to "Hemos cargado en tu cuenta un recibo de 12,50 € de MERCADONA",
            "Cargo en cuenta" to "MERCADONA: 12,50 €",
            "Tarjeta El Corte Inglés" to "Compra de 12,50€ realizada en MERCADONA",
            "American Express" to "Cargo de 12,50 € en MERCADONA con tu Tarjeta terminada en 1234",
            "Amex" to "Se ha realizado un cargo de €12.50 en MERCADONA",
            "Waylet" to "¡Listo! Has pagado 12,50 € en MERCADONA",
            "Wise" to "You spent 12.50 EUR at MERCADONA",
            "bunq" to "You paid €12.50 to MERCADONA",
            "Bizum" to "Has enviado un Bizum de 12,50 € a MERCADONA",
            "CaixaBankNow" to "Bizum enviado a MERCADONA por 12,50 €",
        )) {
            val p = PaymentParser.parse(title, text)
            assertEquals("$title: $text", 1_250L to "MERCADONA", p?.amountCents to p?.merchant)
        }
    }

    @Test
    fun noApuntaLoQueNoEsUnPago() {
        for ((title, text) in listOf(
            // Aún no ha pasado, o te lo están pidiendo
            "CaixaBankNow" to "Autoriza la compra de 45,90 € en AMAZON",
            "BBVA" to "Compra pendiente de autorizar: 45,90 € en AMAZON",
            "ING" to "¿Quieres autorizar esta compra? 45,90 € en AMAZON",
            "Openbank" to "Confirma tu compra de 45,90 € en AMAZON",
            "Santander" to "Mañana se cargará el recibo de ENDESA de 45,20 €",
            "BBVA" to "Próximo recibo: ENDESA 45,20 €",
            "Klarna" to "Tienes un pago pendiente de 25,00 € en Zara",
            "Klarna" to "Tu pago de 25,00 € vence mañana",
            "Bizum" to "Ana te ha solicitado 25,00 € por Bizum",
            "Santander" to "Has recibido una solicitud de Bizum de 25,00 € de Ana",
            // Tu dinero, de un sitio a otro
            "imagin" to "Has traspasado 50,00 € a tu hucha",
            "Revolut" to "Has añadido 50,00 € a tu hucha Vacaciones",
            "ING" to "Tu nómina de 1.850,00 € ya está aquí",
            "ING" to "Te han ingresado 300,00 €",
            "Trade Republic" to "Has recibido 1,25 € de intereses",
            "Trade Republic" to "Tu saveback de 3,40 € se ha invertido",
            "MyInvestor" to "Tu aportación de 100,00 € al fondo se ha ejecutado",
        ) + codes + ads) assertNull("$title: $text", PaymentParser.parse(title, text))
    }

    private val codes = listOf(
        "Sabadell" to "Código 123456 para confirmar tu compra de 45,90 € en AMAZON",
        "Unicaja" to "Tu clave es 123456. Compra de 45,90 EUR en AMAZON",
        "Kutxabank" to "123456 es tu código para la compra de 45,90 € en AMAZON",
        "BBVA" to "Usa la clave 12345678 para autorizar 45,90 € en AMAZON. No la compartas",
        "N26" to "Your code is 123456 to confirm €45.90 at AMAZON",
    )

    private val ads = listOf(
        "BBVA" to "Tienes un préstamo preconcedido de hasta 15.000 €",
        "Santander" to "Tienes 15.000 € preconcedidos para lo que necesites",
        "Carrefour PASS" to "Tienes 5,00 € de descuento en tu próxima compra",
        "BBVA" to "Fracciona tu compra de 300,00 € en El Corte Inglés",
        "CaixaBankNow" to "Aplaza la compra de 300,00 € en El Corte Inglés en 3 meses",
    )

    @Test
    fun unPagoSigueSiendoUnPagoAunqueHableDeOtrasCosas() {
        for (text in listOf(
            "Has pagado 45,00 € en REPSOL con 2,30 € de descuento", "Compra de 45,00 € en REPSOL. Hemos guardado 0,50 € en tu hucha",
            "Compra de 45,00 € en REPSOL. Se cargará en tu cuenta el día 5", "Compra de 45,00 € en REPSOL. Tu próximo recibo: 1 de febrero", "Pago autorizado de 45,00 € en REPSOL",
        )) assertEquals(text, 4_500L to "REPSOL", PaymentParser.parse("Mi banco", text)?.let { it.amountCents to it.merchant })
    }

    /** Las palabras que descartan un aviso no pueden llevarse por delante un pago de verdad. */
    @Test
    fun noSePierdeUnPagoPorUnaPalabra() {
        for ((title, text, merchant) in listOf(
            Triple("La Hucha", "12,50 € con Visa ••1234", "La Hucha"), Triple("POCKET COFFEE", "12,50 €", "POCKET COFFEE"), Triple("Sorteos Pepe", "12,50 € con Mastercard ••9876", "Sorteos Pepe"),
            Triple("Unicaja", "Compra de 12,50 EUR en MERCADONA. Código de autorización 123456", "MERCADONA"), Triple("Ibercaja", "Compra 12,50 EUR en MERCADONA. Cód. operación: 00123456", "MERCADONA"),
            Triple("Waylet", "Repostaje completado en REPSOL: 12,50 € con 1,00 € de descuento", "REPSOL"), Triple("Bankinter", "Cargo de 12,50 €. Consulta tu app", "Bankinter"),
            Triple("Santander", "Compra a plazos de 12,50 € en ZARA", "ZARA"), Triple("CaixaBankNow", "Transferencia enviada a Juan Pérez de 12,50 €", "Juan Pérez"),
        )) assertEquals(text, 1_250L to merchant, PaymentParser.parse(title, text)?.let { it.amountCents to it.merchant })
    }

    @Test
    fun losCodigosYLaPublicidadNoSeGuardanParaRevisar() {
        for ((title, text) in codes + ads.take(3)) assertFalse(text, PaymentParser.worthReviewing(title, text))
        // Si el banco solo avisa de la autorización, se puede apuntar a mano desde «Avisos no reconocidos»
        assertTrue(PaymentParser.worthReviewing("BBVA", "Autoriza la compra de 45,90 € en AMAZON"))
        assertTrue(PaymentParser.worthReviewing("ABANCA", "Traspaso a favor de Juan Pérez: 300,00 €"))
        assertFalse("sin importe", PaymentParser.worthReviewing("BBVA", "Tu tarjeta está lista"))
    }

    @Test
    fun elNombreDelBancoNoEsUnComercio() {
        for (bank in listOf("CaixaBankNow", "BBVA España", "Banco Sabadell", "BancSabadell", "Grupo Cajamar", "ING", "imagin", "N26", "Amex")) assertTrue(bank, PaymentApps.isAppName(bank))
        for (shop in listOf("Ingenio Bar", "Wiseman", "Plazoleta", "Mercadona", "Revolution Café", "")) assertFalse(shop, PaymentApps.isAppName(shop))
        assertEquals("Ingenio Bar", PaymentParser.parse("Ingenio Bar", "12,50 € con Visa ••1234")?.merchant)
        assertEquals("si no dice nada más, al menos el banco", "Bankinter", PaymentParser.parse("Bankinter", "Cargo de 12,50 € en tu cuenta")?.merchant)
    }

    @Test
    fun aFavorDeNoEsParteDelNombre() {
        val p = PaymentParser.parse("ABANCA", "Pago de 45,20 € a favor de IBERDROLA CLIENTES")!!
        assertEquals("IBERDROLA CLIENTES" to 4_520L, p.merchant to p.amountCents)
        assertEquals("LA FAVORITA", PaymentParser.parse("ABANCA", "Pago de 3,00 € en LA FAVORITA")!!.merchant)
    }
}
