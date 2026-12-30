package com.midinero.control.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.midinero.control.domain.DetectionTrouble
import com.midinero.control.domain.PaymentApp
import com.midinero.control.domain.PaymentAppGroup
import com.midinero.control.domain.PaymentApps
import com.midinero.control.domain.TaughtKind
import com.midinero.control.domain.TaughtNotice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Lo que sabe la detección de pagos aparte de lo de serie, común a todos los perfiles: los avisos que se le han enseñado, las apps que
 * se han añadido a la lista y si sigue viva.
 */
object Detection {
    private const val STORE = "midinero_detection"

    /** Cada cuánto se anota que siguen llegando avisos: con saber la hora aproximada basta. */
    private const val BEAT_MS = 10 * 60_000L

    private val taughtMutable = MutableStateFlow<List<TaughtNotice>>(emptyList())
    val taught: StateFlow<List<TaughtNotice>> = taughtMutable

    private val appsMutable = MutableStateFlow<List<PaymentApp>>(emptyList())
    /** Las apps que has añadido tú. */
    val apps: StateFlow<List<PaymentApp>> = appsMutable

    private fun store(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE)

    fun load(context: Context) = store(context).let {
        taughtMutable.value = noticesOf(it.getString("taught", null))
        setApps(appsOf(it.getString("apps", null)))
        beat = it.getLong("last_notice", 0L)
    }

    // ---------- Avisos enseñados ----------

    fun teach(context: Context, notice: TaughtNotice) = saveTaught(context, taught.value + notice)
    fun forget(context: Context, id: String) = saveTaught(context, taught.value.filter { it.id != id })

    private fun saveTaught(context: Context, list: List<TaughtNotice>) {
        taughtMutable.value = list
        store(context).edit { putString("taught", noticesJson(list).toString()) }
    }

    // ---------- Apps añadidas ----------

    fun addApp(context: Context, packageName: String, name: String) {
        if (PaymentApps.all.none { it.packageName == packageName }) saveApps(context, apps.value + PaymentApp(packageName, name, PaymentAppGroup.BANKS))
    }

    /** La quita de la lista, con lo que se hubiera enseñado de ella. */
    fun removeApp(context: Context, packageName: String) {
        saveApps(context, apps.value.filter { it.packageName != packageName })
        saveTaught(context, taught.value.filter { it.packageName != packageName })
    }

    /** Olvida todo: lo enseñado, las apps añadidas y si la detección ha estado viva. */
    fun clear(context: Context) {
        store(context).edit { clear() }
        load(context)
    }

    private fun saveApps(context: Context, list: List<PaymentApp>) {
        setApps(list)
        store(context).edit { putString("apps", appsJson(list).toString()) }
    }

    private fun setApps(list: List<PaymentApp>) {
        appsMutable.value = list
        PaymentApps.added = list
    }

    // ---------- Si sigue viva ----------

    @Volatile
    private var beat = 0L

    /** Cuándo pasó Android el último aviso, de la app que fuera. Solo se anota la hora. */
    val lastNoticeAt: Long get() = beat

    fun beat(context: Context, now: Long = System.currentTimeMillis()) {
        if (now - beat < BEAT_MS && now >= beat) return
        beat = now
        store(context).edit { putLong("last_notice", now) }
    }

    /** Si alguna vez tuvo permiso para leer avisos. */
    fun wasOn(context: Context): Boolean = store(context).getBoolean("was_on", false)

    /** Tiene permiso: si se vuelve a perder, habrá que avisar otra vez. */
    fun setOn(context: Context) {
        val store = store(context)
        val old = listOf("warned", "dismissed").filter { store.getString(it, "").orEmpty().startsWith(DetectionTrouble.NO_PERMISSION.name) }
        if (!wasOn(context) || old.isNotEmpty()) store.edit { putBoolean("was_on", true); old.forEach { remove(it) } }
    }

    /** De qué parón ya se ha avisado y cuál se ha dado por bueno. */
    fun warned(context: Context): String? = store(context).getString("warned", null)
    fun setWarned(context: Context, key: String) = store(context).edit { putString("warned", key) }
    fun dismissed(context: Context): String? = store(context).getString("dismissed", null)
    fun setDismissed(context: Context, key: String) = store(context).edit { putString("dismissed", key) }

    // ---------- Copias de seguridad ----------

    /** Lo enseñado y las apps añadidas; null si no hay nada. */
    fun toJson(): String? =
        if (taught.value.isEmpty() && apps.value.isEmpty()) null
        else JSONObject().put("taught", noticesJson(taught.value)).put("apps", appsJson(apps.value)).toString()

    /** Añade lo de una copia a lo que ya hubiera. */
    fun merge(context: Context, json: String) {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return
        appsOf(o.optJSONArray("apps")?.toString()).forEach { addApp(context, it.packageName, it.name) }
        val mine = taught.value.map { it.id }.toSet()
        val new = noticesOf(o.optJSONArray("taught")?.toString()).filter { it.id !in mine }
        if (new.isNotEmpty()) saveTaught(context, taught.value + new)
    }

    private fun noticesJson(list: List<TaughtNotice>) = JSONArray().apply {
        list.forEach { n ->
            put(
                JSONObject().put("id", n.id).put("package", n.packageName).put("app", n.app).put("title", n.title).put("text", n.text).put("kind", n.kind.name)
                    .put("amount", n.amount ?: -1).put("from", n.merchant?.first ?: -1).put("to", n.merchant?.last ?: -1).put("name", n.name),
            )
        }
    }

    private fun noticesOf(json: String?): List<TaughtNotice> = objects(json) { o ->
        TaughtNotice(
            o.getString("id"), o.getString("package"), o.getString("app"), o.getString("title"), o.getString("text"), TaughtKind.valueOf(o.getString("kind")),
            o.getInt("amount").takeIf { it >= 0 }, if (o.getInt("from") >= 0) o.getInt("from")..o.getInt("to") else null, o.getString("name"),
        )
    }

    private fun appsJson(list: List<PaymentApp>) = JSONArray().apply { list.forEach { put(JSONObject().put("package", it.packageName).put("name", it.name)) } }

    private fun appsOf(json: String?): List<PaymentApp> = objects(json) { PaymentApp(it.getString("package"), it.getString("name"), PaymentAppGroup.BANKS) }

    /** Lo que no se entienda (de una versión más nueva) se salta. */
    private fun <T> objects(json: String?, read: (JSONObject) -> T): List<T> {
        val array = json?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
        return (0 until array.length()).mapNotNull { i -> runCatching { read(array.getJSONObject(i)) }.getOrNull() }
    }
}
