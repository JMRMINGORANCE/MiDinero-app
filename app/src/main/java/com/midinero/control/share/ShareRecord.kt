package com.midinero.control.share

import com.midinero.control.data.SharedRow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Un cambio en algo del perfil compartido, tal como viaja (cifrado) entre los móviles. [content] null = se ha borrado.
 * Se manda siempre entero, así que da igual recibirlo dos veces o en otro orden: vale el más reciente.
 */
data class ShareRecord(
    val kind: String,
    val uid: String,
    val changedAt: Long,
    val changedBy: String,
    val author: String,
    val content: JSONObject?,
) {
    /** Si este cambio es posterior al que ya hay aquí. A la misma hora decide el identificador, igual en todos los móviles. */
    fun wins(row: SharedRow): Boolean =
        changedAt > row.changedAt || (changedAt == row.changedAt && changedBy > row.changedBy)

    fun toJson(): JSONObject = JSONObject()
        .put("kind", kind).put("id", uid).put("at", changedAt).put("by", changedBy).put("author", author)
        .apply { content?.let { put("content", it) } }

    companion object {
        fun fromJson(o: JSONObject) = ShareRecord(
            kind = o.getString("kind"), uid = o.getString("id"), changedAt = o.getLong("at"), changedBy = o.getString("by"),
            author = o.getString("author"), content = o.optJSONObject("content"),
        )
    }
}

/**
 * Lo que se deja en el buzón de una vez. Con [askAll], quien lo recibe vuelve a mandar todo lo que tiene: lo pide un
 * móvil que se ha perdido algo.
 */
class SharePacket(val from: String, val records: List<ShareRecord>, val askAll: Boolean = false) {
    fun toBytes(): ByteArray = JSONObject()
        .put("v", VERSION).put("from", from)
        .put("records", JSONArray().apply { records.forEach { put(it.toJson()) } })
        .apply { if (askAll) put("askAll", true) }
        .toString().toByteArray()

    companion object {
        private const val VERSION = 1

        fun fromBytes(bytes: ByteArray): SharePacket {
            val o = JSONObject(String(bytes))
            if (o.getInt("v") > VERSION) throw NewerVersionException()
            val list = o.getJSONArray("records")
            return SharePacket(o.getString("from"), (0 until list.length()).map { ShareRecord.fromJson(list.getJSONObject(it)) }, o.optBoolean("askAll"))
        }
    }
}
