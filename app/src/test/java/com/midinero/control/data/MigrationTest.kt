package com.midinero.control.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Crea una base de datos exactamente como la v1 (con el SQL del esquema exportado por Room),
 * la abre con la app actual y comprueba que la migración conserva los datos.
 * Room valida al abrir que el esquema migrado coincide con el esperado; si no, el test falla.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MigrationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val schemaDir = File("schemas/com.midinero.control.data.AppDatabase")

    /** Crea una base de datos vacía con el esquema exacto de la versión [version]. */
    private fun createDatabase(name: String, version: Int): SQLiteDatabase {
        val schema = JSONObject(File(schemaDir, "$version.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs(); delete() }
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            val table = e.getString("tableName")
            db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
            val indices = e.optJSONArray("indices") ?: continue
            for (j in 0 until indices.length()) {
                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
            }
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
        db.version = version
        return db
    }

    private fun createV1Database(name: String) {
        val db = createDatabase(name, 1)
        db.execSQL("INSERT INTO categories (id, name, emoji, colorHex, monthlyLimitCents, isDefault) VALUES (1, 'Ocio', '🎉', '#7048E8', 10000, 1)")
        db.execSQL("INSERT INTO expenses (id, amountCents, merchant, note, categoryId, timestamp, source, rawText) VALUES (7, 1250, 'Cine', '', 1, 1700000000000, 'MANUAL', '')")
        db.execSQL("INSERT INTO recurring_expenses (id, name, amountCents, categoryId, frequency, dayOfMonth, nextDueEpochDay, active, note) VALUES (3, 'Netflix', 1299, 1, 'MONTHLY', 5, 20000, 1, '')")
        db.execSQL("INSERT INTO merchant_rules (merchantKey, categoryId) VALUES ('cine', 1)")
        db.close()
    }

    @Test
    fun migrate1To2() = runBlocking {
        createV1Database(DB)

        val db = Room.databaseBuilder(context, AppDatabase::class.java, DB)
            .addMigrations(*ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            // Abrir fuerza la migración y la validación del esquema.
            db.openHelper.writableDatabase

            val expense = db.expenseDao().getById(7)!!
            assertEquals(1250L, expense.amountCents)
            assertEquals(1L, expense.categoryId)
            assertFalse(expense.isIncome)
            assertNull(expense.recurringId)

            val recurring = db.recurringDao().getAll().single()
            assertEquals("Netflix", recurring.name)
            assertNull(recurring.remainingCharges)
            assertFalse(recurring.remindDayBefore)
            assertFalse(recurring.isIncome)

            val category = db.categoryDao().getById(1)!!
            assertEquals(10000L, category.monthlyLimitCents)
            assertFalse(category.isIncome)

            assertEquals(1, db.merchantRuleDao().getAll().size)
        } finally {
            db.close()
        }
    }

    /** Cada esquema antiguo guardado en el repositorio debe poder migrar hasta la versión actual. */
    @Test
    fun todasLasVersionesMigran() = runBlocking {
        val versions = schemaDir.listFiles().orEmpty().mapNotNull { it.nameWithoutExtension.toIntOrNull() }.sorted()
        val current = AppDatabase.VERSION
        for (v in versions.filter { it < current }) {
            val name = "migrate-from-$v.db"
            createDatabase(name, v).close()
            val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*ALL_MIGRATIONS).build()
            try {
                db.openHelper.writableDatabase
                db.categoryDao().getAll()
            } finally {
                db.close()
            }
        }
    }

    /** Al pasar a la v14, la Gasolina de serie va al panel de combustible y los gastos conservan todo. */
    @Test
    fun migrate13To14() = runBlocking {
        val name = "migrate-13-14.db"
        createDatabase(name, 13).apply {
            execSQL("INSERT INTO categories (id, name, emoji, colorHex, monthlyLimitCents, isDefault, isIncome, hidden, sortOrder) VALUES (4, 'Gasolina', '⛽', '#1971C2', NULL, 1, 0, 0, 0)")
            execSQL("INSERT INTO categories (id, name, emoji, colorHex, monthlyLimitCents, isDefault, isIncome, hidden, sortOrder) VALUES (5, 'Ocio', '🎉', '#7048E8', NULL, 1, 0, 0, 0)")
            execSQL("INSERT INTO expenses (id, amountCents, merchant, note, categoryId, timestamp, source, rawText, isIncome) VALUES (9, 6000, 'Repsol', '', 4, 1700000000000, 'MANUAL', '', 0)")
            close()
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            db.openHelper.writableDatabase
            assertEquals("FUEL", db.categoryDao().getById(4)!!.kind)
            assertNull(db.categoryDao().getById(5)!!.kind)
            val e = db.expenseDao().getById(9)!!
            assertEquals(6000L, e.amountCents)
            assertNull(e.details)
            assertEquals(0, db.householdDao().getVehicles().size)
        } finally {
            db.close()
        }
    }

    /** v15: los coches que ya había siguen siendo coches y los seguros conservan todo. */
    @Test
    fun migrate14To15() = runBlocking {
        val name = "migrate-14-15.db"
        createDatabase(name, 14).apply {
            execSQL("INSERT INTO vehicles (id, name, emoji, plate, oilReminderMonths, itvDueEpochDay, itvNoticeDays, archived, createdAt) VALUES (1, 'León', '🚗', '1234ABC', 11, NULL, 30, 0, 0)")
            execSQL("INSERT INTO policies (id, name, type, company, vehicleId, renewalEpochDay, noticeDays, cancelDays, note, archived, createdAt) VALUES (2, 'Seguro', 'CAR', 'Mapfre', 1, 20600, 45, 30, '', 0, 0)")
            close()
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            db.openHelper.writableDatabase
            val v = db.householdDao().getVehicles().single()
            assertEquals(Vehicle.KIND_CAR, v.kind)
            assertEquals("1234ABC", v.plate)
            val p = db.householdDao().getPolicies().single()
            assertEquals("Mapfre", p.company)
            assertEquals("", p.phone)
            assertEquals("", p.policyNumber)
        } finally {
            db.close()
        }
    }

    /** v16: los cargos fijos semanales siguen siendo de un día a la semana. */
    @Test
    fun migrate15To16() = runBlocking {
        val name = "migrate-15-16.db"
        createDatabase(name, 15).apply {
            execSQL("INSERT INTO recurring_expenses (id, name, amountCents, categoryId, frequency, dayOfMonth, nextDueEpochDay, active, note, isIncome, remainingCharges, remindDayBefore) VALUES (3, 'Sueldo', 7000, NULL, 'WEEKLY', 5, 20000, 1, '', 1, NULL, 0)")
            close()
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            db.openHelper.writableDatabase
            val r = db.recurringDao().getAll().single()
            assertEquals(0, r.weekdays)
            assertEquals(7000L, r.amountCents)
        } finally {
            db.close()
        }
    }

    /** v17: lo que ya había no es la devolución de ningún gasto concreto. */
    @Test
    fun migrate16To17() = runBlocking {
        val name = "migrate-16-17.db"
        createDatabase(name, 16).apply {
            execSQL("INSERT INTO expenses (id, amountCents, merchant, note, categoryId, timestamp, source, rawText, isIncome) VALUES (1, 10000, 'Zara', '', NULL, 1000, 'MANUAL', '', 0)")
            execSQL("INSERT INTO expenses (id, amountCents, merchant, note, categoryId, timestamp, source, rawText, isIncome) VALUES (2, -3000, 'Zara', 'Devolución', NULL, 2000, 'MANUAL', '', 0)")
            close()
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            db.openHelper.writableDatabase
            val all = db.expenseDao().getAll()
            assertEquals(listOf(10_000L, -3_000L), all.map { it.amountCents })
            assertEquals(listOf(null, null), all.map { it.refundOf })
        } finally {
            db.close()
        }
    }

    /** v18: lo de los perfiles compartidos, vacío, y lo que había sigue igual. */
    @Test
    fun migrate17To18() = runBlocking {
        val name = "migrate-17-18.db"
        createDatabase(name, 17).apply {
            execSQL("INSERT INTO categories (id, name, emoji, colorHex, monthlyLimitCents, isDefault, isIncome, hidden, sortOrder, kind) VALUES (1, 'Ocio', '🎉', '#7048E8', 10000, 1, 0, 0, 0, NULL)")
            execSQL("INSERT INTO expenses (id, amountCents, merchant, note, categoryId, timestamp, source, rawText, isIncome) VALUES (7, 1250, 'Cine', '', 1, 1700000000000, 'MANUAL', '', 0)")
            execSQL("INSERT INTO expenses (id, amountCents, merchant, note, categoryId, timestamp, source, rawText, isIncome, refundOf, paidBackAt) VALUES (8, -600, 'Cine', 'Bizum de Ana', 1, 1700000000000, 'MANUAL', '', 0, 7, 1700000500000)")
            close()
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            db.openHelper.writableDatabase
            assertEquals(listOf(null, 7L), db.expenseDao().getAll().map { it.refundOf })
            assertEquals(emptyList<SharedRow>(), db.sharedDao().pending())
            db.expenseDao().deleteAll()
            assertEquals(emptyList<SharedMark>(), db.sharedDao().marks())
        } finally {
            db.close()
        }
    }

    /** v19: el pago de un cargo fijo es de quien puso el cargo, no de cada uno en su móvil. */
    @Test
    fun migrate18To19() = runBlocking {
        val name = "migrate-18-19.db"
        createDatabase(name, 18).apply {
            fun row(uid: String, kind: String, id: Int, author: String) = execSQL(
                "INSERT INTO shared_rows (uid, kind, localId, changedAt, changedBy, author, deleted, pending, known) VALUES ('$uid', '$kind', $id, 1, '$author', '$author', 0, 0, '')"
            )
            row("luz", "recurring", 3, "ana")
            row("luz@20500", "expense", 7, "luis")
            row("cine", "expense", 8, "luis")
            row("sin@1", "expense", 9, "luis")
            close()
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*ALL_MIGRATIONS).allowMainThreadQueries().build()
        try {
            db.openHelper.writableDatabase
            suspend fun payer(uid: String) = db.sharedDao().row(uid)!!.payer
            assertEquals(listOf("ana", null, null, null), listOf(payer("luz@20500"), payer("cine"), payer("sin@1"), payer("luz")))
        } finally {
            db.close()
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
