package com.midinero.control.share

import android.content.Context
import androidx.room.Room
import com.midinero.control.data.AppDatabase
import com.midinero.control.data.AppPrefs
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseRepository
import com.midinero.control.data.Profile

/** El móvil de la otra persona, para los tests: tiene sus datos aparte y habla con el servidor igual que la app. */
class Partner(
    context: Context, private val id: String = "movil-ana", private val name: String = "Ana", private val emoji: String = "👩",
    private val box: String = id,
) {
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    val repo = ExpenseRepository(db, context, AppPrefs(context, id))
    val shared = SharedData(db, AppPrefs(context, id), id)
    lateinit var key: ShareKey
    private val api get() = ShareApi(key, box)
    private var cursor = 0L

    /** Comparte su perfil. Devuelve el código. */
    suspend fun create(): String {
        key = ShareKey.create()
        repo.ensureDefaults()
        api.join(null, create = true)
        shared.start(Profile(3, "Casa", "👫"))
        shared.setMe(SharedPerson(id, name, emoji))
        sync()
        return key.code
    }

    suspend fun join(code: String) {
        key = ShareKey.parse(code)!!
        api.join(null, create = false)
        sync()
        shared.install()
        shared.setMe(SharedPerson(id, name, emoji))
        sync()
    }

    suspend fun sync() {
        do {
            val r = api.read(cursor)
            val packets = r.packets.map { SharePacket.fromBytes(key.open(it)) }
            if (packets.any { it.askAll }) shared.sendAllAgain()
            shared.receive(packets.flatMap { it.records })
            cursor = r.last
        } while (r.more)
        shared.collect()
        val out = shared.outgoing()
        if (out.isNotEmpty()) { api.send(key.seal(SharePacket(id, out.map { it.record }).toBytes())); shared.sent(out) }
    }

    suspend fun send(raw: ByteArray) = api.send(raw)
    suspend fun merchants() = repo.exportBackup().expenses.map { it.merchant }.sorted()
    suspend fun add(merchant: String, cents: Long = 1_000, category: String? = null, at: Long = System.currentTimeMillis() - 60_000) = repo.addExpense(
        Expense(amountCents = cents, merchant = merchant, categoryId = category?.let { repo.categoryIdByName(it) }, timestamp = at),
    )
}
