package com.midinero.control.share

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.midinero.control.data.AppDatabase
import com.midinero.control.data.AppPrefs
import com.midinero.control.data.Category
import com.midinero.control.data.DEMO_MARKER
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseRepository
import com.midinero.control.data.ExpenseSource
import com.midinero.control.data.Profile
import com.midinero.control.data.RecurringExpense
import com.midinero.control.data.SharedAuthor
import com.midinero.control.data.SharedRow
import com.midinero.control.domain.Owed
import com.midinero.control.domain.PendingBizum
import com.midinero.control.domain.SplitRules
import com.midinero.control.domain.SplitTerms
import com.midinero.control.domain.monthOf
import java.time.LocalDate
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Dos móviles, cada uno con su base de datos, que se pasan los cambios en paquetes cifrados como los de verdad. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SharedDataTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val key = ShareKey.create()

    private inner class Phone(val id: String) {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val prefs = AppPrefs(context, "movil_$id")
        val repo = ExpenseRepository(db, context, prefs)
        val shared = SharedData(db, prefs, id)

        suspend fun send(): ByteArray {
            shared.collect()
            val out = shared.outgoing()
            return key.seal(SharePacket(id, out.map { it.record }).toBytes()).also { shared.sent(out) }
        }

        suspend fun receive(packet: ByteArray) = shared.receive(SharePacket.fromBytes(key.open(packet)).records)

        suspend fun categories() = db.categoryDao().getAll()
        suspend fun category(name: String) = categories().single { it.name == name }
        suspend fun expenses() = db.expenseDao().getAll()
        suspend fun expense(merchant: String) = expenses().single { it.merchant == merchant }
        suspend fun charges() = db.recurringDao().getAll()
        suspend fun add(merchant: String, cents: Long, category: String? = null, at: Long = NOON) =
            repo.addExpense(Expense(amountCents = cents, merchant = merchant, categoryId = category?.let { category(it).id }, timestamp = at))

        suspend fun change(e: Expense, new: Expense) = repo.updateExpense(e, new, learnMerchant = false)

        /** Todo lo compartido, sin los números internos de cada móvil. */
        suspend fun state(): List<String> {
            val names = categories().associate { it.id to it.name }
            val charges = charges().associateBy { it.id }
            val purchases = expenses().associateBy { it.id }
            val who = repo.authors.first()
            val chargeWho = repo.chargeAuthors.first()
            fun SharedAuthor?.text() = "${this?.payer ?: this?.author}→${this?.forWhom.orEmpty()}"
            val books = repo.books.first()
            return (
                categories().map { "C ${it.name} ${it.emoji} ${it.colorHex} ${it.monthlyLimitCents} ${it.isIncome} ${it.hidden} ${it.sortOrder} ${it.kind}" } +
                    charges.values.map { "R ${it.name} ${it.amountCents} ${names[it.categoryId]} ${it.nextDueEpochDay} ${it.remainingCharges} ${it.active} ${it.note} ${chargeWho[it.id].text()}" } +
                    expenses().map { "E ${it.merchant} ${it.amountCents} ${it.note} ${names[it.categoryId]} ${it.timestamp} ${it.source} ${it.isIncome} ${charges[it.recurringId]?.name} ${purchases[it.refundOf]?.merchant} ${it.paidBackAt} ${who[it.id].text()}" } +
                    "B ${books.rules} ${books.settlements.sortedBy { it.id }} ${books.owed}" +
                    "S ${prefs.monthlyBudgetCents} ${prefs.periodStartDay} ${prefs.rolloverEnabled} ${prefs.fixedDailyBudget} ${prefs.mainCurrency}"
                ).sorted()
        }
    }

    private val ana = Phone("ana")
    private val luis = Phone("luis")

    @After
    fun tearDown() { ana.db.close(); luis.db.close() }

    /** Ana comparte su perfil y Luis se une. */
    private suspend fun pair() {
        ana.repo.ensureDefaults()
        ana.shared.start(HOME)
        luis.receive(ana.send())
        luis.shared.install()
    }

    /** Se cuentan todo hasta que no queda nada que contar. */
    private suspend fun sync() {
        repeat(4) { luis.receive(ana.send()); ana.receive(luis.send()) }
        for (p in listOf(ana, luis)) { p.shared.collect(); assertEquals(0, p.shared.outgoing().size) }
    }

    private suspend fun assertSame() = assertEquals(ana.state().joinToString("\n"), luis.state().joinToString("\n"))

    @Test
    fun alUnirseLlegaTodoLoDelPerfil() = runBlocking {
        // Luis ya usaba la app: los números de sus categorías no son los de Ana
        ana.repo.ensureDefaults()
        ana.repo.saveCategory(Category(name = "Mascotas", emoji = "🐶", colorHex = "#112233", monthlyLimitCents = 5_000))
        ana.add("Mercadona", 2_340, "Supermercado")
        ana.add("Kiwoko", 1_990, "Mascotas")
        ana.repo.addRefund(ana.expense("Kiwoko"), 500, NOON + 1)
        ana.repo.addExpense(Expense(amountCents = 150_000, merchant = "Nómina", timestamp = NOON, isIncome = true))
        ana.repo.addExpense(Expense(amountCents = 920, merchant = "Amazon", timestamp = NOON, originalCurrency = "USD", originalAmountCents = 1_000))
        ana.repo.saveRecurring(RecurringExpense(name = "Alquiler", amountCents = 80_000, categoryId = ana.category("Hogar").id, dayOfMonth = 1, nextDueEpochDay = LocalDate.now().plusDays(9).toEpochDay(), remainingCharges = 7))
        ana.prefs.monthlyBudgetCents = 120_000
        ana.prefs.periodStartDay = 5
        ana.shared.start(HOME)

        val added = luis.receive(ana.send())
        assertEquals(5, added.size)
        assertSame()
        assertEquals("Mascotas", luis.categories().single { it.id == luis.expenses().first { e -> e.merchant == "Kiwoko" }.categoryId }.name)
        // Y no se inventa las categorías de serie que Ana no tenga
        luis.repo.ensureDefaults()
        assertSame()
    }

    @Test
    fun loQueCambiaCadaUnoLoVeElOtro() = runBlocking {
        pair()
        ana.add("Mercadona", 2_000, "Supermercado")
        luis.add("Cine", 1_800, "Ocio")
        sync()
        assertEquals(listOf("Cine", "Mercadona"), ana.expenses().map { it.merchant }.sorted())
        assertSame()

        // Luis corrige el de Ana, Ana borra el de Luis
        luis.change(luis.expense("Mercadona"), luis.expense("Mercadona").copy(amountCents = 2_150, note = "con la bolsa", categoryId = luis.category("Hogar").id))
        ana.repo.deleteExpense(ana.expense("Cine"))
        sync()
        assertEquals(2_150L, ana.expense("Mercadona").amountCents)
        assertEquals(ana.category("Hogar").id, ana.expense("Mercadona").categoryId)
        assertEquals(1, luis.expenses().size)
        assertSame()
    }

    @Test
    fun siLosDosCambianLoMismoQuedaLoUltimoEnLosDos() = runBlocking {
        pair()
        ana.add("Mercadona", 2_000)
        sync()
        ana.change(ana.expense("Mercadona"), ana.expense("Mercadona").copy(amountCents = 1))
        ana.shared.collect()
        Thread.sleep(5)
        luis.change(luis.expense("Mercadona"), luis.expense("Mercadona").copy(amountCents = 2))
        sync()
        assertEquals(2L, ana.expense("Mercadona").amountCents)
        assertSame()

        // Uno lo borra y el otro lo cambia después: sigue estando
        ana.repo.deleteExpense(ana.expense("Mercadona"))
        ana.shared.collect()
        Thread.sleep(5)
        luis.change(luis.expense("Mercadona"), luis.expense("Mercadona").copy(amountCents = 3))
        sync()
        assertEquals(3L, ana.expense("Mercadona").amountCents)
        assertSame()

        // Y al revés: queda borrado
        luis.change(luis.expense("Mercadona"), luis.expense("Mercadona").copy(amountCents = 4))
        luis.shared.collect()
        Thread.sleep(5)
        ana.repo.deleteExpense(ana.expense("Mercadona"))
        sync()
        assertTrue(luis.expenses().isEmpty())
        assertSame()
    }

    @Test
    fun recibirLoMismoOtraVezODesordenadoNoCambiaNada() = runBlocking {
        pair()
        ana.add("Mercadona", 2_000)
        val first = ana.send()
        ana.change(ana.expense("Mercadona"), ana.expense("Mercadona").copy(amountCents = 2_500))
        val second = ana.send()
        ana.repo.deleteExpense(ana.expense("Mercadona"))
        val third = ana.send()
        luis.receive(second)
        assertEquals(2_500L, luis.expense("Mercadona").amountCents)
        luis.receive(first)
        assertEquals(2_500L, luis.expense("Mercadona").amountCents)
        luis.receive(third)
        for (p in listOf(first, second, third, second)) luis.receive(p)
        assertTrue(luis.expenses().isEmpty())
        // Recibir no es cambiar: no hay nada que devolver
        luis.shared.collect()
        assertEquals(0, luis.shared.outgoing().size)
    }

    @Test
    fun loQueDevuelveUnAmigoLlegaConSuGasto() = runBlocking {
        pair()
        ana.add("Pizzería", 10_000, "Restaurantes")
        ana.repo.payBack(ana.expense("Pizzería"), 2_500, "Eva")
        sync()
        suspend fun Phone.dinner() = expenses().single { it.merchant == "Pizzería" && !it.isRefund }
        suspend fun Phone.back() = expenses().filter { it.isRefund }
        assertEquals(mapOf(luis.dinner().id to 2_500L), luis.repo.refunded.first())
        assertSame()
        // Luis cambia el gasto y apunta la parte de otro amigo: lo devuelto lo sigue en los dos
        luis.change(luis.dinner(), luis.dinner().copy(categoryId = luis.category("Ocio").id))
        luis.repo.payBack(luis.dinner(), 1_000, "Marcos")
        sync()
        assertEquals(listOf(ana.category("Ocio").id), ana.back().map { it.categoryId }.distinct())
        assertEquals(mapOf(ana.dinner().id to 3_500L), ana.repo.refunded.first())
        assertSame()
        // Y si se borra, se va con él
        ana.repo.deleteExpense(ana.dinner()).let { deleted ->
            sync()
            assertTrue(luis.expenses().isEmpty())
            deleted.forEach { ana.repo.restoreExpense(it) }
        }
        sync()
        assertEquals(mapOf(luis.dinner().id to 3_500L), luis.repo.refunded.first())
        assertSame()
    }

    @Test
    fun loDevueltoPuedeLlegarAntesQueSuGasto() = runBlocking {
        pair()
        ana.add("Pizzería", 10_000)
        ana.repo.payBack(ana.expense("Pizzería"), 2_500, "Eva")
        ana.shared.collect()
        val (refund, dinner) = ana.shared.outgoing().map { it.record }.partition { it.content!!.has("refund") }
        luis.shared.receive(refund)
        assertEquals("aún no se sabe de qué es", emptyMap<Long, Long>(), luis.repo.refunded.first())
        luis.shared.receive(dinner)
        assertEquals(listOf(2_500L), luis.repo.refunded.first().values.toList())
        assertSame()
    }

    /** Lo que te pasa tu pareja no cambia lo que gastáis entre los dos. */
    @Test
    fun noPreguntaPorLosBizumsDeQuienEstaEnElPerfil() = runBlocking {
        pair()
        ana.prefs.shareDevice = "ana"
        ana.shared.setMe(SharedPerson("ana", "Ana", "👩")); luis.shared.setMe(SharedPerson("luis", "Luis", "👨"))
        sync()
        assertFalse(ana.repo.addReceivedBizum(PendingBizum("1", 2_500, "Luis Perez", "", NOON)))
        assertTrue(ana.repo.addReceivedBizum(PendingBizum("2", 2_500, "Eva", "", NOON)))
        assertEquals(listOf("Eva"), ana.prefs.pendingBizums.map { it.from })
    }

    // ---------- Quién debe a quién ----------

    private val half = SplitRules(true, listOf(SplitTerms(0, mapOf("ana" to 1, "luis" to 1))))

    private suspend fun owed(p: Phone) = p.repo.books.first().owed

    /** Los dos con su nombre y llevando las cuentas a medias. */
    private suspend fun pairWithBooks() {
        pair()
        for (p in listOf(ana, luis)) p.prefs.shareDevice = p.id
        ana.shared.setMe(SharedPerson("ana", "Ana", "👩")); luis.shared.setMe(SharedPerson("luis", "Luis", "👨"))
        ana.shared.setSplitRules(half)
        sync()
    }

    @Test
    fun lasCuentasDanLoMismoEnLosDosMoviles() = runBlocking {
        pair()
        ana.add("Mercadona", 6_000); luis.add("Cine", 2_000)
        sync()
        assertTrue("apagadas de serie", owed(ana).isEmpty() && !ana.repo.books.first().rules.on)

        luis.shared.setSplitRules(half)
        sync()
        assertEquals(listOf(Owed("luis", "ana", 2_000)), owed(ana))
        assertSame()

        // Lo apuntó Ana, pero lo pagó Luis; y el cine era solo de él
        ana.repo.setPayer(ana.expense("Mercadona").id, "luis", null)
        luis.repo.setPayer(luis.expense("Cine").id, "luis", "luis")
        sync()
        assertEquals(listOf(Owed("ana", "luis", 3_000)), owed(luis))
        assertEquals(mapOf("luis" to 8_000L), ana.repo.spentByPerson(monthOf(NOON)).first())
        assertSame()

        val paid = luis.shared.settle("ana", "luis", 3_000)
        sync()
        assertTrue(owed(ana).isEmpty())
        ana.shared.removeSettlement(paid.id)
        sync()
        assertEquals(listOf(Owed("ana", "luis", 3_000)), owed(luis))
        luis.shared.restoreSettlement(paid)
        ana.shared.setSplitRules(half.copy(on = false))
        sync()
        assertTrue(owed(luis).isEmpty())
        assertSame()
    }

    @Test
    fun loQueDevuelvenDeUnGastoEsParaLosMismos() = runBlocking {
        pairWithBooks()
        ana.add("Regalo", 5_000)
        ana.repo.setPayer(ana.expense("Regalo").id, "ana", "luis")
        ana.repo.payBack(ana.expense("Regalo"), 2_000, "Eva", NOON)
        sync()
        assertEquals(listOf(Owed("luis", "ana", 3_000)), owed(luis))
        assertSame()
    }

    /** Los apunta cada móvil, y antes cada uno se los atribuía a su dueño. */
    @Test
    fun unCargoFijoLoPagaSiempreElMismo() = runBlocking {
        pairWithBooks()
        val today = LocalDate.now()
        luis.repo.saveRecurring(RecurringExpense(name = "Luz", amountCents = 6_000, dayOfMonth = today.dayOfMonth, nextDueEpochDay = today.plusDays(3).toEpochDay()))
        luis.repo.saveRecurring(RecurringExpense(name = "Agua", amountCents = 2_000, dayOfMonth = today.dayOfMonth, nextDueEpochDay = today.plusDays(3).toEpochDay()))
        sync()
        ana.repo.setChargePayer(ana.charges().single { it.name == "Agua" }.id, "ana", null)
        sync()
        for (p in listOf(ana, luis)) {
            p.charges().forEach { p.db.recurringDao().update(it.copy(nextDueEpochDay = today.toEpochDay())) }
            assertEquals(2, p.repo.generateDueRecurring())
            p.shared.collect()
            assertEquals("antes de hablarse ya coinciden", listOf(Owed("ana", "luis", 2_000)), owed(p))
        }
        sync()
        assertEquals(listOf(Owed("ana", "luis", 2_000)), owed(ana))
        assertSame()
    }

    /** Como llega (y como se guarda) en un móvil que sigue en la 5.2: sin quién paga ni las cuentas. */
    private fun old(packet: ByteArray): ByteArray = SharePacket.fromBytes(key.open(packet)).let { p ->
        key.seal(SharePacket(p.from, p.records.filter { it.kind != SharedRow.SPLIT && it.kind != SharedRow.SETTLEMENT }.map { r ->
            r.copy(content = r.content?.apply { remove("payer"); remove("for") })
        }).toBytes())
    }

    @Test
    fun seEntiendeConLaVersionAnteriorYAlActualizarSeCompleta() = runBlocking {
        pair()
        for (p in listOf(ana, luis)) p.prefs.shareDevice = p.id
        ana.add("Mercadona", 6_000); ana.add("Lidl", 1_000)
        ana.shared.setSplitRules(half)
        ana.shared.settle("luis", "ana", 500)
        ana.repo.setPayer(ana.expense("Mercadona").id, "luis", null)
        ana.repo.setPayer(ana.expense("Lidl").id, "ana", "luis")
        luis.receive(old(ana.send()))
        assertTrue(owed(luis).isEmpty())
        // Con la 5.2, Luis corrige uno: Ana no pierde quién lo pagó
        luis.change(luis.expense("Mercadona"), luis.expense("Mercadona").copy(amountCents = 8_000))
        ana.receive(old(luis.send()))
        assertEquals(8_000L, ana.expense("Mercadona").amountCents)
        assertEquals(listOf(Owed("ana", "luis", 4_000 - 1_000 + 500)), owed(ana))

        // Luis actualiza: pide todo otra vez y queda como Ana
        ana.shared.sendAllAgain()
        luis.receive(ana.send())
        assertEquals(owed(ana), owed(luis))
        sync()
        assertSame()
    }

    @Test
    fun unBizumDeQuienTeDebeSaldaLasCuentas() = runBlocking {
        pairWithBooks()
        ana.add("Mercadona", 6_000)
        sync()
        val bizum = PendingBizum("1", 3_000, "Luis Perez", "", System.currentTimeMillis())
        // A quien debe no se le pregunta: ese dinero no es de las cuentas
        assertFalse(luis.repo.addReceivedBizum(bizum.copy(from = "Ana")))
        assertTrue(ana.repo.addReceivedBizum(bizum))
        val debtor = ana.repo.debtorOf(bizum)!!
        assertEquals("Luis" to 3_000L, debtor.person to debtor.balanceCents)
        val undo = ana.repo.settleWithBizum(bizum, debtor)
        sync()
        assertTrue(owed(luis).isEmpty() && ana.prefs.pendingBizums.isEmpty())
        undo()
        sync()
        assertEquals(listOf(Owed("luis", "ana", 3_000)), owed(luis))
        assertEquals(1, ana.prefs.pendingBizums.size)
    }

    @Test
    fun deshacerUnBorradoDevuelveElMismoMovimiento() = runBlocking {
        pair()
        luis.add("Mercadona", 2_000)
        sync()
        val e = ana.expense("Mercadona")
        ana.repo.deleteExpense(e)
        sync()
        assertTrue(luis.expenses().isEmpty())
        ana.repo.restoreExpense(e)
        sync()
        assertSame()
        // Lo había apuntado Luis y así sigue
        assertEquals("luis", ana.db.sharedDao().observeAuthors().first().single().author)
    }

    @Test
    fun cadaCargoFijoSeApuntaUnaSolaVezAunqueLoHaganLosDos() = runBlocking {
        pair()
        val today = LocalDate.now()
        ana.repo.saveRecurring(RecurringExpense(name = "Alquiler", amountCents = 80_000, dayOfMonth = today.dayOfMonth, nextDueEpochDay = today.plusDays(3).toEpochDay(), remainingCharges = 10))
        sync()
        // Llega el día en los dos móviles, y cada uno lo apunta sin saber del otro
        for (p in listOf(ana, luis)) {
            p.db.openHelper.writableDatabase.execSQL("DELETE FROM shared_marks")
            val r = p.charges().single()
            p.db.recurringDao().update(r.copy(nextDueEpochDay = today.toEpochDay()))
            p.db.openHelper.writableDatabase.execSQL("DELETE FROM shared_marks")
            assertEquals(1, p.repo.generateDueRecurring())
        }
        sync()
        assertEquals(1, ana.expenses().size)
        assertEquals(9, ana.charges().single().remainingCharges)
        assertSame()

        // Si uno lo borra (ese mes no se ha pagado), no vuelve
        luis.repo.deleteExpense(luis.expenses().single())
        sync()
        ana.db.recurringDao().update(ana.charges().single().copy(nextDueEpochDay = today.toEpochDay(), remainingCharges = 10))
        ana.repo.generateDueRecurring()
        sync()
        assertTrue(ana.expenses().isEmpty())
        assertSame()
    }

    @Test
    fun queUnCargoFijoAvanceNoPisaLoQueElOtroHaCorregido() = runBlocking {
        pair()
        val today = LocalDate.now()
        val due = today.toEpochDay()
        ana.repo.saveRecurring(RecurringExpense(name = "Alquiler", amountCents = 80_000, dayOfMonth = today.dayOfMonth, nextDueEpochDay = today.plusDays(1).toEpochDay()))
        sync()
        ana.repo.saveRecurring(ana.charges().single().copy(amountCents = 85_000))
        ana.shared.collect()
        Thread.sleep(5)
        // Luis, que aún no lo sabe, apunta el de hoy y el cargo pasa solo al mes siguiente
        val r = luis.charges().single()
        luis.db.recurringDao().update(r.copy(nextDueEpochDay = due + 31))
        sync()
        assertEquals(85_000L, luis.charges().single().amountCents)
        assertEquals(85_000L, ana.charges().single().amountCents)
    }

    @Test
    fun dosCategoriasIgualesCreadasALaVezSonUna() = runBlocking {
        pair()
        ana.repo.saveCategory(Category(name = "Mascotas", emoji = "🐶", colorHex = "#111111"))
        ana.add("Kiwoko", 1_000, "Mascotas")
        ana.shared.collect()
        Thread.sleep(5)
        luis.repo.saveCategory(Category(name = "mascotas", emoji = "🐱", colorHex = "#222222"))
        luis.add("Veterinario", 4_000, "mascotas")
        sync()
        val category = ana.categories().single { it.name.equals("mascotas", ignoreCase = true) }
        assertEquals("🐱", category.emoji)
        assertEquals(2, ana.expenses().count { it.categoryId == category.id })
        assertSame()

        // Cambiarla y borrarla funciona igual desde los dos
        luis.repo.setLimit(luis.categories().single { it.emoji == "🐱" }, 9_900)
        sync()
        assertEquals(9_900L, ana.categories().single { it.emoji == "🐱" }.monthlyLimitCents)
        ana.repo.deleteCategory(ana.categories().single { it.emoji == "🐱" }, moveTo = ana.category("Hogar").id)
        sync()
        assertTrue(luis.categories().none { it.emoji == "🐱" })
        assertEquals(2, luis.expenses().count { it.categoryId == luis.category("Hogar").id })
        assertSame()
    }

    @Test
    fun renombrarUnaCategoriaYCrearOtraConSuNombreViejoSonDos() = runBlocking {
        pair()
        ana.add("Cine", 1_000, "Ocio")
        sync()
        ana.repo.saveCategory(ana.category("Ocio").copy(name = "Fiesta"))
        ana.repo.saveCategory(Category(name = "Ocio", emoji = "🎮", colorHex = "#333333"))
        sync()
        assertEquals(luis.category("Fiesta").id, luis.expense("Cine").categoryId)
        assertEquals("🎮", luis.category("Ocio").emoji)
        assertSame()
    }

    @Test
    fun borrarUnaCategoriaDejaSusMovimientosSinElla() = runBlocking {
        pair()
        luis.add("Cine", 1_000, "Ocio")
        sync()
        ana.repo.deleteCategory(ana.category("Ocio"))
        sync()
        assertNull(luis.expense("Cine").categoryId)
        assertSame()
    }

    @Test
    fun elPresupuestoEsDeTodos() = runBlocking {
        pair()
        luis.prefs.monthlyBudgetCents = 90_000
        luis.prefs.rolloverEnabled = true
        sync()
        assertEquals(90_000L, ana.prefs.monthlyBudgetCents)
        assertTrue(ana.prefs.rolloverEnabled)
        assertSame()
    }

    @Test
    fun loQueSoloImportaEnUnMovilNoViaja() = runBlocking {
        pair()
        ana.repo.addExpense(Expense(amountCents = 1_000, merchant = "Bar", timestamp = NOON, source = ExpenseSource.GOOGLE_PAY, rawText = "Tarjeta terminada en 1234", receipt = "foto.jpg"))
        val packet = String(key.open(ana.send()))
        assertTrue("Bar" in packet)
        assertFalse("1234" in packet)
        assertFalse("foto.jpg" in packet)
        // Ponerle una foto o un método de pago no es un cambio para los demás
        ana.db.expenseDao().update(ana.expense("Bar").copy(receipt = "otra.jpg", accountId = 3))
        ana.shared.collect()
        assertEquals(0, ana.shared.outgoing().size)
        // Y si el otro lo corrige, no se pierden
        ana.send().let { luis.receive(key.seal(packet.toByteArray())) }
        luis.change(luis.expense("Bar"), luis.expense("Bar").copy(amountCents = 1_100))
        sync()
        assertEquals(1_100L, ana.expense("Bar").amountCents)
        assertEquals("otra.jpg", ana.expense("Bar").receipt)
        assertEquals("Tarjeta terminada en 1234", ana.expense("Bar").rawText)
    }

    @Test
    fun losDatosDeEjemploNoSeComparten() = runBlocking {
        pair()
        ana.repo.addExpense(Expense(amountCents = 1_000, merchant = "De ejemplo", timestamp = NOON, rawText = DEMO_MARKER))
        sync()
        assertTrue(luis.expenses().isEmpty())
    }

    @Test
    fun sinCompartirNoSeApuntaNada() = runBlocking {
        ana.repo.ensureDefaults()
        ana.add("Mercadona", 1_000)
        assertTrue(ana.db.sharedDao().marks().isEmpty())
        ana.shared.collect()
        assertEquals(0, ana.shared.outgoing().size)
        // Y al dejar de compartir, tampoco
        ana.shared.start(HOME)
        ana.shared.stop()
        ana.add("Lidl", 1_000)
        assertTrue(ana.db.sharedDao().marks().isEmpty())
        assertNull(ana.db.sharedDao().row(SharedRow.SETTINGS))
        assertEquals(2, ana.expenses().size)
    }

    @Test
    fun laAppSeEnteraDeQueHayAlgoQueEnviar() = runBlocking {
        pair()
        ana.shared.collect()
        assertEquals(0, ana.db.sharedDao().observeUnsent().first())
        ana.add("Mercadona", 1_000)
        withTimeout(5_000) { ana.db.sharedDao().observeUnsent().first { it > 0 } }
        Unit
    }

    @Test
    fun quienSeHaPerdidoAlgoPideTodoOtraVez() = runBlocking {
        pair()
        ana.add("Mercadona", 1_000)
        ana.send() // no llega nunca
        ana.add("Lidl", 2_000)
        sync()
        assertEquals(1, luis.expenses().size)
        ana.shared.sendAllAgain()
        sync()
        assertSame()
    }

    @Test
    fun lasPersonasSeConocen() = runBlocking {
        pair()
        ana.shared.setMe(SharedPerson("ana", "Ana", "👩"))
        luis.shared.setMe(SharedPerson("luis", "Luis", "👨"))
        sync()
        assertNotNull(ana.db.sharedDao().row("luis"))
        assertEquals(ana.db.sharedDao().row("luis")!!.known, luis.db.sharedDao().row("luis")!!.known)
    }

    /**
     * Miles de cambios al azar en dos o tres móviles, con entregas que tardan, se repiten y se cruzan. Al final, todos
     * tienen que tener exactamente lo mismo y no puede faltar ni estar repetido nada que nadie haya borrado. SEMILLAS=1-200 hace una pasada más larga; la que falla sale en el error.
     */
    @Test
    fun conCambiosAlAzarAcabanIguales() = runBlocking {
        val (from, to) = (System.getenv("SEMILLAS") ?: "1-8").split("-").map { it.toInt() }
        val different = (from..to).mapNotNull { seed ->
            val phones = listOf("ana", "luis", "eva").take(2 + seed % 2).map { Phone("$it$seed") }.onEach { it.prefs.shareDevice = it.id }
            try {
                val kept = fuzz(phones, Random(seed))
                val lost = phones.flatMap { p -> p.expenses().filter { !it.isRefund }.groupingBy { it.merchant }.eachCount().let { n -> kept.filter { n[it] != 1 } } }
                if (lost.isNotEmpty()) return@mapNotNull "semilla $seed: perdidos o repetidos $lost"
                val states = phones.map { it.state() }
                states.drop(1).firstOrNull { it != states[0] }?.let { "semilla $seed\n  solo en uno: ${states[0] - it.toSet()}\n  solo en otro: ${it - states[0].toSet()}" }
            } finally { phones.forEach { it.db.close() } }
        }
        assertEquals("", different.joinToString("\n"))
    }

    /** Devuelve los movimientos que nadie ha borrado. */
    private suspend fun fuzz(phones: List<Phone>, r: Random): Set<String> {
        val first = phones[0]
        first.repo.ensureDefaults(); first.shared.start(HOME)
        val all = first.send()
        phones.drop(1).forEach { it.receive(all); it.shared.install() }
        val inbox = phones.associateWith { ArrayDeque<ByteArray>() }
        val seen = phones.associateWith { mutableListOf<ByteArray>() }
        val names = listOf("Mascotas", "Regalos", "Viajes", "Ocio", "Hogar", "Bebé", "mascotas")
        val undo = mutableListOf<suspend () -> Unit>()
        val kept = mutableSetOf<String>()
        val deletedBy = mutableMapOf<String, String>()
        var added = 0
        suspend fun act(p: Phone) {
            val expense = p.expenses().randomOrNull(r)
            val category = p.categories().filter { !it.isIncome }.randomOrNull(r)
            val charge = p.charges().randomOrNull(r)
            val ids = phones.map { it.id }
            when (r.nextInt(20)) {
                16 -> expense?.let { p.repo.setPayer(it.id, ids.random(r), (ids + null).random(r)) }
                17 -> charge?.let { p.repo.setChargePayer(it.id, ids.random(r), (ids + null).random(r)) }
                18 -> p.shared.setSplitRules(SplitRules(r.nextInt(4) != 0, listOf(SplitTerms(0, ids.associateWith { r.nextInt(1, 100) }))))
                19 -> {
                    val done = p.repo.books.first().settlements.randomOrNull(r)
                    if (done != null && r.nextBoolean()) p.shared.removeSettlement(done.id) else p.shared.settle(ids.random(r), ids.random(r), r.nextLong(1, 9_999))
                }
                0, 1, 2 -> "M${added++}".let { kept += it; p.repo.addExpense(Expense(amountCents = r.nextLong(1, 9_999), merchant = it, categoryId = category?.id, timestamp = NOON + r.nextInt(100_000))) }
                3, 4 -> expense?.takeIf { !it.isRefund }?.let { p.change(it, it.copy(amountCents = r.nextLong(1, 9_999), categoryId = category?.id)) }
                5 -> expense?.let { chosen ->
                    // Con el gasto se va lo que devolvieron de él, y al deshacer vuelve todo
                    val deleted = p.repo.deleteExpense(chosen)
                    val was = chosen.merchant in kept
                    if (!chosen.isRefund) { kept -= chosen.merchant; deletedBy[chosen.merchant] = p.id }
                    undo += {
                        deleted.filter { p.db.expenseDao().getById(it.id) == null }.forEach {
                            p.repo.restoreExpense(it.copy(categoryId = null))
                            // Si mientras tanto lo ha borrado otro, deshacer lo tuyo no lo trae de vuelta
                            if (!it.isRefund && it.merchant.startsWith("M") && was && deletedBy[it.merchant] == p.id) kept += it.merchant
                        }
                    }
                }
                6 -> undo.removeLastOrNull()?.invoke()
                7 -> p.repo.saveCategory(Category(name = names.random(r), emoji = "🎲", colorHex = "#%06d".format(r.nextInt(999_999)), isIncome = r.nextInt(5) == 0))
                8 -> category?.let { p.repo.saveCategory(it.copy(name = names.random(r), monthlyLimitCents = r.nextLong(1, 500))) }
                9 -> category?.let {
                    val to = if (r.nextBoolean()) p.categories().filter { c -> !c.isIncome && c.id != it.id }.randomOrNull(r)?.id else null
                    val deleted = p.repo.deleteCategory(it, moveTo = to)
                    if (r.nextInt(3) == 0) p.repo.restoreCategory(deleted)
                }
                10 -> p.repo.saveRecurring(RecurringExpense(name = "F${r.nextInt(100)}", amountCents = r.nextLong(1, 9_999), categoryId = category?.id, dayOfMonth = 5, nextDueEpochDay = LocalDate.now().minusDays(r.nextLong(0, 70)).toEpochDay(), remainingCharges = if (r.nextBoolean()) r.nextInt(1, 9) else null))
                11 -> charge?.let { p.repo.saveRecurring(it.copy(amountCents = r.nextLong(1, 9_999), categoryId = category?.id)) }
                12 -> charge?.let { p.repo.deleteRecurring(it) }
                13 -> p.prefs.monthlyBudgetCents = r.nextLong(0, 100_000)
                14, 15 -> expense?.takeIf { it.amountCents > 1 }?.let { p.repo.payBack(it, r.nextLong(1, it.amountCents), "Eva", NOON) }
            }
        }
        repeat(200 * phones.size) {
            val me = phones.random(r)
            when (r.nextInt(10)) {
                in 0..5 -> act(me)
                6, 7 -> me.send().let { packet -> (phones - me).forEach { inbox.getValue(it) += packet; seen.getValue(it) += packet } }
                8 -> repeat(r.nextInt(1, 3)) { inbox.getValue(me).removeFirstOrNull()?.let { me.receive(it) } }
                9 -> seen.getValue(me).randomOrNull(r)?.let { me.receive(it) }
            }
            // Los cambios no caen todos en el mismo milisegundo
            if (r.nextInt(8) == 0) Thread.sleep(1)
        }
        for ((p, packets) in inbox) while (packets.isNotEmpty()) p.receive(packets.removeFirst())
        repeat(6) { phones.forEach { me -> me.send().let { packet -> (phones - me).forEach { it.receive(packet) } } } }
        return kept
    }

    private companion object {
        val NOON: Long = System.currentTimeMillis() - 86_400_000
        val HOME = Profile(1, "Casa", "👫")
    }
}
