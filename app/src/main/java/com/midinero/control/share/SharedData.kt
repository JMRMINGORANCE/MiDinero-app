package com.midinero.control.share

import androidx.room.withTransaction
import com.midinero.control.data.AppDatabase
import com.midinero.control.data.AppPrefs
import com.midinero.control.data.Category
import com.midinero.control.data.DEMO_MARKER
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseSource
import com.midinero.control.data.Frequency
import com.midinero.control.data.Profile
import com.midinero.control.data.RecurringExpense
import com.midinero.control.data.SharedMark
import com.midinero.control.data.SharedRow
import com.midinero.control.data.SharedRow.Companion.CATEGORY
import com.midinero.control.data.SharedRow.Companion.EXPENSE
import com.midinero.control.data.SharedRow.Companion.PERSON
import com.midinero.control.data.SharedRow.Companion.RECURRING
import com.midinero.control.data.SharedRow.Companion.PROFILE
import com.midinero.control.data.SharedRow.Companion.SETTINGS
import com.midinero.control.data.SharedRow.Companion.SETTLEMENT
import com.midinero.control.data.SharedRow.Companion.SPLIT
import com.midinero.control.data.sharedPaymentUid
import com.midinero.control.domain.Recurrence
import com.midinero.control.domain.Settlement
import com.midinero.control.domain.SplitRules
import com.midinero.control.domain.SplitTerms
import com.midinero.control.domain.zone
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Una persona del perfil compartido: su móvil, cómo se llama y su emoji. [left] = ya no está. [order] decide su color. */
data class SharedPerson(val id: String, val name: String, val emoji: String, val left: Boolean = false, val order: Int = 0)

/** De un movimiento (o un cargo fijo) compartido: quién lo apuntó, quién lo paga y para quién es (null = para todos). [me] eres tú. */
data class SharedWho(val author: SharedPerson, val payer: SharedPerson, val forWhom: SharedPerson?, val me: String) {
    /** Quien lo paga, si no eres tú. */
    val other: SharedPerson? get() = payer.takeIf { it.id != me }
}

/**
 * Junta los datos de un perfil compartido con los de los demás móviles, sin duplicar ni perder nada.
 *
 * - Cada categoría, cargo fijo y movimiento tiene un identificador común ([SharedRow]). Si dos personas cambian lo mismo,
 *   queda el cambio más reciente, el mismo en todos los móviles y llegue en el orden que llegue.
 * - Lo que cambia aquí lo apuntan unos disparadores de la base de datos: así no se escapa nada, lo cambie quien lo cambie.
 * - Los cargos fijos los apunta cada móvil por su cuenta; el pago de un mismo día lleva el mismo identificador en todos.
 * - Lo que solo importa en este móvil no viaja: el aviso original del banco, la foto del ticket, el viaje y el método de pago.
 *
 * [me] identifica a este móvil dentro del grupo.
 */
class SharedData(private val db: AppDatabase, private val prefs: AppPrefs, private val me: String) {
    private val dao = db.sharedDao()
    private val categories = db.categoryDao()
    private val charges = db.recurringDao()
    private val expenses = db.expenseDao()

    // ---------- Empezar y terminar ----------

    /** Empieza a compartir lo que ya hay en [profile]: le da a cada cosa su identificador y lo deja todo listo para enviar. */
    suspend fun start(profile: Profile) = db.withTransaction {
        val now = System.currentTimeMillis()
        install()
        (categories.getAll().map { CATEGORY to it.id } + charges.getAll().map { RECURRING to it.id } + expenses.getAll().map { EXPENSE to it.id })
            .forEach { (kind, id) -> look(SharedMark(kind, id, now)) }
        dao.put(SharedRow(SETTINGS, SETTINGS, 0, now, me, me, known = settings().toString()))
        dao.put(SharedRow(PROFILE, PROFILE, 0, now, me, me, known = JSONObject().put("name", profile.name).put("emoji", profile.emoji).toString()))
        dao.clearMarks()
    }

    /** Vigila los cambios de este perfil. No hace nada si ya se estaba vigilando. */
    fun install() {
        val sqlite = db.openHelper.writableDatabase
        for ((table, kind) in TABLES) for ((event, row) in listOf("INSERT" to "NEW", "UPDATE" to "NEW", "DELETE" to "OLD")) {
            // Borrar e insertar, y no «INSERT OR REPLACE»: dentro de un disparador manda lo que diga la orden de fuera
            sqlite.execSQL(
                "CREATE TRIGGER IF NOT EXISTS shared_${table}_$event AFTER $event ON $table BEGIN " +
                    "DELETE FROM shared_marks WHERE kind = '$kind' AND localId = $row.id; " +
                    "INSERT INTO shared_marks (kind, localId, at) VALUES ('$kind', $row.id, CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)); END"
            )
        }
    }

    /** Deja de compartir. Los datos se quedan como están. */
    suspend fun stop() = db.withTransaction {
        val sqlite = db.openHelper.writableDatabase
        for (table in TABLES.keys) for (event in listOf("INSERT", "UPDATE", "DELETE")) sqlite.execSQL("DROP TRIGGER IF EXISTS shared_${table}_$event")
        dao.clearRows()
        dao.clearMarks()
    }

    // ---------- Lo que cambia aquí ----------

    /** Mira lo que ha cambiado en este móvil y lo deja listo para enviar. */
    suspend fun collect() = db.withTransaction { collectHere() }

    private suspend fun collectHere() {
        // Las categorías primero, luego los cargos: lo demás se refiere a ellos
        dao.marks().sortedBy { order(it.kind) }.forEach { look(it) }
        dao.clearMarks()
        val settings = dao.row(SETTINGS) ?: return
        val now = settings().toString()
        if (now != settings.known) dao.put(settings.changed(System.currentTimeMillis()).copy(known = now))
    }

    private suspend fun look(mark: SharedMark) {
        val rows = dao.rowsOf(mark.kind, mark.localId)
        if (mark.kind == EXPENSE) expenses.getById(mark.localId)?.let { e ->
            if (e.rawText == DEMO_MARKER) return
            // El gasto, antes que lo que devolvieron de él: así se puede decir cuál es
            e.refundOf?.let { if (dao.rowsOf(EXPENSE, it).isEmpty() && expenses.getById(it) != null) look(SharedMark(EXPENSE, it, mark.at)) }
        }
        val now = describe(mark.kind, mark.localId, rows.firstOrNull())
        if (now == null) {
            rows.filter { !it.deleted }.forEach { dao.put(it.changed(mark.at).copy(deleted = true)) }
            return
        }
        if (rows.isEmpty()) {
            val e = if (mark.kind == EXPENSE) expenses.getById(mark.localId)!! else null
            val payment = e?.let { paymentUid(it) }
            if (payment != null && dao.row(payment) != null) {
                // Este pago ya lo ha apuntado otro móvil
                expenses.deleteById(mark.localId)
                return
            }
            // Un cargo fijo lo apunta cualquiera de los móviles, pero lo paga siempre el mismo
            val charge = e?.takeIf { it.source == ExpenseSource.RECURRING }?.recurringId?.let { dao.uidOf(RECURRING, it) }?.let { dao.row(it) }
            val row = SharedRow(payment ?: newId(), mark.kind, mark.localId, mark.at, me, me, payer = charge?.whoPays(), forWhom = charge?.forWhom)
            dao.put(row.with(describe(mark.kind, mark.localId, row)!!))
        } else rows.filter { it.deleted || it.known != now.known }.forEach { row ->
            // Que un cargo fijo pase solo a su siguiente fecha no es un cambio de nadie: no debe pisar lo que otro haya corregido
            val advanced = mark.kind == RECURRING && !row.deleted && onlyAdvanced(JSONObject(row.known), now.content)
            dao.put((if (advanced) row else row.changed(mark.at)).copy(deleted = false, pending = true).with(now))
        }
    }

    /** Lo que se comparte de una fila, con los identificadores comunes de lo que usa. */
    private class Shared(val content: JSONObject, val known: String, val category: String? = null, val charge: String? = null, val refund: String? = null)

    private fun SharedRow.with(s: Shared) = copy(known = s.known, category = s.category, charge = s.charge, refund = s.refund)

    private fun SharedRow.whoPays(): String = payer ?: author

    /** Quién paga y para quién es van siempre: si faltan, lo ha cambiado alguien con la versión 5.2, que no lo sabe. */
    private fun JSONObject.who(row: SharedRow?) = apply { if (row != null) put("payer", row.whoPays()).put("for", row.forWhom.orEmpty()) }

    private fun SharedRow.withWho(c: JSONObject) =
        if (c.has("payer")) copy(payer = c.getString("payer"), forWhom = c.getString("for").ifEmpty { null }) else this

    /** Cómo está ahora una fila de este móvil, o null si ya no existe. */
    private suspend fun describe(kind: String, id: Long, row: SharedRow?): Shared? = when (kind) {
        CATEGORY -> categories.getById(id)?.content()?.let { Shared(it, summary(it)) }
        RECURRING -> charges.getById(id)?.let { r ->
            val category = categoryOf(r.categoryId, row?.category)
            // Entero, para poder ver si solo ha avanzado de fecha
            r.content(category).who(row).let { Shared(it, it.toString(), category) }
        }
        EXPENSE -> expenses.getById(id)?.let { e ->
            val category = categoryOf(e.categoryId, row?.category)
            val charge = chargeOf(e.recurringId, row?.charge)
            val refund = purchaseOf(e.refundOf, row?.refund)
            e.content(category, charge, refund).who(row).let { Shared(it, summary(it), category, charge, refund) }
        }
        else -> row?.let { Shared(JSONObject(it.known), it.known) }
    }

    /** El identificador de la categoría [id]. Si está vacía porque la que tenía ([before]) se ha borrado, se sigue recordando. */
    private suspend fun categoryOf(id: Long?, before: String?): String? =
        if (before != null && categoryId(before) == id) before else id?.let { dao.uidOf(CATEGORY, it) }

    private suspend fun categoryId(uid: String?): Long? = uid?.let { dao.row(it) }?.takeIf { !it.deleted }?.localId

    // Al borrar un cargo fijo, sus pagos conservan su número: vale también el de uno borrado
    private suspend fun chargeOf(id: Long?, before: String?): String? =
        if (before != null && chargeId(before) == id) before else id?.let { dao.rowsOf(RECURRING, it).firstOrNull()?.uid }

    private suspend fun chargeId(uid: String?): Long? = uid?.let { dao.row(it) }?.localId?.takeIf { it != 0L }

    /** El identificador del gasto [id] del que es una devolución. */
    private suspend fun purchaseOf(id: Long?, before: String?): String? =
        if (before != null && purchaseId(before) == id) before else id?.let { dao.rowsOf(EXPENSE, it).firstOrNull()?.uid }

    private suspend fun purchaseId(uid: String?): Long? = uid?.let { dao.row(it) }?.localId?.takeIf { it != 0L }

    private fun SharedRow.changed(at: Long) = copy(changedAt = maxOf(at, changedAt + 1), changedBy = me, pending = true)

    /** Lo que falta por contar a los demás, en el orden en que conviene recibirlo. */
    suspend fun outgoing(): List<Outgoing> = db.withTransaction {
        dao.pending().sortedWith(compareBy({ order(it.kind) }, { it.changedAt })).map { row ->
            val content = if (row.deleted) null else describe(row.kind, row.localId, row)?.content
            Outgoing(row, ShareRecord(row.kind, row.uid, row.changedAt, row.changedBy, row.author, content))
        }
    }

    class Outgoing(internal val row: SharedRow, val record: ShareRecord)

    /** Ya están en el servidor. */
    suspend fun sent(list: List<Outgoing>) = db.withTransaction { list.forEach { dao.sent(it.row.uid, it.row.changedAt, it.row.known) } }

    /** Alguien se ha perdido algo: se le vuelve a mandar todo. */
    suspend fun sendAllAgain() = dao.sendAllAgain()

    // ---------- Lo que cuentan los demás ----------

    /** Aplica los cambios de los demás. Devuelve los movimientos nuevos. */
    suspend fun receive(records: List<ShareRecord>): List<Expense> = db.withTransaction {
        // Lo de aquí, antes: para compararlo con la hora a la que se cambió de verdad
        collectHere()
        // Por hora: renombrar una categoría y crear otra con el nombre viejo tiene que llegar en ese orden
        val added = records.sortedWith(compareBy({ order(it.kind) }, { it.changedAt })).mapNotNull { r ->
            val row = dao.row(r.uid)
            when {
                row != null && !r.wins(row) -> { val now = complete(row, r); if (r.kind == RECURRING) advance(now, r); null }
                r.kind == CATEGORY -> { receiveCategory(r, row); null }
                r.kind == RECURRING -> { receiveCharge(r, row); null }
                r.kind == EXPENSE -> receiveExpense(r, row)
                r.kind == PERSON || r.kind == PROFILE -> { r.content?.let { dao.put(r.row(0, known = it.toString())) }; null }
                r.kind == SETTINGS -> { r.content?.let { apply(it); dao.put(r.row(0, known = settings().toString())) }; null }
                r.kind == SPLIT || r.kind == SETTLEMENT -> { dao.put(r.row(0, known = r.content?.toString().orEmpty())); null }
                // De una versión más nueva de la app
                else -> null
            }
        }
        // Lo que acaban de apuntar los disparadores es lo que se ha recibido
        dao.clearMarks()
        added
    }

    private fun ShareRecord.row(localId: Long, known: String = "", author: String = this.author) =
        SharedRow(uid, kind, localId, changedAt, changedBy, author, deleted = content == null, pending = false, known = known)

    /** Apunta que [r] es ahora la fila [id] de este móvil. */
    private suspend fun received(r: ShareRecord, id: Long, before: SharedRow?) {
        val c = r.content!!
        val row = r.row(id, author = before?.author ?: r.author).copy(
            category = c.stringOrNull("category"), charge = c.stringOrNull("charge"), refund = c.stringOrNull("refund"),
            payer = before?.payer ?: dao.row(r.uid.substringBefore('@', missingDelimiterValue = ""))?.whoPays(), forWhom = before?.forWhom,
        ).withWho(c)
        dao.put(row.with(describe(r.kind, id, row)!!))
    }

    /** El mismo cambio que ya está aquí, pero recibido con la versión 5.2, que dejó fuera quién lo pagó y para quién es. */
    private suspend fun complete(row: SharedRow, r: ShareRecord): SharedRow {
        val c = r.content ?: return row
        if (row.deleted || r.changedAt != row.changedAt || r.changedBy != row.changedBy) return row
        val whole = row.withWho(c)
        if (whole == row) return row
        val now = describe(row.kind, row.localId, whole) ?: return row
        return whole.with(now).also { dao.put(it) }
    }

    private suspend fun receiveCategory(r: ShareRecord, row: SharedRow?) {
        val local = row?.takeIf { !it.deleted }?.let { categories.getById(it.localId) }
        val c = r.content
        if (c == null) {
            dao.put(r.row(row?.localId ?: 0))
            if (local != null) {
                categories.delete(local)
                // Si tenía otro identificador, los demás tienen que saber que también se ha borrado
                dao.rowsOf(CATEGORY, local.id).filter { !it.deleted }.forEach { dao.put(it.changed(r.changedAt).copy(deleted = true)) }
            }
            return
        }
        // Dos con el mismo nombre son la misma: se han creado (o se les ha puesto ese nombre) a la vez en dos móviles.
        // Se juntan en una con los dos identificadores, y de cómo es vale lo más reciente
        val twin = categories.getAll().firstOrNull { it.id != local?.id && it.isIncome == c.optBoolean("income") && it.name.equals(c.getString("name"), ignoreCase = true) }
        val newer = twin?.let { t -> dao.rowsOf(CATEGORY, t.id).filter { !it.deleted && !r.wins(it) }.maxWithOrNull(compareBy({ it.changedAt }, { it.changedBy })) }
        val content = if (newer != null) twin.content() else c
        if (local != null && twin != null) join(twin, into = local)
        val category = (local ?: twin ?: Category(id = revived(row) { categories.getById(it) }, name = "", emoji = "", colorHex = "")).with(content)
        val id = save(category, r.uid)
        val known = summary(categories.getById(id)!!.content())
        // Si aquí no ha quedado como llegó (ha habido que cambiarle el nombre, o su gemela es más reciente), es un cambio de este móvil,
        // y los demás tienen que saberlo. Lo mismo con sus otros identificadores. Nunca con la hora y el autor de otro cambio: habría
        // dos distintos con la misma marca y cada móvil se quedaría con uno
        val changed = known != summary(category.with(c).content())
        val at = if (changed) maxOf(r.changedAt, newer?.changedAt ?: 0) + 1 else r.changedAt
        dao.put(r.row(id, known, row?.author ?: r.author).copy(changedAt = at, changedBy = if (changed) me else r.changedBy, pending = changed))
        dao.rowsOf(CATEGORY, id).filter { it.uid != r.uid && !it.deleted && it.known != known }.forEach { dao.put(it.changed(at).copy(known = known)) }
        if (local == null) {
            dao.linkExpenses(r.uid, id)
            dao.linkCharges(r.uid, id)
        }
    }

    /** Pasa todo lo de [from] a [into], que se queda también con sus identificadores. */
    private suspend fun join(from: Category, into: Category) {
        categories.moveExpenses(from.id, into.id)
        categories.moveRecurring(from.id, into.id)
        categories.moveCustomRules(from.id, into.id)
        categories.moveMerchantRules(from.id, into.id)
        dao.rowsOf(CATEGORY, from.id).forEach { dao.put(it.copy(localId = into.id)) }
        categories.delete(from)
    }

    /**
     * Guarda la categoría y devuelve su id. Si una del otro tipo (de ingresos o de gastos) ya se llama igual, una de las
     * dos pasa a ser «… (2)»: la misma en todos los móviles, decida quien decida.
     */
    private suspend fun save(c: Category, uid: String): Long {
        val all = categories.getAll()
        // El nombre que ya tiene la que se renombra también le vale
        fun free(name: String, id: Long) = generateSequence(2) { it + 1 }.map { "$name ($it)" }.first { n -> all.none { it.id != id && it.name.equals(n, ignoreCase = true) } }
        val other = all.firstOrNull { it.id != c.id && it.name.equals(c.name, ignoreCase = true) }
        val otherRows = other?.let { dao.rowsOf(CATEGORY, it.id) }.orEmpty()
        val mine = if (other != null && otherRows.any { it.uid < uid }) c.copy(name = free(c.name, c.id)) else c
        if (other != null && mine === c) {
            val renamed = other.copy(name = free(other.name, other.id))
            categories.update(renamed)
            otherRows.filter { !it.deleted }.forEach { dao.put(it.changed(it.changedAt).copy(known = summary(renamed.content()))) }
        }
        return if (mine.id != 0L && categories.getById(mine.id) != null) mine.id.also { categories.update(mine) } else categories.insert(mine)
    }

    /** Al volver algo que aquí se había borrado, recupera su número: lo que se refería a él lo sigue encontrando. */
    private suspend fun revived(row: SharedRow?, find: suspend (Long) -> Any?): Long =
        row?.takeIf { it.deleted }?.localId?.takeIf { it != 0L && find(it) == null } ?: 0

    private suspend fun receiveCharge(r: ShareRecord, row: SharedRow?) {
        val local = row?.takeIf { !it.deleted }?.let { charges.getById(it.localId) }
        val c = r.content
        if (c == null) {
            local?.let { charges.delete(it) }
            dao.put(r.row(row?.localId ?: 0))
            return
        }
        val charge = (local ?: RecurringExpense(id = revived(row) { charges.getById(it) }, name = "", amountCents = 0, dayOfMonth = 1, nextDueEpochDay = 0))
            .with(c, categoryId(c.stringOrNull("category")))
        val id = if (local == null) charges.insert(charge) else local.id.also { charges.update(charge) }
        received(r, id, row)
        if (local == null) dao.linkPayments(r.uid, id)
    }

    /** El mismo cargo, pero allí ya va por una fecha posterior. */
    private suspend fun advance(row: SharedRow, r: ShareRecord) {
        val c = r.content ?: return
        if (row.deleted || r.changedAt != row.changedAt || r.changedBy != row.changedBy) return
        val local = charges.getById(row.localId) ?: return
        if (c.getLong("next") <= local.nextDueEpochDay) return
        charges.update(local.copy(nextDueEpochDay = c.getLong("next"), remainingCharges = c.longOrNull("left")?.toInt(), active = c.getBoolean("active")))
        dao.put(row.with(describe(RECURRING, local.id, row)!!))
    }

    private suspend fun receiveExpense(r: ShareRecord, row: SharedRow?): Expense? {
        val local = row?.takeIf { !it.deleted }?.let { expenses.getById(it.localId) }
        val c = r.content
        if (c == null) {
            local?.let { expenses.delete(it) }
            dao.put(r.row(row?.localId ?: 0))
            return null
        }
        val e = (local ?: Expense(id = revived(row) { expenses.getById(it) }, amountCents = 0, merchant = "", timestamp = 0))
            .with(c, categoryId(c.stringOrNull("category")), chargeId(c.stringOrNull("charge")), purchaseId(c.stringOrNull("refund")))
        val id = if (local == null) expenses.insert(e) else local.id.also { expenses.update(e) }
        received(r, id, row)
        if (local == null) dao.linkRefunds(r.uid, id)
        return e.copy(id = id).takeIf { row == null }
    }

    // ---------- Pagos de los cargos fijos ----------

    private suspend fun paymentUid(e: Expense): String? {
        if (e.source != ExpenseSource.RECURRING) return null
        val at = Instant.ofEpochMilli(e.timestamp).atZone(zone)
        // Los que se adelantan a mano llevan la hora a la que se hicieron: cada uno es un pago distinto
        if (at.toLocalTime() != Recurrence.CHARGE_TIME) return null
        return e.recurringId?.let { dao.uidOf(RECURRING, it) }?.let { sharedPaymentUid(it, at.toLocalDate()) }
    }

    private fun onlyAdvanced(before: JSONObject, now: JSONObject): Boolean {
        fun JSONObject.rest() = JSONObject(toString()).apply {
            remove("next"); remove("left"); remove("active")
            // Guardado con la versión 5.2
            if (!before.has("payer")) { remove("payer"); remove("for") }
        }.toString()
        val left = before.optInt("left", -1) to now.optInt("left", -1)
        return now.getLong("next") > before.getLong("next") && before.rest() == now.rest() &&
            (left == (-1 to -1) || (left.second in 0 until left.first)) && (before.getBoolean("active") == now.getBoolean("active") || left.second == 0)
    }

    // ---------- Personas y ajustes ----------

    suspend fun people(): List<SharedPerson> = peopleOf(dao.people())

    /** Quién ha apuntado cada movimiento (por su id), de los que no son míos. */
    suspend fun authorsOf(list: List<Expense>): Map<Long, SharedPerson> {
        val people = people().associateBy { it.id }
        return list.mapNotNull { e -> dao.rowsOf(EXPENSE, e.id).firstOrNull { it.author != me }?.let { people[it.author] }?.let { e.id to it } }.toMap()
    }

    /** Cómo te ven los demás. */
    suspend fun setMe(person: SharedPerson) = db.withTransaction {
        val known = contentOf(person).toString()
        val row = dao.row(me)
        if (row?.known != known) dao.put((row ?: SharedRow(me, PERSON, 0, 0, me, me)).changed(System.currentTimeMillis()).copy(known = known))
    }

    // ---------- Quién debe a quién ----------

    /** Empieza a llevar las cuentas (o deja de llevarlas), o cambia el reparto. Vale para todos. */
    suspend fun setSplitRules(rules: SplitRules) = put(SPLIT, SPLIT, contentOf(rules))

    /** [from] le ha pagado [cents] a [to]. */
    suspend fun settle(from: String, to: String, cents: Long, at: Long = System.currentTimeMillis()): Settlement =
        Settlement(newId(), from, to, cents, at).also { restoreSettlement(it) }

    suspend fun removeSettlement(id: String) = db.withTransaction {
        dao.row(id)?.takeIf { !it.deleted }?.let { dao.put(it.changed(System.currentTimeMillis()).copy(deleted = true)) }
    }

    suspend fun restoreSettlement(s: Settlement) = put(SETTLEMENT, s.id, JSONObject().put("from", s.from).put("to", s.to).put("amount", s.cents).put("at", s.at))

    private suspend fun put(kind: String, uid: String, content: JSONObject) = db.withTransaction {
        val row = dao.row(uid) ?: SharedRow(uid, kind, 0, 0, me, me)
        dao.put(row.changed(System.currentTimeMillis()).copy(deleted = false, known = content.toString()))
    }

    /** Quién ha pagado un gasto y para quién es (null = para todos). */
    suspend fun setPayer(expenseId: Long, payer: String, forWhom: String?) = setWho(EXPENSE, expenseId, payer, forWhom)

    /** Lo mismo para los pagos de un cargo fijo, desde ahora. */
    suspend fun setChargePayer(chargeId: Long, payer: String, forWhom: String?) = setWho(RECURRING, chargeId, payer, forWhom)

    private suspend fun setWho(kind: String, id: Long, payer: String, forWhom: String?) = db.withTransaction {
        // Lo recién apuntado aún no tiene su identificador
        collectHere()
        val row = dao.rowsOf(kind, id).firstOrNull { !it.deleted } ?: return@withTransaction
        if (row.whoPays() == payer && row.forWhom == forWhom) return@withTransaction
        val changed = row.changed(System.currentTimeMillis()).copy(payer = payer, forWhom = forWhom)
        dao.put(changed.with(describe(kind, id, changed)!!))
    }

    /** Presupuesto y periodo: los mismos para todos, porque las cuentas son de todos. */
    private fun settings() = JSONObject().put("budget", prefs.monthlyBudgetCents).put("startDay", prefs.periodStartDay)
        .put("rollover", prefs.rolloverEnabled).put("fixedDaily", prefs.fixedDailyBudget).put("currency", prefs.mainCurrency)

    private fun apply(c: JSONObject) {
        prefs.monthlyBudgetCents = c.getLong("budget")
        prefs.periodStartDay = c.getInt("startDay")
        prefs.rolloverEnabled = c.getBoolean("rollover")
        prefs.fixedDailyBudget = c.getBoolean("fixedDaily")
        prefs.mainCurrency = c.getString("currency")
    }

    // ---------- Qué se comparte de cada cosa ----------

    private fun Category.content() = JSONObject().put("name", name).put("emoji", emoji).put("color", colorHex).putOpt("limit", monthlyLimitCents)
        .put("order", sortOrder).putOpt("kind", kind).flag("income", isIncome).flag("hidden", hidden).flag("default", isDefault)

    private fun Category.with(c: JSONObject) = copy(
        name = c.getString("name"), emoji = c.getString("emoji"), colorHex = c.getString("color"), monthlyLimitCents = c.longOrNull("limit"),
        sortOrder = c.getInt("order"), kind = c.stringOrNull("kind"), isIncome = c.optBoolean("income"), hidden = c.optBoolean("hidden"), isDefault = c.optBoolean("default"),
    )

    private fun RecurringExpense.content(category: String?) = JSONObject().put("name", name).put("amount", amountCents)
        .putOpt("category", category).put("frequency", frequency.name).put("day", dayOfMonth)
        .put("weekdays", weekdays).put("note", note).flag("income", isIncome)
        .put("next", nextDueEpochDay).putOpt("left", remainingCharges).put("active", active)

    private fun RecurringExpense.with(c: JSONObject, category: Long?) = copy(
        name = c.getString("name"), amountCents = c.getLong("amount"), categoryId = category,
        frequency = runCatching { Frequency.valueOf(c.getString("frequency")) }.getOrDefault(Frequency.MONTHLY), dayOfMonth = c.getInt("day"),
        weekdays = c.getInt("weekdays"), note = c.getString("note"), isIncome = c.optBoolean("income"),
        nextDueEpochDay = c.getLong("next"), remainingCharges = c.longOrNull("left")?.toInt(), active = c.getBoolean("active"),
    )

    private fun Expense.content(category: String?, charge: String?, refund: String?) = JSONObject().put("amount", amountCents).put("merchant", merchant).put("note", note)
        .putOpt("category", category).put("at", timestamp).put("source", source.name).flag("income", isIncome)
        .putOpt("charge", charge).putOpt("currency", originalCurrency).putOpt("original", originalAmountCents).putOpt("refund", refund).putOpt("paidBack", paidBackAt)

    private fun Expense.with(c: JSONObject, category: Long?, charge: Long?, purchase: Long?) = copy(
        amountCents = c.getLong("amount"), merchant = c.getString("merchant"), note = c.getString("note"), categoryId = category,
        timestamp = c.getLong("at"), source = runCatching { ExpenseSource.valueOf(c.getString("source")) }.getOrDefault(ExpenseSource.MANUAL),
        isIncome = c.optBoolean("income"), recurringId = charge, originalCurrency = c.stringOrNull("currency"), originalAmountCents = c.longOrNull("original"),
        refundOf = purchase, paidBackAt = c.longOrNull("paidBack"),
    )

    private fun JSONObject.flag(name: String, value: Boolean) = apply { if (value) put(name, true) }
    private fun JSONObject.longOrNull(name: String) = if (has(name)) getLong(name) else null
    private fun JSONObject.stringOrNull(name: String) = if (has(name)) getString(name) else null

    /** Un resumen, que basta para saber si algo ha cambiado. */
    private fun summary(content: JSONObject): String = base64(MessageDigest.getInstance("SHA-256").digest(content.toString().toByteArray()).copyOf(12))

    companion object {
        /** Cómo se llama el perfil para quien lo compartió, si viene en [records]. */
        fun profileIn(records: List<ShareRecord>): Pair<String, String>? =
            records.lastOrNull { it.kind == PROFILE }?.content?.let { it.getString("name") to it.getString("emoji") }

        /** Cómo se llama quien compartió el perfil. */
        fun ownerIn(records: List<ShareRecord>): String? {
            val owner = records.lastOrNull { it.kind == PROFILE }?.author
            return records.lastOrNull { it.kind == PERSON && it.uid == owner }?.content?.getString("name")
        }

        /** Las personas, en el mismo orden en todos los móviles. */
        fun peopleOf(rows: List<SharedRow>): List<SharedPerson> = rows.sortedBy { it.uid }.mapIndexed { i, row ->
            val c = JSONObject(row.known)
            SharedPerson(row.uid, c.getString("name"), c.getString("emoji"), c.optBoolean("left"), i)
        }

        /** Cómo se reparte y lo ya saldado, de las filas de [SharedDao.observeBooks]. */
        fun rulesOf(rows: List<SharedRow>): SplitRules {
            val c = rows.firstOrNull { it.kind == SPLIT }?.let { JSONObject(it.known) } ?: return SplitRules(false, emptyList())
            val terms = c.getJSONArray("terms")
            return SplitRules(c.getBoolean("on"), (0 until terms.length()).map { terms.getJSONObject(it) }.map { t ->
                val parts = t.getJSONObject("parts")
                SplitTerms(t.getLong("from"), parts.keys().asSequence().associateWith { parts.getInt(it) })
            })
        }

        fun settlementsOf(rows: List<SharedRow>): List<Settlement> = rows.filter { it.kind == SETTLEMENT }.map { row ->
            val c = JSONObject(row.known)
            Settlement(row.uid, c.getString("from"), c.getString("to"), c.getLong("amount"), c.getLong("at"))
        }

        private fun contentOf(rules: SplitRules) = JSONObject().put("on", rules.on).put("terms", JSONArray().apply {
            rules.terms.forEach { t -> put(JSONObject().put("from", t.from).put("parts", JSONObject().apply { t.parts.toSortedMap().forEach { (id, part) -> put(id, part) } })) }
        })

        private fun contentOf(p: SharedPerson) = JSONObject().put("name", p.name).put("emoji", p.emoji).apply { if (p.left) put("left", true) }

        /** Lo que ven los demás cuando alguien deja de compartir: sigue su nombre, pero ya no está. */
        fun farewell(me: SharedPerson) = ShareRecord(PERSON, me.id, System.currentTimeMillis(), me.id, me.id, contentOf(me.copy(left = true)))

        private val TABLES = mapOf("categories" to CATEGORY, "recurring_expenses" to RECURRING, "expenses" to EXPENSE)
        private val ORDER = listOf(SETTINGS, PROFILE, PERSON, CATEGORY, RECURRING, EXPENSE, SPLIT, SETTLEMENT)
        private val random = SecureRandom()

        private fun order(kind: String) = ORDER.indexOf(kind)
        private fun base64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

        /** Identificador nuevo para una cosa o para un móvil. */
        fun newId(): String = base64(ByteArray(12).also(random::nextBytes))
    }
}
