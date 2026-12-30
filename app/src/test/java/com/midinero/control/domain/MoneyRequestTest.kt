package com.midinero.control.domain

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyRequestTest {

    @After
    fun tearDown() { amountsHidden = { false }; Lang.english = false }

    private fun money(cents: Long) = plainCents(cents)

    @Test
    fun conUnaSolaCosaVaEnUnaFrase() {
        val text = MoneyRequest.of("Ana", listOf(RequestItem("Cena del sábado", 2_550)), 2_550)
        assertEquals("Hola, Ana: son ${money(2_550)} de «Cena del sábado». ¿Me haces un Bizum?", text)
    }

    @Test
    fun conVariasVaLaListaYElTotal() {
        val text = MoneyRequest.of("Ana", listOf(RequestItem("Cena", 2_550), RequestItem("Cine", 900), RequestItem("Taxi que pagó ella", -1_000)), 2_450)
        assertEquals(
            "Hola, Ana, te paso lo que tenemos pendiente:\n• Cena: ${money(2_550)}\n• Cine: ${money(900)}\n• Taxi que pagó ella: ${money(-1_000)}\nEn total, ${money(2_450)}. ¿Me haces un Bizum?",
            text,
        )
    }

    /** Una lista a medias confundiría: si a algo le falta el nombre, o son muchas, se pide el total. */
    @Test
    fun siAAlgoLeFaltaElNombreOSonMuchasSePideElTotal() {
        val one = "Hola, Ana: tenemos pendientes ${money(3_000)}. ¿Me haces un Bizum?"
        assertEquals(one, MoneyRequest.of("Ana", listOf(RequestItem("Cena", 2_000), RequestItem(" ", 1_000)), 3_000))
        assertEquals(one, MoneyRequest.of("Ana", List(30) { RequestItem("Café $it", 100) }, 3_000))
    }

    /** Es para mandarlo a otra persona: con los importes ocultos en la app, tiene que llevar el de verdad. */
    @Test
    fun llevaElImporteAunqueEstenOcultos() {
        val before = MoneyRequest.ofProfile("Ana", "Casa", 7_783)
        amountsHidden = { true }
        assertEquals(before, MoneyRequest.ofProfile("Ana", "Casa", 7_783))
        assertTrue("77,83" in before)
    }

    @Test
    fun elBizumSoloSeNombraEnEspanol() {
        Lang.english = true
        val text = MoneyRequest.of("Ana", listOf(RequestItem("Dinner", 2_550)), 2_550)
        assertTrue(text, text.startsWith("Hi Ana, it's ") && "“Dinner”" in text)
        assertFalse("Bizum" in text)
    }
}
