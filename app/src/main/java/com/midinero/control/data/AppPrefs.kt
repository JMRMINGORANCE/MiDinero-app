package com.midinero.control.data

import android.content.Context
import com.midinero.control.domain.HomeLayout
import com.midinero.control.domain.PaymentApps
import com.midinero.control.domain.PaymentParser
import com.midinero.control.domain.PendingBizum
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Aviso de una app de pago que MiDinero no ha sabido interpretar. */
data class UnrecognizedNotification(
    val app: String, val title: String, val text: String, val time: Long,
    /** De qué app es, para enseñarle a leer los suyos. */
    val packageName: String = "",
)

/**
 * Preferencias sencillas de la app (SharedPreferences).
 * [changes] cambia con cada escritura para que la interfaz se refresque.
 */
class AppPrefs(context: Context, name: String = Profiles.prefsName(Profiles.current)) {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private fun edit(block: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        _changes.value++
    }

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(value) = edit { putBoolean("onboarding_done", value) }

    /** Lo que sobra de cada límite un mes se suma al del mes siguiente. */
    var rolloverEnabled: Boolean
        get() = prefs.getBoolean("rollover_enabled", false)
        set(value) = edit { putBoolean("rollover_enabled", value) }

    /** Presupuesto diario fijo: el del mes a partes iguales por día, y lo que sobra un día pasa al siguiente. */
    var fixedDailyBudget: Boolean
        get() = prefs.getBoolean("fixed_daily_budget", false)
        set(value) = edit { putBoolean("fixed_daily_budget", value) }

    /** Gastos marcados como «no es un duplicado». */
    var notDuplicates: Set<Long>
        get() = prefs.getStringSet("not_duplicates", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
        set(value) = edit { putStringSet("not_duplicates", value.map { it.toString() }.toSet()) }

    /** Ya se borraron las recargas de Revolut apuntadas solas por versiones anteriores. */
    var topUpsCleaned: Boolean
        get() = prefs.getBoolean("top_ups_cleaned", false)
        set(value) = edit { putBoolean("top_ups_cleaned", value) }

    /** Versión del catálogo de comercios ya aplicada a los gastos sin categoría (0 = nunca). */
    var merchantCatalogApplied: Int
        get() = prefs.getInt("merchant_catalog_applied", 0)
        set(value) = edit { putInt("merchant_catalog_applied", value) }

    var lastDetectionAt: Long
        get() = prefs.getLong("last_detection_at", 0L)
        set(value) = edit { putLong("last_detection_at", value) }

    /** Presupuesto total del mes (todas las categorías). 0 = sin presupuesto. */
    var monthlyBudgetCents: Long
        get() = prefs.getLong("monthly_budget", 0L)
        set(value) = edit { putLong("monthly_budget", value) }

    /** % del límite al que avisar antes de pasarse (0 = solo al superarlo). */
    var alertThreshold: Int
        get() = prefs.getInt("alert_threshold", 80)
        set(value) = edit { putInt("alert_threshold", value) }

    /** Orden de la lista de Actividad (0 = más recientes primero; ver ActivitySort). */
    var activitySort: Int
        get() = prefs.getInt("activity_sort", 0)
        set(value) = edit { putInt("activity_sort", value) }

    var weeklySummary: Boolean
        get() = prefs.getBoolean("weekly_summary", true)
        set(value) = edit { putBoolean("weekly_summary", value) }

    /** Semana (lunes, epochDay) del último resumen enviado. */
    var lastWeeklySummary: Long
        get() = prefs.getLong("last_weekly_summary", 0L)
        set(value) = edit { putLong("last_weekly_summary", value) }

    /** Al empezar el mes, avisar de cómo acabó el anterior. */
    var monthClosing: Boolean
        get() = prefs.getBoolean("month_closing", true)
        set(value) = edit { putBoolean("month_closing", value) }

    /** Último mes cuyo cierre ya se ha visto y último del que ya se ha avisado. */
    var closingSeen: YearMonth?
        get() = prefs.getString("closing_seen", null)?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        set(value) = edit { putString("closing_seen", value?.toString()) }

    var closingNotified: YearMonth?
        get() = prefs.getString("closing_notified", null)?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        set(value) = edit { putString("closing_notified", value?.toString()) }

    /** Día en que empieza el mes de gastos (1..28). */
    var periodStartDay: Int
        get() = prefs.getInt("period_start_day", 1)
        set(value) = edit { putInt("period_start_day", value.coerceIn(1, 28)) }

    /** Idioma: "system" (el del móvil), "es" o "en". */
    var language: String
        get() = prefs.getString("language", "system") ?: "system"
        set(value) = edit { putString("language", value) }

    /** "system", "light" o "dark". */
    var themeMode: String
        get() = prefs.getString("theme_mode", "system") ?: "system"
        set(value) = edit { putString("theme_mode", value) }

    /** En Inicio, las categorías del mes en lista en vez de en mosaico. */
    var categoriesAsList: Boolean
        get() = prefs.getBoolean("categories_as_list", false)
        set(value) = edit { putBoolean("categories_as_list", value) }

    /** Qué bloques se ven en Inicio y en qué orden. */
    var homeLayout: HomeLayout
        get() = HomeLayout.parse(prefs.getString("home_layout", null))
        set(value) = edit { if (value == HomeLayout.DEFAULT) remove("home_layout") else putString("home_layout", value.encode()) }

    var hideAmounts: Boolean
        get() = prefs.getBoolean("hide_amounts", false)
        set(value) = edit { putBoolean("hide_amounts", value) }

    /** Pedir huella / PIN del móvil al abrir la app. */
    var appLock: Boolean
        get() = prefs.getBoolean("app_lock", false)
        set(value) = edit { putBoolean("app_lock", value) }

    /** Ocultar el contenido en apps recientes y bloquear capturas. */
    var secureScreen: Boolean
        get() = prefs.getBoolean("secure_screen", false)
        set(value) = edit { putBoolean("secure_screen", value) }

    /** Avisar de cada pago detectado (si no, se apuntan en silencio salvo que falte la categoría). */
    var notifyDetected: Boolean
        get() = prefs.getBoolean("notify_detected", true)
        set(value) = edit { putBoolean("notify_detected", value) }

    /** Suscripciones sugeridas que el usuario ha descartado (clave de comercio). */
    var ignoredSubscriptions: Set<String>
        get() = prefs.getStringSet("ignored_subscriptions", emptySet())?.toSet() ?: emptySet()
        set(value) = edit { putStringSet("ignored_subscriptions", value) }

    /** Carpeta elegida para las copias automáticas (URI de árbol del selector de Android). */
    var autoBackupUri: String?
        get() = prefs.getString("auto_backup_uri", null)
        set(value) = edit { putString("auto_backup_uri", value) }

    /** Cada cuántos días hacer la copia automática (0 = desactivada). */
    var autoBackupDays: Int
        get() = prefs.getInt("auto_backup_days", 0)
        set(value) = edit { putInt("auto_backup_days", value) }

    /** Última copia guardada (manual o automática). */
    var lastBackupAt: Long
        get() = prefs.getLong("last_backup_at", 0L)
        set(value) = edit { putLong("last_backup_at", value) }

    /** Contraseña con la que se cifran las copias (manuales y automáticas). null = copias sin cifrar. */
    var backupPassword: String?
        get() = prefs.getString("backup_password", null)?.takeIf { it.isNotEmpty() }
        set(value) = edit { putString("backup_password", value?.takeIf { it.isNotEmpty() }) }

    var lastAutoBackupError: String?
        get() = prefs.getString("last_auto_backup_error", null)
        set(value) = edit { putString("last_auto_backup_error", value) }

    /** Pistas de uso que el usuario ya ha cerrado. */
    var dismissedHints: Set<String>
        get() = prefs.getStringSet("dismissed_hints", emptySet())?.toSet() ?: emptySet()
        set(value) = edit { putStringSet("dismissed_hints", value) }

    fun dismissHint(id: String) { dismissedHints = dismissedHints + id }

    /** Ids de recurrentes y metas de ejemplo (los gastos de ejemplo se marcan en rawText). */
    var demoIds: Set<String>
        get() = prefs.getStringSet("demo_ids", emptySet())?.toSet() ?: emptySet()
        set(value) = edit { putStringSet("demo_ids", value) }

    /** Últimas búsquedas en el historial (la más reciente primero). */
    var recentSearches: List<String>
        get() = prefs.getString("recent_searches", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        set(value) = edit { putString("recent_searches", value.joinToString("\n")) }

    /** Último cambio usado para [code] frente a la moneda principal (los del euro se guardan como antes). */
    private fun rateKey(code: String): String =
        if (mainCurrency == com.midinero.control.domain.Currencies.EUR) "rate_$code" else "rate_${mainCurrency}_$code"

    fun rateFor(code: String): Double? =
        prefs.getString(rateKey(code), null)?.toDoubleOrNull()

    fun setRate(code: String, rate: Double) = edit { putString(rateKey(code), rate.toString()) }

    /** Moneda principal: «EUR» (por defecto), «USD» o «MXN». */
    var mainCurrency: String
        get() = prefs.getString("main_currency", null)?.takeIf { it in com.midinero.control.domain.Currencies.mainChoices }
            ?: com.midinero.control.domain.Currencies.EUR
        set(value) {
            com.midinero.control.domain.Currencies.base = value
            edit { putString("main_currency", value) }
        }

    var enabledPaymentApps: Set<String>
        get() = prefs.getStringSet("payment_apps", null)?.toSet() ?: PaymentApps.defaultEnabled
        set(value) = edit { putStringSet("payment_apps", value) }

    fun setPaymentAppEnabled(packageName: String, enabled: Boolean) {
        enabledPaymentApps = if (enabled) enabledPaymentApps + packageName else enabledPaymentApps - packageName
    }

    val unrecognized: List<UnrecognizedNotification>
        get() = runCatching {
            val arr = JSONArray(prefs.getString("unrecognized", "[]"))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val app = o.optString("app")
                // Los guardados con versiones anteriores solo llevan el nombre
                UnrecognizedNotification(app, o.optString("title"), o.optString("text"), o.optLong("time"), o.optString("package").ifEmpty { PaymentApps.packageOf(app).orEmpty() })
            }
        }.getOrDefault(emptyList())

    private fun saveUnrecognized(list: List<UnrecognizedNotification>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("app", it.app).put("title", it.title).put("text", it.text).put("time", it.time).put("package", it.packageName)) }
        edit { putString("unrecognized", arr.toString()) }
    }

    /** Guarda los últimos 20 avisos no reconocidos (el más reciente primero). */
    fun addUnrecognized(n: UnrecognizedNotification) = saveUnrecognized((listOf(n.copy(title = n.title.take(200), text = n.text.take(400))) + unrecognized).take(20))

    fun clearUnrecognized() = edit { remove("unrecognized") }

    /** Quita un aviso de la lista (por ejemplo, tras apuntarlo a mano). */
    fun removeUnrecognized(n: UnrecognizedNotification) = saveUnrecognized(unrecognized.filterNot { it == n })

    // ---------- Perfil compartido ----------

    /** Código del grupo con el que se comparte este perfil (ver ShareKey); null = no se comparte. */
    var shareCode: String?
        get() = prefs.getString("share_code", null)
        set(value) = edit { putString("share_code", value) }

    /** Quién eres en el grupo: con esto firmas lo que apuntas. Sigue siendo el mismo si pasas a otro móvil. */
    var shareDevice: String
        get() = prefs.getString("share_device", null).orEmpty()
        set(value) = edit { putString("share_device", value) }

    // Lo que sigue cambia en cada sincronización y no se ve en ninguna pantalla que dependa de [changes]: no se avisa

    /** Último paquete recogido del servidor. */
    var shareCursor: Long
        get() = prefs.getLong("share_cursor", 0L)
        set(value) = prefs.edit().putLong("share_cursor", value).apply()

    /** Hasta dónde entiende lo que recibe: al subir de versión se pide a los demás que repitan lo que antes se dejaba pasar. */
    var shareFormat: Int
        get() = prefs.getInt("share_format", 1)
        set(value) = prefs.edit().putInt("share_format", value).apply()

    /** Se ha perdido algo: falta pedir a los demás que lo manden todo otra vez. */
    var shareAskAll: Boolean
        get() = prefs.getBoolean("share_ask_all", false)
        set(value) = prefs.edit().putBoolean("share_ask_all", value).apply()

    /** Última vez que se puso al día con el servidor. */
    var shareSyncedAt: Long
        get() = prefs.getLong("share_synced_at", 0L)
        set(value) = prefs.edit().putLong("share_synced_at", value).apply()

    /** Dónde sabe el servidor que recibe los avisos este móvil; null si no los recibe. */
    var sharePush: String?
        get() = prefs.getString("share_push", null)
        set(value) = prefs.edit().putString("share_push", value).apply()

    /** Si el servidor envía avisos (no lo hace mientras no tenga la cuenta de Firebase). */
    var shareAlerts: Boolean
        get() = prefs.getBoolean("share_alerts", false)
        set(value) = prefs.edit().putBoolean("share_alerts", value).apply()

    fun clearShare() = edit { for (key in listOf("share_code", "share_device", "share_cursor", "share_ask_all", "share_synced_at", "share_push", "share_alerts", "share_format")) remove(key) }

    /** Quita los avisos del último rato con ese importe: el pago del que hablaban ya se ha apuntado. */
    fun forgetUnrecognized(amountCents: Long, at: Long) = unrecognized
        .filter { at - it.time in 0..30 * 60_000L && PaymentParser.guessAmount("${it.title}\n${it.text}") == amountCents }
        .forEach(::removeUnrecognized)

    // ---------- Bizums recibidos ----------

    /** Bizums recibidos de los que aún no se ha dicho de qué gasto son, el más reciente primero. */
    var pendingBizums: List<PendingBizum>
        get() = runCatching {
            val arr = JSONArray(prefs.getString("pending_bizums", "[]"))
            (0 until arr.length()).map { arr.getJSONObject(it) }.map { o ->
                PendingBizum(
                    o.getString("id"), o.getLong("cents"), o.optString("from"), o.optString("concept"), o.getLong("time"), o.optBoolean("bizum", true),
                    o.optString("apps").split(' ').filter { it.isNotEmpty() }.toSet(),
                )
            }
        }.getOrDefault(emptyList())
        set(value) = edit {
            val arr = JSONArray()
            value.sortedByDescending { it.time }.take(30).forEach {
                arr.put(JSONObject().put("id", it.id).put("cents", it.amountCents).put("from", it.from).put("concept", it.concept).put("time", it.time).put("bizum", it.bizum).put("apps", it.apps.joinToString(" ")))
            }
            putString("pending_bizums", arr.toString())
        }

    // ---------- Retos de ahorro ----------

    var challenges: List<com.midinero.control.domain.Challenge>
        get() = runCatching { challengesFromJson(prefs.getString("challenges", "[]")!!) }.getOrDefault(emptyList())
        set(value) = edit { putString("challenges", challengesToJson(value)) }

    /** Logros ya avisados (para no repetir el aviso). */
    var notifiedAchievements: Set<String>
        get() = prefs.getStringSet("challenge_notified", emptySet())!!.toSet()
        set(value) = edit { putStringSet("challenge_notified", value.toList().takeLast(200).toSet()) }

    /** Método de pago para los gastos nuevos y los detectados; null = ninguno. */
    var defaultPaymentMethod: Long?
        get() = prefs.getLong("default_payment_method", -1L).takeIf { it > 0 }
        set(value) = edit { if (value == null) remove("default_payment_method") else putLong("default_payment_method", value) }

    /** Método de pago de los pagos detectados en cada app (paquete → método). */
    var paymentMethodApps: Map<String, Long>
        get() = runCatching {
            val o = JSONObject(prefs.getString("payment_method_apps", "{}") ?: "{}")
            o.keys().asSequence().associateWith { o.getLong(it) }
        }.getOrDefault(emptyMap())
        set(value) = edit { putString("payment_method_apps", JSONObject(value as Map<*, *>).toString()) }

    /** Vencimientos (seguros, ITV, aceite) de los que ya se ha avisado. */
    var notifiedReminders: Set<String>
        get() = prefs.getStringSet("due_notified", emptySet())!!.toSet()
        set(value) = edit { putStringSet("due_notified", value.toList().takeLast(300).toSet()) }

    companion object {
        fun challengesToJson(list: List<com.midinero.control.domain.Challenge>): String = JSONArray().apply {
            list.forEach { c ->
                put(JSONObject().put("id", c.id).put("type", c.type.name).put("target", c.target)
                    .put("categoryId", c.categoryId ?: JSONObject.NULL).put("createdAt", c.createdAt))
            }
        }.toString()

        fun challengesFromJson(text: String): List<com.midinero.control.domain.Challenge> {
            val arr = JSONArray(text)
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val type = runCatching { com.midinero.control.domain.ChallengeType.valueOf(o.getString("type")) }.getOrNull() ?: return@mapNotNull null
                com.midinero.control.domain.Challenge(
                    id = o.getString("id"), type = type, target = o.getLong("target"),
                    categoryId = if (o.isNull("categoryId")) null else o.optLong("categoryId"),
                    createdAt = o.optLong("createdAt"),
                )
            }
        }
    }
}
