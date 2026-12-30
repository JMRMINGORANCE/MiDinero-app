package com.midinero.control.share

import com.midinero.control.BuildConfig
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * El servidor de los perfiles compartidos (carpeta «server»): un buzón en el que cada móvil deja paquetes para los demás.
 * Solo ve paquetes cifrados. Es lo único de la app que usa Internet, y solo si se comparte algún perfil.
 */
class ShareApi(private val key: ShareKey, private val device: String) {

    /** El servidor ha respondido que no. [status] es el código HTTP. */
    class Refused(val status: Int, val reason: String) : IOException("$status $reason")

    /**
     * [last]: por dónde seguir. [more]: quedan más por pedir. [gap]: se han borrado algunos que este móvil no recogió.
     * [alerts]: el servidor avisa cuando hay algo nuevo.
     */
    class Reply(val packets: List<ByteArray>, val last: Long, val more: Boolean, val gap: Boolean, val alerts: Boolean)

    /** Entra en el grupo (con [create], creándolo si no existe) y dice a dónde mandar los avisos. Devuelve el último paquete. */
    suspend fun join(push: String?, create: Boolean): Long {
        val body = JSONObject().put("push", push ?: JSONObject.NULL).put("create", create)
        return JSONObject(String(call("PUT", "device", body.toString().toByteArray()).body)).getLong("last")
    }

    suspend fun leave() { call("DELETE", "device") }

    suspend fun send(packet: ByteArray) { call("POST", "packets", packet) }

    suspend fun read(after: Long): Reply {
        val r = call("GET", "packets?after=$after")
        val packets = buildList {
            val input = DataInputStream(ByteArrayInputStream(r.body))
            while (input.available() > 0) {
                input.readInt() // su número: basta con el último
                add(ByteArray(input.readInt()).also(input::readFully))
            }
        }
        return Reply(packets, r.header("X-Last").toLong(), r.header("X-More") == "1", r.header("X-Gap") == "1", r.header("X-Push") == "1")
    }

    private class Response(val body: ByteArray, private val headers: Map<String?, List<String>>) {
        fun header(name: String): String = headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.first() ?: throw IOException("Falta $name")
    }

    private suspend fun call(method: String, path: String, body: ByteArray? = null): Response = withContext(Dispatchers.IO) {
        val c = URL("$base/v1/groups/${key.group}/$path").openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.useCaches = false
            c.setRequestProperty("Authorization", "Bearer ${key.auth}")
            c.setRequestProperty("X-Device", device)
            // El de Android lleva el modelo del móvil, y el servidor no lo necesita
            c.setRequestProperty("User-Agent", "MiDinero")
            if (body != null) {
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.setRequestProperty("Content-Type", "application/octet-stream")
                c.outputStream.use { it.write(body) }
            }
            val status = c.responseCode
            if (status !in 200..299) {
                val reason = runCatching { JSONObject(c.errorStream.readBytes().decodeToString()).getString("error") }.getOrDefault("")
                throw Refused(status, reason)
            }
            Response(c.inputStream.use { it.readBytes() }, c.headerFields)
        } finally {
            c.disconnect()
        }
    }

    companion object {
        /** Dirección del servidor (midinero.share.url). Los tests ponen la suya. */
        var base: String = BuildConfig.SHARE_URL
            internal set

        /** Mientras no haya servidor, la app no ofrece compartir. */
        val available: Boolean get() = base.isNotEmpty()
    }
}
