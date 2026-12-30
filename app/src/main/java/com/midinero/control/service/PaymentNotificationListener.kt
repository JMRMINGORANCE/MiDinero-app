package com.midinero.control.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.midinero.control.MiDineroApp
import com.midinero.control.data.Detection
import com.midinero.control.data.Expense
import com.midinero.control.data.ExpenseRepository
import com.midinero.control.data.Profile
import com.midinero.control.data.Profiles
import com.midinero.control.data.UnrecognizedNotification
import com.midinero.control.domain.Bizum
import com.midinero.control.domain.MerchantCatalog
import com.midinero.control.domain.ParsedPayment
import com.midinero.control.domain.PaymentApps
import com.midinero.control.domain.PaymentParser
import com.midinero.control.domain.PendingBizum
import com.midinero.control.domain.TaughtNotice
import kotlinx.coroutines.launch
import java.security.MessageDigest

/**
 * Escucha las notificaciones de las apps de pago elegidas (Google Wallet por defecto) y registra los pagos.
 * El usuario tiene que concederle "Acceso a notificaciones" desde Ajustes de Android.
 * Solo se procesan notificaciones de esas apps; el resto se ignora sin leerse.
 */
class PaymentNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        // Que llegue cualquiera dice que el lector sigue vivo; de los que no son de tus apps de pago no se mira nada más
        Detection.beat(this)
        // Un fallo leyendo una notificación rara nunca debe tumbar el servicio.
        runCatching { handle(sbn) }
    }

    private fun handle(sbn: StatusBarNotification) {
        val app = applicationContext as MiDineroApp
        // Una app añadida que ya se ha quitado de la lista puede seguir marcada en los ajustes de otro perfil
        if (sbn.packageName !in app.prefs.enabledPaymentApps || !PaymentApps.isListed(sbn.packageName)) return
        val notification = sbn.notification ?: return
        // Los resúmenes de grupo repiten el texto de otra notificación, y las persistentes son "pago en curso".
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val sub = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        val body = listOfNotNull(text, sub).joinToString("\n")
        val postedAt = eventTime(sbn)
        val taught = TaughtNotice.read(Detection.taught.value, sbn.packageName, title.orEmpty(), body)

        // Te han hecho un Bizum: no es un gasto ni, casi nunca, un ingreso. Se pregunta de qué gasto es
        if (taught == null) Bizum.received(title, body, fromBizumApp = sbn.packageName == PaymentApps.BIZUM)?.let { b ->
            val pending = PendingBizum(notificationId(sbn, title.orEmpty(), body), b.amountCents, b.from, b.concept, postedAt, b.bizum, setOf(sbn.packageName))
            app.appScope.launch { if (app.repository.addReceivedBizum(pending)) app.prefs.lastDetectionAt = System.currentTimeMillis() }
            return
        }

        // Lo que se le ha enseñado manda sobre lo que sabe de serie
        val payment = taught ?: PaymentParser.parse(title, body)
        if (payment == null) {
            // Guardamos los avisos con importes que no entendemos, para poder revisarlos en Ajustes.
            if (PaymentParser.worthReviewing(title, body) && !TaughtNotice.ignored(Detection.taught.value, sbn.packageName, title.orEmpty(), body)) {
                app.prefs.addUnrecognized(
                    UnrecognizedNotification(PaymentApps.nameOf(sbn.packageName), title.orEmpty(), body, postedAt, sbn.packageName)
                )
            }
            return
        }
        // Una notificación que se actualiza (mismo key y mismo importe) es el mismo pago.
        val fingerprint = notificationId(sbn, title.orEmpty(), body)
        synchronized(recentKeys) {
            if (!recentKeys.add(fingerprint)) return
            if (recentKeys.size > 50) recentKeys.remove(recentKeys.first())
        }
        app.appScope.launch {
            try {
                log(app, payment, UnrecognizedNotification(PaymentApps.nameOf(sbn.packageName), title.orEmpty(), body, postedAt, sbn.packageName), "phone:$fingerprint")
            } catch (e: Exception) {
                // Si no se pudo guardar, que el mismo aviso pueda volver a intentarlo
                synchronized(recentKeys) { recentKeys.remove(fingerprint) }
                throw e
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Detection.setOn(this)
        Detection.beat(this)
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        // Algunos fabricantes desconectan el servicio; pedimos a Android que lo vuelva a conectar.
        NotificationListenerService.requestRebind(ComponentName(this, PaymentNotificationListener::class.java))
    }

    companion object {
        private val recentKeys = LinkedHashSet<String>()

        /**
         * Apunta un pago leído en el aviso [notice], con [eventId] para no repetirlo. Con perfiles, el de un comercio asignado a otro
         * perfil va a ese, aunque no esté abierto. Devuelve null si ya estaba.
         */
        suspend fun log(app: MiDineroApp, payment: ParsedPayment, notice: UnrecognizedNotification, eventId: String): Expense? {
            val raw = listOf(notice.app, notice.title, notice.text).joinToString(" | ")
            val target = if (Profiles.features.value.profiles) {
                Profiles.routeFor(app, payment.merchant, MerchantCatalog.displayName(payment.merchant))
                    ?.takeIf { it != Profiles.current }
                    ?.let { id -> Profiles.list(app).firstOrNull { it.id == id } }
            } else null
            suspend fun ExpenseRepository.add() = addDetectedPayment(payment, raw, notice.time, eventId, sourcePackage = notice.packageName, otherProfile = target)
            val saved = (if (target == null) app.repository.add() else addToOtherProfile(app, target) { it.add() }) ?: return null
            app.prefs.lastDetectionAt = System.currentTimeMillis()
            // «Autoriza la compra de 45,90 €» y luego la compra: lo primero ya no hay que revisarlo
            app.prefs.forgetUnrecognized(payment.amountCents, notice.time)
            return saved.first
        }

        /** Apunta un pago en otro perfil sin abrirlo. */
        suspend fun <T> addToOtherProfile(app: MiDineroApp, profile: Profile, block: suspend (ExpenseRepository) -> T): T =
            com.midinero.control.data.AllProfilesBackup.withProfile(app, profile.id, block)

        /** Hora del pago: la que indica el aviso si es razonable, si no la de publicación. */
        fun eventTime(sbn: StatusBarNotification): Long {
            val posted = sbn.postTime.takeIf { it > 0 } ?: System.currentTimeMillis()
            return sbn.notification?.`when`?.takeIf { it > 0 && it <= posted + 60_000 } ?: posted
        }

        /** Identificador estable de un aviso concreto, para no apuntarlo dos veces si llega repetido. */
        fun notificationId(sbn: StatusBarNotification, title: String, body: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest("${sbn.packageName}|${sbn.key}|${eventTime(sbn)}|$title|$body".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return false
            val me = ComponentName(context, PaymentNotificationListener::class.java)
            return flat.split(":").any { ComponentName.unflattenFromString(it) == me }
        }

        /** Reconecta el servicio si Android lo ha parado (p. ej. tras actualizar la app). */
        fun ensureConnected(context: Context) {
            if (!isEnabled(context)) return
            runCatching { NotificationListenerService.requestRebind(ComponentName(context, PaymentNotificationListener::class.java)) }
        }
    }
}

