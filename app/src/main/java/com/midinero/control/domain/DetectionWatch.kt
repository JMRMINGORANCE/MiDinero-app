package com.midinero.control.domain

/** Por qué puede que ya no se estén apuntando los pagos solos. */
enum class DetectionTrouble {
    /** Android ya no deja leer los avisos, y antes sí. */
    NO_PERMISSION,

    /** Hay permiso, pero hace mucho que no llega ningún aviso, de ninguna app: el lector está parado. */
    SILENT,

    /** Llegan avisos, pero hace más de lo normal en ti que ninguno es de un pago. */
    NO_PAYMENTS,
}

/** Un parón. [since]: desde cuándo; con [kind] lo identifica, para avisar una sola vez de cada uno. */
data class DetectionStop(val kind: DetectionTrouble, val since: Long, /** El mayor hueco normal entre dos pagos, en días. */ val usualDays: Int = 0) {
    val key: String get() = "${kind.name}@$since"

    fun days(now: Long): Int = ((now - since) / DAY).toInt()

    fun title(): String = when (kind) {
        DetectionTrouble.NO_PERMISSION -> tr("La detección de pagos está apagada", "Payment detection is off")
        DetectionTrouble.SILENT -> tr("La detección de pagos se ha parado", "Payment detection has stopped")
        DetectionTrouble.NO_PAYMENTS -> tr("¿Sigues pagando con el móvil?", "Still paying with your phone?")
    }

    /** Qué pasa y qué se puede hacer. */
    fun explanation(now: Long = System.currentTimeMillis()): String = when (kind) {
        DetectionTrouble.NO_PERMISSION -> tr(
            "MiDinero ya no tiene acceso a las notificaciones, así que tus pagos no se apuntan solos. Si no se lo has quitado tú, vuelve a dárselo.",
            "MiDinero no longer has notification access, so your payments aren't being logged. If you didn't remove it yourself, grant it again.",
        )
        DetectionTrouble.SILENT -> tr(
            "Hace ${days(now).coerceAtLeast(1)} días que a MiDinero no le llega ningún aviso. Suele ser por el ahorro de batería: quítale las restricciones en Ajustes.",
            "MiDinero hasn't received any notification for ${days(now).coerceAtLeast(1)} days. It's usually battery saving: remove its restrictions in Settings.",
        )
        DetectionTrouble.NO_PAYMENTS -> tr(
            "Hace ${days(now)} días que no se detecta ningún pago, y tú no sueles estar más de $usualDays sin pagar con el móvil. Mira que tu app de pago siga activada en Ajustes y que te mande sus avisos.",
            "No payment has been detected for ${days(now)} days, and you don't usually go more than $usualDays without paying by phone. Check that your payment app is still on in Settings and that it sends you notifications.",
        )
    }

    companion object {
        const val DAY = 24 * 3_600_000L
    }
}

/** ¿Se ha parado la detección de pagos? Solo se dice cuando es raro de verdad en quien la usa: una falsa alarma cansa más que ayuda. */
object DetectionWatch {
    private const val HOUR = 3_600_000L

    /** Sin un solo aviso de ninguna app en este tiempo, el lector no está recibiendo nada. */
    private const val SILENCE = 36 * HOUR

    /** Con menos pagos detectados no se sabe cada cuánto pagas. */
    private const val ENOUGH = 10

    /** Cuánto hacia atrás se mira para saberlo. */
    const val HISTORY = 90 * DetectionStop.DAY

    /**
     * [detections]: cuándo se detectaron los pagos de los últimos 90 días. [lastNotice]: cuándo llegó el último aviso de cualquier app
     * (0 si aún no se sabe). [uptime]: cuánto lleva encendido el móvil, que apagado no recibe nada.
     */
    fun check(now: Long, permission: Boolean, wasOn: Boolean, lastNotice: Long, uptime: Long, detections: List<Long>): DetectionStop? {
        if (!permission) return if (wasOn) DetectionStop(DetectionTrouble.NO_PERMISSION, 0) else null
        if (lastNotice in 1..now && now - lastNotice >= SILENCE && uptime >= SILENCE) return DetectionStop(DetectionTrouble.SILENT, lastNotice)
        val times = detections.filter { it in (now - HISTORY)..now }.sorted()
        if (times.size < ENOUGH) return null
        val longest = times.zipWithNext { a, b -> b - a }.max()
        val tooLong = maxOf(longest * 3 / 2, longest + 2 * DetectionStop.DAY, 4 * DetectionStop.DAY)
        return if (now - times.last() <= tooLong) null
        else DetectionStop(DetectionTrouble.NO_PAYMENTS, times.last(), ((longest + DetectionStop.DAY - 1) / DetectionStop.DAY).toInt())
    }
}
