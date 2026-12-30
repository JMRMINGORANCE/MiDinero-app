package com.midinero.control.share

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import org.json.JSONObject

/** El servidor de «server/», en pequeño y en memoria, para probar la app sin él. Hace lo mismo con las mismas respuestas. */
class FakeShareServer : AutoCloseable {
    private class Packet(val seq: Int, val device: String, val data: ByteArray)
    private class Group(val auth: String?) { val devices = sortedSetOf<String>(); val tokens = mutableMapOf<String, String>(); val packets = mutableListOf<Packet>(); var last = 0; var pruned = 0 }
    private class Answer(val status: Int, val body: ByteArray, val headers: Map<String, Any> = emptyMap())

    private val groups = mutableMapOf<String, Group>()
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val url get() = "http://127.0.0.1:${socket.localPort}"

    /** Si tiene la cuenta de Firebase para avisar. */
    @Volatile var alerts = false

    /** Como si se cayera. */
    @Volatile var down = false
    val requests: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

    private val worker = thread(isDaemon = true) { while (!socket.isClosed) runCatching { socket.accept().use(::serve) } }

    /** Espera a que deje de atender: hasta entonces, el sistema aún podría aceptar una conexión más. */
    override fun close() { socket.close(); worker.join(5_000) }

    private fun serve(s: Socket) {
        val input = s.getInputStream().buffered()
        fun line() = buildString { while (true) { val c = input.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) append(c.toChar()) } }
        val (method, path) = line().split(" ")
        val headers = generateSequence { line().ifEmpty { null } }.associate { it.substringBefore(":").lowercase() to it.substringAfter(":").trim() }
        val body = ByteArray(headers["content-length"]?.toInt() ?: 0).also { DataInputStream(input).readFully(it) }
        val r = if (down) error(503, "down") else synchronized(this) { handle(method, path, headers, body) }
        requests += "$method ${path.substringAfterLast('/').substringBefore('?')}"
        val head = mapOf("Content-Length" to r.body.size, "Connection" to "close") + r.headers
        s.getOutputStream().write(("HTTP/1.1 ${r.status} x\r\n" + head.entries.joinToString("") { "${it.key}: ${it.value}\r\n" } + "\r\n").toByteArray() + r.body)
    }

    private fun handle(method: String, path: String, headers: Map<String, String>, body: ByteArray): Answer {
        val (id, what) = path.removePrefix("/v1/groups/").substringBefore('?').split("/")
        val auth = headers["authorization"]
        val device = headers.getValue("x-device")
        val g = groups[id]
        if (g != null && g.auth != auth) return error(403, "forbidden")
        if (what == "device") {
            if (method == "DELETE") {
                g?.devices?.remove(device)
                if (g?.devices?.isEmpty() == true) groups.remove(id)
                return json(200)
            }
            if (g == null && !JSONObject(String(body)).getBoolean("create")) return error(404, "no_group")
            val group = g ?: Group(auth).also { groups[id] = it }
            if (device !in group.devices && group.devices.size >= 6) return error(409, "full")
            group.devices += device
            val push = JSONObject(String(body)).run { if (isNull("push")) null else getString("push") }
            if (push != null) group.tokens[device] = push else group.tokens.remove(device)
            return json(200, "last" to group.last)
        }
        if (g == null || device !in g.devices) return error(404, "not_member")
        if (method == "POST") {
            if (body.size > 128 * 1024) return error(413, "too_big")
            g.packets += Packet(++g.last, device, body)
            return json(201, "seq" to g.last)
        }
        val after = path.substringAfter("after=").toInt()
        val all = g.packets.filter { it.seq > after && it.device != device }
        // De dos en dos, para que la app tenga que pedir el resto
        val now = all.take(2)
        val more = all.size > now.size
        val out = ByteArrayOutputStream()
        DataOutputStream(out).run { now.forEach { writeInt(it.seq); writeInt(it.data.size); write(it.data) } }
        return Answer(200, out.toByteArray(), mapOf("X-Last" to if (more) now.last().seq else g.last, "X-More" to if (more) 1 else 0, "X-Gap" to if (after < g.pruned) 1 else 0, "X-Push" to if (alerts) 1 else 0))
    }

    private fun json(status: Int, vararg fields: Pair<String, Any>) = Answer(status, JSONObject(fields.toMap()).toString().toByteArray())
    private fun error(status: Int, reason: String) = json(status, "error" to reason)

    /** Borra lo que hay esperando, lo hayan recogido o no. */
    fun prune() = synchronized(this) { groups.values.forEach { it.packets.clear(); it.pruned = it.last } }

    /** Como si nadie lo hubiera usado en meses. */
    fun forgetAll() = synchronized(this) { groups.clear() }

    /** Dónde avisaría a cada móvil. */
    fun tokens(key: ShareKey): List<String> = synchronized(this) { groups[key.group]?.tokens?.values?.sorted().orEmpty() }

    fun devices(key: ShareKey): Int = synchronized(this) { groups[key.group]?.devices?.size ?: 0 }
    fun fill(key: ShareKey) = synchronized(this) { repeat(6) { groups.getValue(key.group).devices += "relleno-$it" } }
    fun biggest(): Int = synchronized(this) { groups.values.flatMap { it.packets }.maxOf { it.data.size } }
}
