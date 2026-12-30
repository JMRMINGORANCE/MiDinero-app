package com.midinero.control.share

import android.content.Context
import android.util.Log
import com.midinero.control.MiDineroApp
import com.midinero.control.data.AllProfilesBackup
import com.midinero.control.data.AppPrefs
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseRepository
import com.midinero.control.data.Profile
import com.midinero.control.data.Profiles
import com.midinero.control.domain.SharedBooks
import com.midinero.control.service.AppNotifications
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Por qué no se ha podido compartir, unirse o ponerse al día. */
enum class ShareProblem { NO_INTERNET, BAD_CODE, NOT_FOUND, FULL, OLD_APP, OTHER }

class ShareException(val problem: ShareProblem, cause: Throwable? = null) : IOException(problem.name, cause)

/**
 * Pone al día los perfiles compartidos: recoge lo que han dejado los demás móviles, lo junta con lo de aquí y deja lo que
 * ha cambiado en este. Se puede repetir las veces que haga falta y cortar en cualquier momento: sigue donde se quedó.
 */
object ShareSync {
    /**
     * El buzón de este móvil en el servidor para un perfil. Está en un fichero que la copia de Android no se lleva: así, un
     * móvil nuevo con los datos del viejo estrena el suyo, y le llega también lo que el viejo mandó después de la copia.
     */
    class Mailbox(context: Context, id: Int) {
        private val file = File(context.noBackupFilesDir, "share" + Profiles.suffix(id))
        val id: String? get() = file.takeIf { it.exists() }?.readText()
        fun use(box: String) = file.writeText(box)
        fun forget() { file.delete() }
    }

    /** Si este móvil aún no tiene buzón, el servidor dirá que no lo conoce, y entonces se entra (ver [receive]). */
    private fun api(context: Context, id: Int, key: ShareKey): ShareApi {
        val box = Mailbox(context, id)
        return ShareApi(key, box.id ?: SharedData.newId().also(box::use))
    }

    private const val TAG = "MiDinero"
    /** 2: quién ha pagado cada cosa, para quién es y las cuentas entre todos (5.3). */
    private const val FORMAT = 2
    /** Lo que admite el servidor en un paquete son 128 KB. */
    private const val MAX_PACKET = 120 * 1024
    private const val RECORDS_PER_PACKET = 400
    /** De lo que pasó hace más de unos días ya no se avisa (al volver de un viaje sin conexión, por ejemplo). */
    private const val NEWS_MS = 3L * 24 * 3600 * 1000

    // De uno en uno: dos sincronizaciones a la vez del mismo perfil solo harían el trabajo dos veces
    private val lock = Mutex()

    fun prefsOf(context: Context, id: Int): AppPrefs =
        if (id == Profiles.current) (context.applicationContext as MiDineroApp).prefs else AppPrefs(context, Profiles.prefsName(id))

    fun isShared(context: Context, id: Int): Boolean = prefsOf(context, id).shareCode != null

    fun sharedProfiles(context: Context): List<Profile> = Profiles.list(context).filter { isShared(context, it.id) }

    /** Empieza a compartir el perfil [id] con todo lo que tiene. Devuelve el código para los demás. */
    suspend fun create(context: Context, id: Int, name: String, emoji: String): String = lock.withLock {
        translating {
            val prefs = prefsOf(context, id)
            prefs.shareCode?.let { return@translating it }
            val key = ShareKey.create()
            val device = SharedData.newId()
            val box = SharedData.newId()
            ShareApi(key, box).join(push = null, create = true)
            Mailbox(context, id).use(box)
            val profile = Profiles.list(context).first { it.id == id }
            // Un perfil recién creado aún no tiene las categorías de serie: si no van ahora, cada móvil crearía las suyas
            repository(context, id) { it.ensureDefaults() }
            data(context, id, device) { it.start(profile); it.setMe(SharedPerson(device, name, emoji)) }
            prefs.shareDevice = device
            prefs.shareFormat = FORMAT
            prefs.shareCursor = 0
            prefs.shareCode = key.code
            send(context, id, prefs, key)
            key.code
        }
    }

    /** Se une al perfil compartido del [code]: lo descarga en un perfil nuevo de este móvil y lo devuelve. */
    suspend fun join(context: Context, code: String, name: String, emoji: String): Profile = lock.withLock {
        translating {
            val key = ShareKey.parse(code) ?: throw ShareException(ShareProblem.BAD_CODE)
            // Ya está en este móvil
            sharedProfiles(context).firstOrNull { prefsOf(context, it.id).shareCode == key.code }?.let { return@translating it }
            val device = SharedData.newId()
            val box = SharedData.newId()
            val api = ShareApi(key, box)
            api.join(push = null, create = false)
            // Se recoge todo antes de crear el perfil: si algo falla, no queda uno a medias
            val records = mutableListOf<ShareRecord>()
            var cursor = 0L
            var gap = false
            do {
                val reply = api.read(cursor)
                records += reply.packets.mapNotNull { open(key, it) }.flatMap { it.records }
                gap = gap || reply.gap
                cursor = reply.last
            } while (reply.more)
            val (title, icon) = SharedData.profileIn(records) ?: ("" to "👫")
            if (!Profiles.features.value.profiles) Profiles.setFeatures(context, Profiles.features.value.copy(profiles = true))
            val profile = Profiles.create(context, freeName(context, title, SharedData.ownerIn(records)), icon)
            Mailbox(context, profile.id).use(box)
            data(context, profile.id, device) { it.receive(records); it.install(); it.setMe(SharedPerson(device, name, emoji)) }
            val prefs = prefsOf(context, profile.id)
            prefs.shareDevice = device
            prefs.shareFormat = FORMAT
            prefs.shareCursor = cursor
            prefs.shareAskAll = gap || records.isEmpty()
            prefs.shareSyncedAt = System.currentTimeMillis()
            prefs.shareCode = key.code
            send(context, profile.id, prefs, key)
            profile
        }
    }

    /** Lo que se enseña de un perfil compartido: el código para invitar, quién está, lo gastado este mes por cada uno y las cuentas entre todos. */
    class Info(val code: String, val me: String, val people: List<SharedPerson>, val spent: Map<String, Long>, val syncedAt: Long, val books: SharedBooks)

    /** null si no se comparte. */
    suspend fun info(context: Context, id: Int): Info? {
        val prefs = prefsOf(context, id)
        val code = prefs.shareCode ?: return null
        val month = com.midinero.control.domain.currentPeriod()
        return repository(context, id) { repo ->
            // Tú primero
            val people = repo.people.first().sortedBy { if (it.id == prefs.shareDevice) "" else it.name.lowercase() }
            Info(code, prefs.shareDevice, people, repo.spentByPerson(month).first(), prefs.shareSyncedAt, repo.books.first())
        }
    }

    /** Cambia algo de las cuentas de un perfil, esté abierto o no, y lo cuenta a los demás en cuanto se pueda. */
    suspend fun edit(context: Context, id: Int, block: suspend (SharedData) -> Unit) {
        val prefs = prefsOf(context, id)
        if (prefs.shareCode == null) return
        data(context, id, prefs.shareDevice, block)
        ShareWorker.soon(context)
    }

    /** Pone al día un perfil. No hace nada si no se comparte. */
    suspend fun sync(context: Context, id: Int) = lock.withLock {
        translating {
            val prefs = prefsOf(context, id)
            val key = prefs.shareCode?.let(ShareKey::parse) ?: return@translating
            if (prefs.shareFormat < FORMAT) { prefs.shareAskAll = true; prefs.shareFormat = FORMAT }
            // Lo de aquí, antes de salir a la red: sin conexión también entra en las cuentas entre todos
            data(context, id, prefs.shareDevice) { it.collect() }
            val news = receive(context, id, prefs, key)
            send(context, id, prefs, key)
            prefs.shareSyncedAt = System.currentTimeMillis()
            tell(context, id, prefs, news)
            askForAlerts(context, id, prefs, key)
        }
    }

    /** Pone al día todos los perfiles compartidos. Devuelve false si ha fallado algo que otro intento puede arreglar. */
    suspend fun syncAll(context: Context): Boolean {
        var done = true
        for (p in sharedProfiles(context)) {
            try {
                sync(context, p.id)
            } catch (e: ShareException) {
                Log.w(TAG, "No se ha podido poner al día ${p.id}", e)
                if (e.problem == ShareProblem.NO_INTERNET || e.problem == ShareProblem.OTHER) done = false
            }
        }
        return done
    }

    /** Dice al servidor dónde avisar a este móvil, la primera vez y cada vez que cambia. */
    private suspend fun askForAlerts(context: Context, id: Int, prefs: AppPrefs, key: ShareKey) {
        val token = SharePush.token(context) ?: return
        if (token == prefs.sharePush) return
        api(context, id, key).join(push = token, create = false)
        prefs.sharePush = token
        ShareWorker.schedule(context)
    }

    /** Deja de compartir. Los datos se quedan en este móvil y también en los demás. */
    suspend fun leave(context: Context, id: Int) = lock.withLock {
        val prefs = prefsOf(context, id)
        val key = prefs.shareCode?.let(ShareKey::parse) ?: return@withLock
        try {
            send(context, id, prefs, key)
        } catch (e: IOException) {
            Log.w(TAG, "Lo último que se cambió aquí no llegará a los demás", e)
        }
        repository(context, id) { it.stopSharing(id) }
    }

    /** Se despide de los demás y sale del grupo. Se hace aparte (ver ShareWorker.Goodbye), porque puede no haber conexión. */
    suspend fun goodbye(code: String, box: String, me: SharedPerson?) {
        val key = ShareKey.parse(code) ?: return
        val api = ShareApi(key, box)
        try {
            if (me != null) api.send(key.seal(SharePacket(me.id, listOf(SharedData.farewell(me))).toBytes()))
            api.leave()
        } catch (e: ShareApi.Refused) {
            if (e.status != 404) throw e
        }
    }

    // ---------- Por dentro ----------

    private suspend fun receive(context: Context, id: Int, prefs: AppPrefs, key: ShareKey): List<Expense> {
        val api = api(context, id, key)
        val news = mutableListOf<Expense>()
        while (true) {
            val reply = try {
                api.read(prefs.shareCursor)
            } catch (e: ShareApi.Refused) {
                if (e.status != 404) throw e
                // Móvil nuevo, o hace meses que este no aparece, o el servidor borró el grupo porque nadie lo usaba: se
                // vuelve a entrar y se manda todo
                val last = api.join(push = null, create = true)
                prefs.sharePush = null
                if (last < prefs.shareCursor) prefs.shareCursor = 0
                data(context, id, prefs.shareDevice) { it.sendAllAgain() }
                api.read(prefs.shareCursor)
            }
            // Lo ha vuelto a crear otro: su numeración empieza de nuevo
            if (reply.last < prefs.shareCursor) { prefs.shareCursor = 0; continue }
            if (reply.gap) prefs.shareAskAll = true
            if (reply.alerts != prefs.shareAlerts) { prefs.shareAlerts = reply.alerts; ShareWorker.schedule(context) }
            val packets = reply.packets.mapNotNull { open(key, it) }
            if (packets.isNotEmpty()) news += data(context, id, prefs.shareDevice) { shared ->
                if (packets.any { it.askAll }) shared.sendAllAgain()
                shared.receive(packets.flatMap { it.records })
            }
            prefs.shareCursor = reply.last
            if (!reply.more) return news
        }
    }

    private suspend fun send(context: Context, id: Int, prefs: AppPrefs, key: ShareKey) {
        val api = api(context, id, key)
        val out = data(context, id, prefs.shareDevice) { it.collect(); it.outgoing() }
        for (chunk in out.chunked(RECORDS_PER_PACKET).flatMap { pack(key, prefs.shareDevice, it) }) {
            api.send(chunk.first)
            data(context, id, prefs.shareDevice) { it.sent(chunk.second) }
        }
        if (prefs.shareAskAll) {
            api.send(key.seal(SharePacket(prefs.shareDevice, emptyList(), askAll = true).toBytes()))
            prefs.shareAskAll = false
        }
    }

    /** Cifra los cambios; si no caben en un paquete, los reparte en varios. */
    private fun pack(key: ShareKey, device: String, list: List<SharedData.Outgoing>): List<Pair<ByteArray, List<SharedData.Outgoing>>> {
        val sealed = key.seal(SharePacket(device, list.map { it.record }).toBytes())
        if (sealed.size <= MAX_PACKET || list.size == 1) return listOf(sealed to list)
        val half = list.size / 2
        return pack(key, device, list.take(half)) + pack(key, device, list.drop(half))
    }

    /** Un paquete que no se puede leer se salta: esperar no lo va a arreglar. Si es de una versión más nueva, se para. */
    private fun open(key: ShareKey, sealed: ByteArray): SharePacket? = try {
        SharePacket.fromBytes(key.open(sealed))
    } catch (e: NewerVersionException) {
        throw ShareException(ShareProblem.OLD_APP, e)
    } catch (e: GeneralSecurityException) {
        Log.w(TAG, "Paquete ilegible", e); null
    } catch (e: org.json.JSONException) {
        Log.w(TAG, "Paquete ilegible", e); null
    }

    /** Los datos del perfil, solo mientras se usan: nunca abiertos mientras se espera a la red. */
    private suspend fun <T> data(context: Context, id: Int, device: String, block: suspend (SharedData) -> T): T =
        repository(context, id) { block(it.shared(device)) }

    private suspend fun <T> repository(context: Context, id: Int, block: suspend (ExpenseRepository) -> T): T =
        if (id == Profiles.current) block((context.applicationContext as MiDineroApp).repository) else AllProfilesBackup.withProfile(context, id, block)

    /** Avisa de lo que han apuntado los demás. */
    private suspend fun tell(context: Context, id: Int, prefs: AppPrefs, news: List<Expense>) {
        val recent = news.filter { it.timestamp > System.currentTimeMillis() - NEWS_MS }
        if (recent.isEmpty()) return
        // El límite y el presupuesto son de todos: también avisan con lo que gastan los demás
        if (id == Profiles.current) repository(context, id) { it.checkBudgets(recent) }
        val profile = Profiles.list(context).firstOrNull { it.id == id } ?: return
        val authors = data(context, id, prefs.shareDevice) { it.authorsOf(recent) }
        recent.groupBy { authors[it.id] }.forEach { (person, list) -> if (person != null) AppNotifications.sharedMovements(context, profile, person, list) }
    }

    /** Si ya hay un perfil que se llama así, se le añade quién lo comparte («Personal · Ana») o, si no, un número. */
    private fun freeName(context: Context, wanted: String, owner: String?): String {
        val base = wanted.ifBlank { com.midinero.control.domain.tr("Compartido", "Shared") }
        val taken = Profiles.list(context).map { it.name.lowercase() }
        val options = sequenceOf(base) + listOfNotNull(owner).map { "$base · $it" } + generateSequence(2) { it + 1 }.map { "$base $it" }
        return options.first { it.lowercase() !in taken }
    }

    private suspend fun <T> translating(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: ShareException) {
        throw e
    } catch (e: ShareApi.Refused) {
        throw ShareException(when (e.status) { 404 -> ShareProblem.NOT_FOUND; 403 -> ShareProblem.BAD_CODE; 409 -> ShareProblem.FULL; else -> ShareProblem.OTHER }, e)
    } catch (e: IOException) {
        throw ShareException(ShareProblem.NO_INTERNET, e)
    }
}
