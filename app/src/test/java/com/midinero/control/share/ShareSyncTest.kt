package com.midinero.control.share

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.midinero.control.MiDineroApp
import com.midinero.control.TestApp
import com.midinero.control.data.AllProfilesBackup
import com.midinero.control.data.AppDatabase
import com.midinero.control.data.AppPrefs
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseRepository
import com.midinero.control.data.Profile
import com.midinero.control.data.Profiles
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** La app de verdad contra un servidor de mentira; al otro lado, Ana con otro móvil. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = TestApp::class)
class ShareSyncTest {
    private val app: MiDineroApp = ApplicationProvider.getApplicationContext()
    private val server = FakeShareServer()

    /** El móvil de Ana: habla con el servidor igual que la app. */
    private inner class Ana {
        private val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = ExpenseRepository(db, app, AppPrefs(app, "ana"))
        val shared = SharedData(db, AppPrefs(app, "ana"), "movil-ana")
        lateinit var key: ShareKey
        private val api get() = ShareApi(key, "movil-ana")
        private var cursor = 0L

        suspend fun create(): String {
            key = ShareKey.create()
            repo.ensureDefaults()
            api.join(null, create = true)
            shared.start(Profile(3, "Casa", "👫")); shared.setMe(SharedPerson("movil-ana", "Ana", "👩"))
            sync()
            return key.code
        }

        suspend fun join(code: String) {
            key = ShareKey.parse(code)!!
            api.join(null, create = false)
            sync(); shared.install()
            shared.setMe(SharedPerson("movil-ana", "Ana", "👩")); sync()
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
            if (out.isNotEmpty()) { api.send(key.seal(SharePacket("movil-ana", out.map { it.record }).toBytes())); shared.sent(out) }
        }

        suspend fun send(raw: ByteArray) = api.send(raw)
        suspend fun merchants() = repo.exportBackup().expenses.map { it.merchant }.sorted()
        suspend fun add(merchant: String, cents: Long = 1_000) = repo.addExpense(expense(merchant, cents))
    }

    private val ana = Ana()

    private fun expense(merchant: String, cents: Long = 1_000) = Expense(amountCents = cents, merchant = merchant, timestamp = System.currentTimeMillis() - 60_000)
    private suspend fun mine(id: Int = Profiles.current): List<String> =
        (if (id == Profiles.current) app.repository.exportBackup() else AllProfilesBackup.withProfile(app, id) { it.exportBackup() }).expenses.map { it.merchant }.sorted()

    private fun problem(block: suspend () -> Unit): ShareProblem? = runBlocking { try { block(); null } catch (e: ShareException) { e.problem } }

    private val notifications get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        .filter { it.channelId == "shared_profile" }.map { it.extras.getString(Notification.EXTRA_TITLE) + " | " + it.extras.getCharSequence(Notification.EXTRA_TEXT) }

    @Before
    fun setUp() {
        ShareApi.base = server.url
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() { server.close(); ShareApi.base = "" }

    @Test
    fun compartirElPerfilAbiertoYVerLoQueApuntaElOtro() = runBlocking {
        app.repository.ensureDefaults()
        app.repository.addExpense(expense("Mercadona"))
        val code = ShareSync.create(app, Profiles.current, "Luis", "👨")
        ana.join(code)
        assertEquals(listOf("Mercadona"), ana.merchants())

        ana.add("Cine", 1_850)
        ana.sync()
        ShareSync.sync(app, Profiles.current)
        assertEquals(listOf("Cine", "Mercadona"), mine())
        assertEquals(listOf("👩 Ana · 👤 Personal | 18,50 € en Cine"), notifications.map { it.replace('\u00a0', ' ') })

        // Volver a compartir lo que ya se comparte da el mismo código
        assertEquals(code, ShareSync.create(app, Profiles.current, "Luis", "👨"))
        // Lo que ya tengo no se vuelve a avisar ni a mandar
        val before = server.requests.count { it == "POST packets" }
        ShareSync.sync(app, Profiles.current)
        assertEquals(before, server.requests.count { it == "POST packets" })
        assertEquals(1, notifications.size)
    }

    @Test
    fun unirseCreaUnPerfilConTodoLoDeAna() = runBlocking {
        ana.add("Mercadona")
        val code = ana.create()
        repeat(4) { ana.add("Bar $it"); ana.sync() } // varios paquetes: hay que pedirlos en varias veces
        val casa = ShareSync.join(app, "Únete a mi perfil: $code", "Luis", "👨")
        assertEquals("Casa" to "👫", casa.name to casa.emoji)
        assertTrue(Profiles.features.value.profiles)
        assertEquals(listOf("Bar 0", "Bar 1", "Bar 2", "Bar 3", "Mercadona"), mine(casa.id))
        assertTrue("al unirse no se avisa de todo lo viejo", notifications.isEmpty())
        assertTrue(mine().isEmpty())

        ana.sync()
        assertEquals(listOf("Ana", "Luis"), ana.shared.people().map { it.name }.sorted())
        // Unirse otra vez no crea otro perfil
        assertEquals(casa.id, ShareSync.join(app, code, "Luis", "👨").id)
        assertEquals(2, Profiles.list(app).size)

        // Y lo que apunto en él le llega
        AllProfilesBackup.withProfile(app, casa.id) { it.addExpense(expense("Lidl")) }
        ShareSync.sync(app, casa.id)
        ana.sync()
        assertTrue("Lidl" in ana.merchants())
    }

    @Test
    fun siNoSePuedeUnirDicePorQueYNoDejaNadaAMedias() {
        val code = runBlocking { ana.create() }
        assertEquals(ShareProblem.BAD_CODE, problem { ShareSync.join(app, "hola", "Luis", "👨") })
        assertEquals(ShareProblem.NOT_FOUND, problem { ShareSync.join(app, ShareKey.create().code, "Luis", "👨") })
        server.down = true
        assertEquals(ShareProblem.OTHER, problem { ShareSync.join(app, code, "Luis", "👨") })
        assertEquals(ShareProblem.OTHER, problem { ShareSync.create(app, Profiles.current, "Luis", "👨") })
        server.down = false
        server.fill(ana.key)
        assertEquals(ShareProblem.FULL, problem { ShareSync.join(app, code, "Luis", "👨") })
        server.close()
        assertEquals(ShareProblem.NO_INTERNET, problem { ShareSync.join(app, code, "Luis", "👨") })
        assertEquals(1, Profiles.list(app).size)
        assertNull(app.prefs.shareCode)
    }

    @Test
    fun loApuntadoSinConexionSeMandaCuandoVuelve() = runBlocking {
        ana.join(ShareSync.create(app, Profiles.current, "Luis", "👨"))
        server.down = true
        app.repository.addExpense(expense("Mercadona"))
        assertEquals(ShareProblem.OTHER, problem { ShareSync.sync(app, Profiles.current) })
        app.repository.addExpense(expense("Lidl"))
        server.down = false
        ShareSync.sync(app, Profiles.current)
        ana.sync()
        assertEquals(listOf("Lidl", "Mercadona"), ana.merchants())
    }

    @Test
    fun siElServidorOlvidaElGrupoSeVuelveACrearYNoSePierdeNada() = runBlocking {
        app.repository.addExpense(expense("Mercadona"))
        ana.join(ShareSync.create(app, Profiles.current, "Luis", "👨"))
        ana.add("Cine"); ana.sync()
        ShareSync.sync(app, Profiles.current)
        server.forgetAll()
        app.repository.addExpense(expense("Lidl"))
        ShareSync.sync(app, Profiles.current)
        assertEquals(1, server.devices(ana.key))
        val eva = Ana().also { it.join(ana.key.code) }
        assertEquals(listOf("Cine", "Lidl", "Mercadona"), eva.merchants())
    }

    @Test
    fun siSeHaPerdidoAlgoSePideOtraVezALosDemas() = runBlocking {
        val code = ana.create()
        val casa = ShareSync.join(app, code, "Luis", "👨")
        ana.add("Cine"); ana.sync()
        server.prune() // pasan meses y el servidor ya no lo guarda
        ana.add("Lidl"); ana.sync()
        ShareSync.sync(app, casa.id)
        assertEquals(listOf("Lidl"), mine(casa.id))
        ana.sync()
        ShareSync.sync(app, casa.id)
        assertEquals(listOf("Cine", "Lidl"), mine(casa.id))
    }

    @Test
    fun unPerfilConAnosDeMovimientosCabeEnVariosPaquetes() = runBlocking {
        val many = (1..2_500).map { expense("Comercio con un nombre largo $it", 100L + it * 7).copy(note = "nota ${it * 7919}") }
        app.repository.ensureDefaults()
        many.forEach { app.repository.addExpense(it) }
        val code = ShareSync.create(app, Profiles.current, "Luis", "👨")
        assertTrue(server.biggest() <= 128 * 1024)
        ana.join(code)
        assertEquals(2_500, ana.merchants().size)
    }

    @Test
    fun loDeUnaVersionMasNuevaEsperaAQueSeActualice() = runBlocking {
        ana.join(ShareSync.create(app, Profiles.current, "Luis", "👨"))
        ShareSync.sync(app, Profiles.current)
        val cursor = app.prefs.shareCursor
        ana.send(byteArrayOf(9) + ByteArray(40))
        assertEquals(ShareProblem.OLD_APP, problem { ShareSync.sync(app, Profiles.current) })
        assertEquals(cursor, app.prefs.shareCursor)
        // Uno estropeado, en cambio, se salta
        server.prune()
        ana.send(byteArrayOf(1) + ByteArray(40))
        ana.add("Cine"); ana.sync()
        ShareSync.sync(app, Profiles.current)
        assertEquals(listOf("Cine"), mine())
    }

    @Test
    fun alDejarDeCompartirCadaUnoSeQuedaConLoSuyo() = runBlocking {
        app.repository.addExpense(expense("Mercadona"))
        ana.join(ShareSync.create(app, Profiles.current, "Luis", "👨"))
        app.repository.addExpense(expense("Lidl"))
        val (code, device) = app.prefs.shareCode!! to app.prefs.shareDevice
        ShareSync.leave(app, Profiles.current)
        assertNull(app.prefs.shareCode)
        assertEquals(1, WorkManager.getInstance(app).getWorkInfosByTag(ShareWorker.Goodbye::class.java.name).get().size)
        ShareSync.goodbye(code, device, SharedPerson(device, "Luis", "👨"))
        ana.sync()
        // Lo último que apunté sí le llega, y ve que ya no estoy
        assertEquals(listOf("Lidl", "Mercadona"), ana.merchants())
        assertTrue(ana.shared.people().single { it.name == "Luis" }.left)
        assertEquals(1, server.devices(ana.key))

        app.repository.addExpense(expense("Solo mío"))
        ShareSync.sync(app, Profiles.current)
        ana.sync()
        assertFalse("Solo mío" in ana.merchants())
        assertEquals(listOf("Lidl", "Mercadona", "Solo mío"), mine())
    }

    @Test
    fun borrarTodoAquiNoLeBorraNadaALosDemas() = runBlocking {
        app.repository.addExpense(expense("Mercadona"))
        ana.join(ShareSync.create(app, Profiles.current, "Luis", "👨"))
        val backup = app.repository.exportBackup()
        app.repository.deleteAllData()
        assertNull(app.prefs.shareCode)
        ShareSync.sync(app, Profiles.current)
        app.repository.restoreBackup(backup)
        ana.sync()
        assertEquals(listOf("Mercadona"), ana.merchants())
    }

    @Test
    fun sinCompartirNoSeUsaInternet() = runBlocking {
        app.repository.addExpense(expense("Mercadona"))
        ShareSync.sync(app, Profiles.current)
        ShareWorker.soon(app)
        ShareWorker.schedule(app)
        assertTrue(server.requests.isEmpty())
        assertTrue(WorkManager.getInstance(app).getWorkInfosByTag(ShareWorker::class.java.name).get().none { !it.state.isFinished })
    }
}
