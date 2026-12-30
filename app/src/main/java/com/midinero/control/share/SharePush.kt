package com.midinero.control.share

import android.content.Context
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.midinero.control.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Avisos entre los móviles que comparten un perfil, con Firebase. Cuando uno deja algo, el servidor manda a los demás un aviso
 * vacío y ellos lo recogen. Firebase solo se enciende al compartir; si no está configurado (app/google-services.json) o el móvil
 * no tiene Google Play, se mira si hay algo nuevo al abrir la app y cada 15 minutos.
 */
object SharePush {
    /** Dónde recibe este móvil los avisos; null si no puede. Los tests ponen el suyo. */
    internal var source: suspend (Context) -> String? = ::fromFirebase

    suspend fun token(context: Context): String? = source(context)

    /** Prepara Firebase para recibir avisos. Hay que hacerlo cada vez que arranca la app. */
    fun start(context: Context): FirebaseApp? {
        if (BuildConfig.FIREBASE_APP.isEmpty()) return null
        return FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder().setProjectId(BuildConfig.FIREBASE_PROJECT).setGcmSenderId(BuildConfig.FIREBASE_SENDER)
                .setApplicationId(BuildConfig.FIREBASE_APP).setApiKey(BuildConfig.FIREBASE_KEY).build(),
        )
    }

    /** Si no puede (un móvil sin Google Play, por ejemplo), no se vuelve a intentar hasta dentro de un rato: tarda unos segundos. */
    private suspend fun fromFirebase(context: Context): String? {
        if (System.currentTimeMillis() < retryAt) return null
        return withFirebase(context) { it.token.await() }.also { if (it == null) retryAt = System.currentTimeMillis() + 3_600_000 }
    }

    @Volatile private var retryAt = 0L

    /** Ya no se comparte nada: Google olvida que este móvil recibía avisos. */
    suspend fun stop(context: Context) { withFirebase(context) { it.deleteToken().await() } }

    private suspend fun <T> withFirebase(context: Context, block: suspend (FirebaseMessaging) -> T): T? = try {
        start(context)?.let { withTimeoutOrNull(10_000) { block(it.get(FirebaseMessaging::class.java)) } }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("MiDinero", "Sin avisos de Firebase", e); null
    }
}

/** Recibe los avisos, también con la app cerrada. */
class SharePushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        // Android da unos segundos, aunque el móvil esté en reposo. Si no basta, se sigue en cuanto se pueda
        val done = runBlocking { withTimeoutOrNull(9_000) { ShareSync.syncAll(applicationContext) } }
        if (done != true) ShareWorker.soon(this)
    }

    /** Google ha cambiado dónde recibe los avisos este móvil: al ponerse al día se le dice al servidor. */
    override fun onNewToken(token: String) = ShareWorker.soon(this)
}
