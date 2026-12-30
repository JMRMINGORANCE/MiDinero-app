package com.midinero.control.data

import android.Manifest
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.midinero.control.MiDineroApp
import com.midinero.control.TestApp
import com.midinero.control.domain.ImportedRow
import com.midinero.control.domain.PendingBizum
import com.midinero.control.domain.dateOf
import com.midinero.control.domain.formatCents
import com.midinero.control.domain.monthOf
import com.midinero.control.domain.zone
import com.midinero.control.service.BizumActionReceiver
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Lo que te devuelven los amigos de un gasto que pagaste tú. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class BizumRepositoryTest {
    private val app = ApplicationProvider.getApplicationContext<MiDineroApp>()
    private val repo get() = app.repository
    private val notices get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private var food = 0L

    @Before
    fun setUp() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        repo.ensureDefaults()
        food = repo.categoryIdByName(DefaultCategories.RESTAURANTES)!!
    }

    private fun at(daysAgo: Long, hour: Int = 14) = LocalDate.now().minusDays(daysAgo).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private suspend fun dinner(cents: Long = 10_000, daysAgo: Long = 40, merchant: String = "Pizzería Roma"): Expense =
        Expense(amountCents = cents, merchant = merchant, categoryId = food, timestamp = at(daysAgo)).let { it.copy(id = repo.addExpense(it)) }
    private fun bizum(cents: Long = 2_500, from: String = "Ana", id: String = "b-$from", time: Long = at(0, 10), app: String = "banco") = PendingBizum(id, cents, from, "", time, apps = setOf(app))
    private suspend fun all() = repo.exportBackup().expenses
    private suspend fun spentIn(e: Expense) = repo.monthTotals(monthOf(e.timestamp)).first

    @Test
    fun elBizumRestaDelMesDelGastoYNoDelMesEnQueLlega() = runBlocking {
        val dinner = dinner()
        assertEquals(10_000L, spentIn(dinner))
        for (friend in listOf("Ana", "Luis", "Marta")) {
            assertTrue(repo.addReceivedBizum(bizum(from = friend)))
            assertNotNull(repo.assignBizum(app.prefs.pendingBizums.single(), dinner))
            assertEquals(emptyList<PendingBizum>(), app.prefs.pendingBizums)
        }
        assertEquals("la cena me ha costado mi parte", 2_500L, spentIn(dinner))
        assertEquals(mapOf(dinner.id to 7_500L), repo.refunded.first())
        assertEquals("este mes no cambia", 0L to 0L, repo.monthTotals(monthOf(at(0))))
        val back = repo.observeRefundsOf(dinner.id).first()
        assertEquals(listOf("Ana", "Luis", "Marta"), back.map { it.note.removePrefix("Bizum de ").substringBefore(" (") })
        assertTrue(back.all { it.isRefund && it.categoryId == food && it.merchant == "Pizzería Roma" && dateOf(it.timestamp) == dateOf(dinner.timestamp) })
    }

    @Test
    fun nuncaSeDevuelveMasDeLoQueCosto() = runBlocking {
        val dinner = dinner(3_000)
        assertEquals(-2_500L, repo.payBack(dinner, 2_500, "Ana")!!.amountCents)
        assertEquals("solo quedaban 5 €", -500L, repo.payBack(dinner, 2_500, "Luis")!!.amountCents)
        assertNull(repo.payBack(dinner, 2_500, "Marta"))
        assertEquals(0L, spentIn(dinner))
    }

    @Test
    fun alBorrarElGastoSeVaLoDevueltoYDeshacerLoTraeTodo() = runBlocking {
        val dinner = dinner()
        repo.payBack(dinner, 2_500, "Ana"); repo.payBack(dinner, 2_500, "Luis")
        val before = all().toSet()
        val deleted = repo.deleteExpense(dinner)
        assertEquals(3, deleted.size)
        assertEquals(emptyList<Expense>(), all())
        deleted.forEach { repo.restoreExpense(it) }
        assertEquals(before, all().toSet())
        // Borrar solo lo devuelto deja el gasto como estaba
        repo.deleteExpense(all().first { it.isRefund })
        assertEquals(7_500L, spentIn(dinner))
    }

    @Test
    fun loDevueltoSigueAlGastoSiCambia() = runBlocking {
        val dinner = dinner()
        repo.payBack(dinner, 2_500, "Ana")
        val shop = repo.addRefund(dinner, 1_000)
        val leisure = repo.categoryIdByName(DefaultCategories.OCIO)
        val moved = dinner.copy(categoryId = leisure, merchant = "Trattoria", timestamp = at(41))
        repo.updateExpense(dinner, moved, learnMerchant = false)
        val back = repo.observeRefundsOf(dinner.id).first()
        assertTrue(back.all { it.categoryId == leisure && it.merchant == "Trattoria" })
        assertEquals("la del amigo va en la fecha del gasto; la de la tienda, en la suya", setOf(dateOf(at(41)), dateOf(shop.timestamp)), back.map { dateOf(it.timestamp) }.toSet())
        repo.setCategory(listOf(dinner.id), food)
        assertTrue(repo.observeRefundsOf(dinner.id).first().all { it.categoryId == food })
        // Si en realidad era un ingreso, lo devuelto deja de ser suyo
        repo.updateExpense(moved, moved.copy(isIncome = true), learnMerchant = false)
        assertEquals(emptyMap<Long, Long>(), repo.refunded.first())
    }

    @Test
    fun unIngresoYaApuntadoSePuedeRestarDeSuGasto() = runBlocking {
        val dinner = dinner()
        val income = Expense(amountCents = 2_500, merchant = "BIZUM DE ANA GARCIA", timestamp = at(0), isIncome = true, source = ExpenseSource.IMPORTED, rawText = "BIZUM DE ANA GARCIA")
            .let { it.copy(id = repo.addExpense(it)) }
        val refund = repo.payBackWithIncome(income, dinner)!!
        assertEquals(7_500L to 0L, spentIn(dinner) to repo.monthTotals(monthOf(at(0))).second)
        assertTrue(refund.note, refund.note.startsWith("Bizum de Ana Garcia"))
        assertEquals("si se importa otra vez el fichero, sabe que ya está", "BIZUM DE ANA GARCIA", all().single { it.isRefund }.rawText)
        repo.undoPayBack(refund, income)
        assertEquals(10_000L, spentIn(dinner))
        assertEquals(income, all().single { it.isIncome })
    }

    @Test
    fun elAvisoOfreceLosGastosMasProbables() = runBlocking {
        val dinner = dinner(daysAgo = 2)
        dinner(6_480, daysAgo = 1, merchant = "Mercadona")
        repo.addReceivedBizum(bizum())
        val n = notices.allNotifications.single()
        assertEquals("Bizum de Ana: ${formatCents(2_500)}", n.extras.getCharSequence("android.title").toString())
        assertEquals("Pizzería Roma · ${formatCents(10_000)}", n.actions.first().title)
        assertEquals("Es un ingreso", n.actions.last().title)
        val done = BizumActionReceiver().handle(app, BizumActionReceiver.ACTION_ASSIGN, "b-Ana", dinner.id)
        assertEquals("Pizzería Roma: te ha costado ${formatCents(7_500)}", done)
        assertNull("ya está resuelto", BizumActionReceiver().handle(app, BizumActionReceiver.ACTION_ASSIGN, "b-Ana", dinner.id))
        assertEquals(1, all().count { it.isRefund })
    }

    @Test
    fun siTeDebiaDineroElBizumLoSalda() = runBlocking {
        repo.saveDebt(Debt(person = "Ana", amountCents = 2_500, note = "Cena"))
        repo.addReceivedBizum(bizum())
        assertEquals(listOf("Saldar"), notices.allNotifications.single().actions.map { it.title.toString() })
        assertEquals("Ana ya no te debe nada", BizumActionReceiver().handle(app, BizumActionReceiver.ACTION_SETTLE, "b-Ana", -1))
        assertTrue(repo.debts.first().all { it.settledAt != null })
        // Si paga solo una parte, sigue debiendo el resto
        repo.saveDebt(Debt(person = "Luis", amountCents = 4_000))
        repo.addReceivedBizum(bizum(from = "Luis", time = at(0, 12)))
        BizumActionReceiver().handle(app, BizumActionReceiver.ACTION_SETTLE, "b-Luis", -1)
        assertEquals(1_500L, com.midinero.control.domain.Split.balances(repo.debts.first()).single().balanceCents)
    }

    @Test
    fun elMismoBizumSoloCuentaUnaVez() = runBlocking {
        assertTrue(repo.addReceivedBizum(bizum()))
        assertFalse("el mismo aviso", repo.addReceivedBizum(bizum()))
        assertFalse("por la app de Bizum", repo.addReceivedBizum(bizum(id = "otro", from = "", time = at(0, 10) + 20_000, app = "bizum")))
        repo.logBizumAsIncome(app.prefs.pendingBizums.single())
        assertFalse("ya resuelto", repo.addReceivedBizum(bizum()))
        val income = all().single()
        assertEquals(Triple(true, 2_500L, "Bizum de Ana"), Triple(income.isIncome, income.amountCents, income.merchant))
        assertEquals(DefaultCategories.OTROS_INGRESOS, repo.categories.first().first { it.id == income.categoryId }.name)
    }

    @Test
    fun compartirUnGastoYaDevueltoEnParteReparteSoloLoQueQueda() = runBlocking {
        val dinner = dinner()
        repo.payBack(dinner, 2_500, "Ana")
        repo.shareExpense(dinner, listOf("Luis", "Marta"))
        assertEquals("75 € entre tres", 2_500L, spentIn(dinner))
        assertEquals(listOf(2_500L, 2_500L), repo.debts.first().map { it.amountCents })
    }

    @Test
    fun alBorrarLosDatosDeEjemploSeVaTambienLoQueSeRestoDeEllos() = runBlocking {
        val mine = dinner()
        val sample = Expense(amountCents = 5_000, merchant = "Ejemplo", timestamp = at(3), rawText = DEMO_MARKER).let { it.copy(id = repo.addExpense(it)) }
        repo.payBack(mine, 1_000, "Ana"); repo.payBack(sample, 1_000, "Luis")
        repo.clearDemo()
        assertEquals(setOf(10_000L, -1_000L), all().map { it.amountCents }.toSet())
    }

    @Test
    fun seRestaDelGastoComoEstaAhora() = runBlocking {
        val dinner = dinner()
        repo.updateExpense(dinner, dinner.copy(amountCents = 2_000, merchant = "Trattoria"), learnMerchant = false)
        assertEquals(-2_000L to "Trattoria", repo.payBack(dinner, 2_500, "Ana")!!.let { it.amountCents to it.merchant })
        repo.deleteExpense(all().first { !it.isRefund })
        assertNull("ya no existe", repo.payBack(dinner, 2_500, "Luis"))
    }

    @Test
    fun elMayorGastoDelMesEsLoQueTeHaCostado() = runBlocking {
        val dinner = dinner(daysAgo = 0)
        val shoes = dinner(6_000, daysAgo = 0, merchant = "Zapatería")
        repeat(3) { repo.payBack(dinner, 2_500, "Amigo $it") }
        val stats = com.midinero.control.domain.Stats.compute(monthOf(at(0)), all())
        assertEquals(shoes.id to 6_000L, stats.biggest!!.id to stats.biggest!!.amountCents)
        assertEquals("lo devuelto no es otro gasto", 2, stats.count)
        assertEquals(8_500L, stats.totalCents)
    }

    /** Tras una cena, todos mandan lo mismo casi a la vez: cada uno es uno, aunque la app de Bizum también los cuente. */
    @Test
    fun variosAmigosQueMandanLoMismoALaVezSonVarios() = runBlocking {
        fun names() = app.prefs.pendingBizums.map { it.from }.sorted()
        val minute = at(0, 10)
        listOf("Ana", "Luis", "Marta").forEachIndexed { i, n -> assertTrue(n, repo.addReceivedBizum(bizum(from = n, time = minute + i * 5_000))) }
        assertEquals(listOf("Ana", "Luis", "Marta"), names())
        // Otras dos apps los cuentan después: una con el nombre como lo escribe el banco y otra sin decir quién es
        for ((other, senders) in listOf("bizum" to listOf("Ana Garcia", "Luis", "MARTA"), "reloj" to listOf("", "", "")))
            senders.forEachIndexed { i, n -> assertFalse("$other $n", repo.addReceivedBizum(bizum(from = n, id = "$other$i", time = minute + 20_000 + i, app = other))) }
        assertEquals(listOf("Ana", "Luis", "Marta"), names())

        // Al revés: primero la que no dice quién es, y luego el banco le pone nombre a cada uno
        app.prefs.pendingBizums = emptyList()
        repeat(2) { repo.addReceivedBizum(bizum(from = "", id = "x$it", time = minute + 60_000 * 60 + it, app = "bizum")) }
        for (n in listOf("Eva", "Juan")) assertFalse(n, repo.addReceivedBizum(bizum(from = n, time = minute + 60_000 * 60 + 9_000)))
        assertEquals(listOf("Eva", "Juan"), names())
        assertEquals("cada uno, su aviso con su nombre", 2, notices.allNotifications.count { it.extras.getCharSequence("android.title").toString().let { t -> "Eva" in t || "Juan" in t } })
        // Un banco que nunca dice el nombre: también son dos
        app.prefs.pendingBizums = emptyList()
        repeat(2) { assertTrue(repo.addReceivedBizum(bizum(from = "", id = "y$it", time = minute + 60_000 * 180 + it * 1_000))) }
        assertEquals(2, app.prefs.pendingBizums.size)
    }

    @Test
    fun siYaSeDijoDeQueEraNoSeVuelveAPreguntar() = runBlocking {
        val dinner = dinner(daysAgo = 1)
        repo.addReceivedBizum(bizum())
        repo.assignBizum(app.prefs.pendingBizums.single(), dinner)
        assertFalse("lo cuenta la app de Bizum un momento después", repo.addReceivedBizum(bizum(id = "app", from = "Ana Garcia", time = at(0, 10) + 30_000, app = "bizum")))
        assertTrue("pero el de Luis es otro", repo.addReceivedBizum(bizum(from = "Luis", time = at(0, 10) + 30_000)))
    }

    @Test
    fun laCopiaDeSeguridadRecuerdaDeQueGastoEs() = runBlocking {
        val dinner = dinner()
        repo.payBack(dinner, 2_500, "Ana")
        val copy = Backup.fromJson(Backup.toJson(repo.exportBackup()))
        repo.deleteAllData()
        repo.restoreBackup(copy)
        assertEquals(mapOf(dinner.id to 2_500L), repo.refunded.first())
    }

    /** El fichero del banco trae cada Bizum como un ingreso: si ya se restó de su gasto, no se cuenta otra vez. */
    @Test
    fun alImportarElFicheroDelBancoNoSeRepitenLosBizumsYaRestados() = runBlocking {
        val dinner = dinner()
        repo.payBack(dinner, 2_500, "Ana", at(0)); repo.payBack(dinner, 2_500, "Luis", at(0))
        repo.addReceivedBizum(bizum(1_250, "Marta"))
        fun row(cents: Long, text: String) = ImportedRow(LocalDate.now(), text, cents)
        val file = listOf(
            row(2_500, "BIZUM DE ANA GARCIA LOPEZ"), row(2_500, "BIZUM DE LUIS PEREZ"), row(2_500, "BIZUM DE SARA RUIZ"),
            row(1_250, "TRANSF. BIZUM MARTA"), row(2_500, "TRANSFERENCIA DE EMPRESA SL"),
        )
        val result = repo.importRows(file, includeIncome = true)
        assertEquals("dos restados y uno que espera", 3, result.duplicates)
        assertEquals(listOf("BIZUM DE SARA RUIZ", "TRANSFERENCIA DE EMPRESA SL"), all().filter { it.isIncome }.map { it.rawText })
        // Un ingreso importado que luego se resta de su gasto tampoco vuelve al importar el mismo fichero
        val company = all().first { it.rawText == "TRANSFERENCIA DE EMPRESA SL" }
        assertNotNull(repo.payBackWithIncome(company, dinner))
        assertEquals(0, repo.importRows(file, includeIncome = true).added)
    }

    @Test
    fun alPasarElGastoAOtroPerfilLoDevueltoVaConEl() = runBlocking {
        val target = Profiles.create(app, "Casa", "👫")
        val dinner = dinner()
        repo.payBack(dinner, 2_500, "Ana")
        repo.moveToProfile(dinner, target)
        assertEquals(emptyList<Expense>(), all())
        val there = AllProfilesBackup.withProfile(app, target.id) { it.exportBackup() }.expenses
        assertEquals(there.single { !it.isRefund }.id, there.single { it.isRefund }.refundOf)
    }
}
