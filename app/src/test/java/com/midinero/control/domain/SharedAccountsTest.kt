package com.midinero.control.domain

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedAccountsTest {
    private val day = LocalDate.of(2026, 12, 10)
    private fun at(d: LocalDate) = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private fun paid(cents: Long, by: String, forWhom: String? = null, on: LocalDate = day) = SharedExpense(cents, at(on), by, forWhom)
    private fun half(from: LocalDate = day.minusDays(30)) = SplitTerms(from.toEpochDay(), mapOf("ana" to 1, "luis" to 1))

    private fun books(expenses: List<SharedExpense>, terms: List<SplitTerms> = listOf(half()), settlements: List<Settlement> = emptyList(), on: Boolean = true) =
        SharedAccounts.books(SplitRules(on, terms), expenses, settlements)

    @Test
    fun aMedias() {
        val b = books(listOf(paid(24_406, "luis"), paid(8_840, "ana")))
        assertEquals(listOf(Owed("ana", "luis", 7_783)), b.owed)
        assertEquals(7_783L, b.balance("luis"))
        assertEquals(-7_783L, b.balance("ana"))
    }

    @Test
    fun porPorcentajes() {
        val b = books(listOf(paid(10_000, "luis")), listOf(SplitTerms(0, mapOf("ana" to 40, "luis" to 60))))
        assertEquals(listOf(Owed("ana", "luis", 4_000)), b.owed)
    }

    @Test
    fun loQueEsDeUnoSoloNoSeReparte() {
        // Luis se compra algo para él: no cambia nada. Ana le paga algo a Luis: se lo debe entero
        assertTrue(books(listOf(paid(5_000, "luis", "luis"))).owed.isEmpty())
        assertEquals(listOf(Owed("luis", "ana", 3_000)), books(listOf(paid(3_000, "ana", "luis"))).owed)
    }

    @Test
    fun loDevueltoRestaDeLoRepartido() {
        // Luis paga 100 € y los amigos le devuelven 75 €: se reparten 25 €
        assertEquals(listOf(Owed("ana", "luis", 1_250)), books(listOf(paid(10_000, "luis"), paid(-7_500, "luis"))).owed)
    }

    @Test
    fun losCentimosNoSePierden() {
        assertEquals(mapOf("a" to 34L, "b" to 33L, "c" to 33L), SharedAccounts.split(100, mapOf("c" to 1, "b" to 1, "a" to 1)))
        assertEquals(mapOf("a" to -34L, "b" to -33L, "c" to -33L), SharedAccounts.split(-100, mapOf("a" to 1, "b" to 1, "c" to 1)))
        assertEquals(mapOf("a" to 101L), SharedAccounts.split(101, mapOf("a" to 100, "b" to 0)))
    }

    @Test
    fun alSaldarQuedanEnPaz() {
        val expenses = listOf(paid(24_406, "luis"), paid(8_840, "ana"))
        fun after(cents: Long) = books(expenses, settlements = listOf(Settlement("1", "ana", "luis", cents, at(day.plusDays(1))))).owed
        assertTrue(after(7_783).isEmpty())
        assertEquals(listOf(Owed("ana", "luis", 2_783)), after(5_000))
        assertEquals(listOf(Owed("luis", "ana", 217)), after(8_000))
    }

    @Test
    fun loDeAntesNoCuentaYCadaGastoVaConLoAcordadoEseDia() {
        val terms = listOf(half(day), SplitTerms(day.plusDays(10).toEpochDay(), mapOf("ana" to 25, "luis" to 75)))
        val b = books(
            listOf(paid(9_999, "luis", on = day.minusDays(1)), paid(1_000, "luis", on = day), paid(1_000, "luis", on = day.plusDays(9)), paid(1_000, "luis", on = day.plusDays(10))),
            terms, listOf(Settlement("viejo", "ana", "luis", 5_000, at(day.minusDays(3)))),
        )
        assertEquals(listOf(Owed("ana", "luis", 500 + 500 + 250)), b.owed)
    }

    @Test
    fun unGastoQueLlegaTardeTambienCuenta() {
        val settled = listOf(Settlement("1", "ana", "luis", 1_000, at(day.plusDays(5))))
        assertTrue(books(listOf(paid(2_000, "luis")), settlements = settled).owed.isEmpty())
        // El móvil de Ana estaba sin conexión: lo que pagó antes de saldar aparece después
        assertEquals(listOf(Owed("luis", "ana", 300)), books(listOf(paid(2_000, "luis"), paid(600, "ana")), settlements = settled).owed)
    }

    @Test
    fun entreVariosLosMenosPagosPosibles() {
        val all = SplitTerms(0, listOf("a", "b", "c", "d").associateWith { 1 })
        // Cena 80 (a), hotel 120 (b): a cada uno le tocan 50
        val b = books(listOf(paid(8_000, "a"), paid(12_000, "b")), listOf(all))
        assertEquals(listOf(Owed("c", "b", 5_000), Owed("d", "b", 2_000), Owed("d", "a", 3_000)), b.owed)
    }

    @Test
    fun quienPagaSinEstarEnElRepartoLoRecuperaEntero() =
        assertEquals(listOf(Owed("ana", "eva", 500), Owed("luis", "eva", 500)), books(listOf(paid(1_000, "eva"))).owed)

    @Test
    fun apagadasNoDicenNada() {
        assertTrue(books(listOf(paid(1_000, "ana")), on = false).owed.isEmpty())
        assertTrue(books(listOf(paid(1_000, "ana")), terms = emptyList()).owed.isEmpty())
    }

    @Test
    fun conCualquierCosaCuadraYSeQuedaEnPaz() {
        val people = listOf("a", "b", "c", "d", "e")
        repeat(300) { seed ->
            val r = Random(seed)
            val group = people.take(r.nextInt(2, 6))
            val terms = List(r.nextInt(1, 4)) { i -> SplitTerms(day.plusDays(i * 7L).toEpochDay(), group.associateWith { r.nextInt(1, 60) }) }
            val expenses = List(r.nextInt(0, 40)) { paid(r.nextLong(-3_000, 20_000), group.random(r), group.random(r).takeIf { r.nextInt(5) == 0 }, day.plusDays(r.nextLong(0, 30))) }
            val b = books(expenses, terms)
            assertEquals("semilla $seed", 0L, b.accounts.sumOf { it.balance })
            assertTrue(b.owed.size < group.size && b.owed.all { it.cents > 0 && it.from != it.to })
            val done = b.owed.mapIndexed { i, o -> Settlement("$i", o.from, o.to, o.cents, at(day.plusDays(40))) }
            assertTrue("semilla $seed", books(expenses, terms, done).accounts.all { it.balance == 0L })
        }
    }

    @Test
    fun losPorcentajes() {
        assertEquals(50, half().percent("ana"))
        assertEquals(33, SplitTerms(0, mapOf("a" to 1, "b" to 1, "c" to 1)).percent("a"))
        assertTrue(half().equal)
        assertEquals(0, half().percent("eva"))
    }
}
