package com.midinero.control.share

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Pone al día los perfiles compartidos cuando hay conexión. Sin ninguno compartido, ni se programa ni usa Internet. */
class ShareWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result =
        if (!ShareSync.syncAll(applicationContext) && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()

    /** Dice a los demás que aquí se ha dejado de compartir, si no se pudo en su momento. */
    class Goodbye(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val me = inputData.getString("name")?.let { SharedPerson(inputData.getString("me")!!, it, inputData.getString("emoji")!!) }
            return try {
                ShareSync.goodbye(inputData.getString("code")!!, inputData.getString("box")!!, me)
                if (ShareSync.sharedProfiles(applicationContext).isEmpty()) SharePush.stop(applicationContext)
                Result.success()
            } catch (_: IOException) {
                if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
            }
        }
    }

    companion object {
        private const val NOW = "share-now"
        private const val PERIODIC = "share-periodic"
        private const val MAX_ATTEMPTS = 6
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Ahora mismo, sin esperar a que Android le dé turno; si no se puede, en cuanto haya conexión. */
        suspend fun now(context: Context) {
            if (ShareSync.sharedProfiles(context).isNotEmpty() && !ShareSync.syncAll(context)) soon(context)
        }

        /** En cuanto haya conexión. Si ya se está haciendo, otra vez al terminar: puede que no llegara a ver el último cambio. */
        fun soon(context: Context) {
            if (ShareSync.sharedProfiles(context).isEmpty()) return
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<ShareWorker>().setConstraints(online).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build(),
            )
        }

        /** Mientras se comparta algún perfil, mira de vez en cuando: cada 6 horas si llegan avisos, por si se pierde uno; si no, cada 15 minutos. */
        fun schedule(context: Context) {
            val manager = WorkManager.getInstance(context)
            val shared = ShareSync.sharedProfiles(context)
            val alerts = shared.map { ShareSync.prefsOf(context, it.id) }.all { it.shareAlerts && it.sharePush != null }
            val minutes = if (alerts) 6 * 60L else 15L
            if (shared.isEmpty()) manager.cancelUniqueWork(PERIODIC)
            else manager.enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, PeriodicWorkRequestBuilder<ShareWorker>(minutes, TimeUnit.MINUTES).setConstraints(online).build(),
            )
        }

        fun sayGoodbye(context: Context, code: String, box: String, me: SharedPerson?) {
            WorkManager.getInstance(context).enqueue(
                OneTimeWorkRequestBuilder<Goodbye>().setConstraints(online).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                    .setInputData(workDataOf("code" to code, "box" to box, "me" to me?.id, "name" to me?.name, "emoji" to me?.emoji)).build(),
            )
        }
    }
}
