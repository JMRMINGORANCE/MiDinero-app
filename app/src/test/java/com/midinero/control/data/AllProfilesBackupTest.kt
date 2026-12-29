package com.midinero.control.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AllProfilesBackupTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        Profiles.current = Profiles.MAIN
        Profiles.setFeatures(context, Features())
    }

    @Test
    fun cadaPerfilDeLaCopiaVuelveASuSitio() {
        val existing = listOf(Profile(Profiles.MAIN, "Yo", "👤"), Profile(3, "negocio ", "💼"), Profile(4, "Casa", "🏠"))
        val backup = listOf(Profile(2, "Negocio", "💼"), Profile(Profiles.MAIN, "Personal", "👤"), Profile(5, "Viajes", "✈️"))
        // El principal al principal (aunque se llame distinto), los demás por nombre; «Viajes» no existe: se creará
        assertEquals(mapOf(Profiles.MAIN to Profiles.MAIN, 2 to 3), AllProfilesBackup.plan(existing, backup))
    }

    @Test
    fun copiaDeTodosLosPerfilesIdaYVuelta() = runBlocking {
        Profiles.setFeatures(context, Features(profiles = true))
        val mainDb = AppDatabase.build(context, Profiles.databaseName(Profiles.MAIN))
        val main = ExpenseRepository(mainDb, context, AppPrefs(context))
        try {
            val business = Profiles.create(context, "Negocio", "💼")
            main.addExpense(Expense(amountCents = 1200, merchant = "Mercadona", timestamp = 1_000))
            AllProfilesBackup.withProfile(context, business.id) { repo ->
                repo.addExpense(Expense(amountCents = 9900, merchant = "Makro", timestamp = 2_000))
                repo.addExpense(Expense(amountCents = -1500, merchant = "Makro", timestamp = 3_000))
            }
            Profiles.addRoute(context, "Makro", business.id)

            val data = AllProfilesBackup.export(context, main)
            assertEquals(2, data.allProfiles.size)
            val json = Backup.toJson(data)
            val read = Backup.fromJson(json)
            assertEquals(listOf("Personal", "Negocio"), read.allProfiles.map { it.profile.name })
            assertEquals(listOf(1200L), read.expenses.map { it.amountCents })
            assertEquals(listOf(9900L, -1500L), read.otherProfiles.single().data.expenses.sortedBy { it.timestamp }.map { it.amountCents })
            // Un solo CSV con la columna «Perfil»
            val csv = com.midinero.control.domain.CsvExport.buildAll(read).trimEnd().split("\r\n")
            assertEquals(4, csv.size)
            assertTrue(csv.drop(1).any { it.endsWith("💼 Negocio") })

            // Móvil «nuevo»: sin el perfil de negocio y con el principal vacío
            assertTrue(Profiles.delete(context, business.id))
            main.deleteAllData()
            assertTrue(Profiles.routes(context).isEmpty())

            AllProfilesBackup.restore(context, main, read)
            val restored = Profiles.list(context).single { it.name == "Negocio" }
            assertEquals(listOf(1200L), main.exportBackup().expenses.map { it.amountCents })
            val other = AllProfilesBackup.withProfile(context, restored.id) { it.exportBackup() }
            assertEquals(2, other.expenses.size)
            assertEquals(listOf(MerchantRoute("Makro", restored.id)), Profiles.routes(context))
        } finally {
            mainDb.close()
        }
    }

    @Test
    fun totalesDeTodosLosPerfiles() = runBlocking {
        Profiles.setFeatures(context, Features(profiles = true))
        val mainDb = AppDatabase.build(context, Profiles.databaseName(Profiles.MAIN))
        val main = ExpenseRepository(mainDb, context, AppPrefs(context))
        try {
            val month = java.time.YearMonth.of(2026, 12)
            val at = java.time.LocalDate.of(2026, 12, 10).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val business = Profiles.create(context, "Negocio", "💼")
            main.addExpense(Expense(amountCents = 1000, merchant = "Mercadona", timestamp = at))
            main.addExpense(Expense(amountCents = 200000, merchant = "Nómina", timestamp = at, isIncome = true))
            AllProfilesBackup.withProfile(context, business.id) { repo ->
                repo.addExpense(Expense(amountCents = 5000, merchant = "Makro", timestamp = at))
                repo.addExpense(Expense(amountCents = -1000, merchant = "Makro", timestamp = at))
            }
            val totals = ProfileTotals.forMonth(context, main, month)
            assertEquals(listOf(1000L, 4000L), totals.map { it.spentCents })
            assertEquals(listOf(200000L, 0L), totals.map { it.incomeCents })
            assertEquals(5000L, totals.sumOf { it.spentCents })
        } finally {
            mainDb.close()
        }
    }

    @Test
    fun moverUnMovimientoAOtroPerfil() = runBlocking {
        Profiles.setFeatures(context, Features(profiles = true))
        val mainDb = AppDatabase.build(context, Profiles.databaseName(Profiles.MAIN))
        val main = ExpenseRepository(mainDb, context, AppPrefs(context))
        try {
            main.ensureDefaults()
            val business = Profiles.create(context, "Negocio", "💼")
            AllProfilesBackup.withProfile(context, business.id) { it.ensureDefaults() }
            val category = main.categories.first().first { !it.isIncome }
            val id = main.addExpense(Expense(amountCents = 4321, merchant = "Makro", timestamp = 5_000, categoryId = category.id, source = ExpenseSource.RECURRING, recurringId = 1))
            val expense = main.exportBackup().expenses.single { it.id == id }

            val moved = main.moveToProfile(expense, business)
            assertTrue(main.exportBackup().expenses.none { it.id == id })
            val there = AllProfilesBackup.withProfile(context, business.id) { repo ->
                val cats = repo.categories.first().associateBy { it.id }
                repo.exportBackup().expenses.map { it to cats[it.categoryId]?.name }
            }
            assertEquals(1, there.size)
            assertEquals(4321L, there.single().first.amountCents)
            assertEquals(moved.id, there.single().first.id)
            // La categoría que se llama igual en el otro perfil
            assertEquals(category.name, there.single().second)
            // El cargo fijo no va con él: allí el número 1 sería otro
            assertNull(there.single().first.recurringId)
        } finally {
            mainDb.close()
        }
    }
}
