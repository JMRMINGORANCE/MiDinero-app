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

    override suspend fun doWork(): Result {
        var retry = false
        for (p in ShareSync.sharedProfiles(applicationContext)) {
            try {
                ShareSync.sync(applicationContext, p.id)
            } catch (e: ShareException) {
                android.util.Log.w("MiDinero", "No se ha podido poner al día ${p.id}", e)
                if (e.problem == ShareProblem.NO_INTERNET || e.problem == ShareProblem.OTHER) retry = true
            }
        }
        return if (retry && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    /** Dice a los demás que aquí se ha dejado de compartir, si no se pudo en su momento. */
    class Goodbye(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val me = inputData.getString("name")?.let { SharedPerson(inputData.getString("device")!!, it, inputData.getString("emoji")!!) }
            return try {
                ShareSync.goodbye(inputData.getString("code")!!, inputData.getString("device")!!, me)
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

        /** En cuanto haya conexión. Si ya se está haciendo, otra vez al terminar: puede que no llegara a ver el último cambio. */
        fun soon(context: Context) {
            if (ShareSync.sharedProfiles(context).isEmpty()) return
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<ShareWorker>().setConstraints(online).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build(),
            )
        }

        /** Cada cuarto de hora mientras se comparta algún perfil, por si no llega el aviso de que hay algo nuevo. */
        fun schedule(context: Context) {
            val manager = WorkManager.getInstance(context)
            if (ShareSync.sharedProfiles(context).isEmpty()) manager.cancelUniqueWork(PERIODIC)
            else manager.enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ShareWorker>(15, TimeUnit.MINUTES).setConstraints(online).build(),
            )
        }

        fun sayGoodbye(context: Context, code: String, device: String, me: SharedPerson?) {
            WorkManager.getInstance(context).enqueue(
                OneTimeWorkRequestBuilder<Goodbye>().setConstraints(online).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                    .setInputData(workDataOf("code" to code, "device" to device, "name" to me?.name, "emoji" to me?.emoji)).build(),
            )
        }
    }
}
