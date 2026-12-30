package com.midinero.control.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.midinero.control.domain.SharedExpense
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

// Lo que necesita un perfil compartido para entenderse con los otros móviles. En los demás perfiles, estas tablas están vacías.

/**
 * Algo del perfil compartido: su identificador común ([uid], el mismo en todos los móviles) y su último cambio. (v18)
 * Una categoría puede tener dos: si dos personas crean la misma a la vez, son una sola con los dos identificadores.
 */
@Entity(tableName = "shared_rows", indices = [Index("kind", "localId")])
data class SharedRow(
    @PrimaryKey val uid: String,
    val kind: String,
    /** Id de la fila en este móvil; 0 en lo que no es una fila (personas y ajustes). */
    val localId: Long,
    val changedAt: Long,
    /** Móviles que lo cambiaron por última vez y que lo crearon. */
    val changedBy: String,
    val author: String,
    val deleted: Boolean = false,
    /** Falta contárselo a los demás. */
    val pending: Boolean = true,
    /** Lo que ya saben los demás (o su resumen), para no enviar cambios que solo importan en este móvil. */
    val known: String = "",
    /**
     * Identificadores de su categoría y de su cargo fijo. Se conservan aunque aquí falten (alguien los ha borrado, o aún no
     * han llegado): si aparecen, se vuelve a ellos.
     */
    val category: String? = null,
    val charge: String? = null,
    /** En lo que te devuelven, el identificador del gasto del que es: se recuerda igual que los anteriores. */
    val refund: String? = null,
    /** Quién lo ha pagado, si no es quien lo apuntó. En un cargo fijo, quién paga sus pagos. (v19) */
    val payer: String? = null,
    /** Para quién es; null = para todos (o, en lo que devuelven de un gasto, para los mismos que el gasto). En un cargo fijo, lo de sus pagos. (v19) */
    val forWhom: String? = null,
) {
    companion object {
        const val CATEGORY = "category"
        const val RECURRING = "recurring"
        const val EXPENSE = "expense"
        const val PERSON = "person"
        const val SETTINGS = "settings"
        const val PROFILE = "profile"
        /** Si se llevan las cuentas de quién debe a quién, y cómo se reparte. (v19) */
        const val SPLIT = "split"
        /** Alguien ha pagado a otro lo que le debía. (v19) */
        const val SETTLEMENT = "settlement"
    }
}

/** Una fila que ha cambiado en este móvil. Lo apuntan unos disparadores que solo tienen los perfiles compartidos. (v18) */
@Entity(tableName = "shared_marks", primaryKeys = ["kind", "localId"])
data class SharedMark(val kind: String, val localId: Long, val at: Long)

/** Quién ha apuntado un movimiento, quién lo ha pagado y para quién es (ver [SharedRow]). */
data class SharedAuthor(val expenseId: Long, val author: String, val payer: String?, val forWhom: String?)

/** Lo gastado por cada persona. */
data class SharedSpent(val author: String, val cents: Long)

/** Los pagos de un cargo fijo los apunta cada móvil por su cuenta: el de un mismo día lleva el mismo identificador en todos. */
fun sharedPaymentUid(charge: String, day: LocalDate): String = "$charge@${day.toEpochDay()}"

@Dao
interface SharedDao {
    @Query("SELECT * FROM shared_rows WHERE uid = :uid")
    suspend fun row(uid: String): SharedRow?

    @Query("SELECT * FROM shared_rows WHERE kind = :kind AND localId = :localId ORDER BY uid")
    suspend fun rowsOf(kind: String, localId: Long): List<SharedRow>

    /** El identificador común de una fila; si tiene dos, el mismo en todos los móviles. */
    @Query("SELECT MIN(uid) FROM shared_rows WHERE kind = :kind AND localId = :localId AND deleted = 0")
    suspend fun uidOf(kind: String, localId: Long): String?

    // Lo que se refería a una categoría o a un cargo fijo que acaba de llegar (o de volver)
    @Query("UPDATE expenses SET categoryId = :id WHERE id IN (SELECT localId FROM shared_rows WHERE kind = '${SharedRow.EXPENSE}' AND deleted = 0 AND category = :uid)")
    suspend fun linkExpenses(uid: String, id: Long)

    @Query("UPDATE recurring_expenses SET categoryId = :id WHERE id IN (SELECT localId FROM shared_rows WHERE kind = '${SharedRow.RECURRING}' AND deleted = 0 AND category = :uid)")
    suspend fun linkCharges(uid: String, id: Long)

    @Query("UPDATE expenses SET recurringId = :id WHERE id IN (SELECT localId FROM shared_rows WHERE kind = '${SharedRow.EXPENSE}' AND deleted = 0 AND charge = :uid)")
    suspend fun linkPayments(uid: String, id: Long)

    // Lo que devolvieron de un gasto que llega después
    @Query("UPDATE expenses SET refundOf = :id WHERE id IN (SELECT localId FROM shared_rows WHERE kind = '${SharedRow.EXPENSE}' AND deleted = 0 AND refund = :uid)")
    suspend fun linkRefunds(uid: String, id: Long)

    /** Si el pago del [day] del cargo fijo [chargeId] ya está apuntado (o alguien lo ha borrado), aquí o en otro móvil. */
    suspend fun alreadyLogged(chargeId: Long, day: LocalDate): Boolean = uidOf(SharedRow.RECURRING, chargeId)?.let { row(sharedPaymentUid(it, day)) } != null

    @Query("SELECT * FROM shared_rows WHERE pending = 1")
    suspend fun pending(): List<SharedRow>

    @Upsert
    suspend fun put(row: SharedRow)

    /** Ya lo tienen los demás, salvo que haya vuelto a cambiar mientras se enviaba. */
    @Query("UPDATE shared_rows SET pending = 0 WHERE uid = :uid AND changedAt = :changedAt AND known = :known")
    suspend fun sent(uid: String, changedAt: Long, known: String)

    @Query("UPDATE shared_rows SET pending = 1")
    suspend fun sendAllAgain()

    @Query("DELETE FROM shared_rows")
    suspend fun clearRows()

    @Query("SELECT * FROM shared_marks")
    suspend fun marks(): List<SharedMark>

    @Query("DELETE FROM shared_marks")
    suspend fun clearMarks()

    /** Cuántos cambios hay sin mirar o sin enviar. */
    @Query("SELECT (SELECT COUNT(*) FROM shared_marks) + (SELECT COUNT(*) FROM shared_rows WHERE pending = 1)")
    fun observeUnsent(): Flow<Int>

    @Query("SELECT * FROM shared_rows WHERE kind = '${SharedRow.PERSON}'")
    suspend fun people(): List<SharedRow>

    @Query("SELECT * FROM shared_rows WHERE kind = '${SharedRow.PERSON}'")
    fun observePeople(): Flow<List<SharedRow>>

    @Query("SELECT localId AS expenseId, author, payer, forWhom FROM shared_rows WHERE kind = '${SharedRow.EXPENSE}' AND deleted = 0")
    fun observeAuthors(): Flow<List<SharedAuthor>>

    @Query("SELECT localId AS expenseId, author, payer, forWhom FROM shared_rows WHERE kind = '${SharedRow.RECURRING}' AND deleted = 0")
    fun observeChargeAuthors(): Flow<List<SharedAuthor>>

    /** Lo que ha pagado cada persona entre dos fechas. */
    @Query(
        "SELECT COALESCE(r.payer, r.author) AS author, SUM(e.amountCents) AS cents FROM expenses e JOIN shared_rows r ON r.kind = '${SharedRow.EXPENSE}' AND r.localId = e.id AND r.deleted = 0 " +
            "WHERE e.isIncome = 0 AND e.timestamp >= :from AND e.timestamp < :to GROUP BY COALESCE(r.payer, r.author)"
    )
    fun observeSpentByAuthor(from: Long, to: Long): Flow<List<SharedSpent>>

    /** Los gastos con quién los ha pagado y para quién son. Lo que devuelven de un gasto es para los mismos que el gasto. */
    @Query(
        "SELECT e.amountCents AS cents, e.timestamp AS timestamp, COALESCE(r.payer, r.author) AS payer, COALESCE(r.forWhom, p.forWhom) AS forWhom FROM expenses e " +
            "JOIN shared_rows r ON r.kind = '${SharedRow.EXPENSE}' AND r.localId = e.id AND r.deleted = 0 " +
            "LEFT JOIN shared_rows p ON p.kind = '${SharedRow.EXPENSE}' AND p.localId = e.refundOf AND p.deleted = 0 WHERE e.isIncome = 0"
    )
    fun observeSharedExpenses(): Flow<List<SharedExpense>>

    @Query("SELECT * FROM shared_rows WHERE kind IN ('${SharedRow.SPLIT}', '${SharedRow.SETTLEMENT}') AND deleted = 0")
    fun observeBooks(): Flow<List<SharedRow>>
}
