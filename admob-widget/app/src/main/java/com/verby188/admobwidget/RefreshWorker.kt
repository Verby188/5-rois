package com.verby188.admobwidget

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.tasks.Tasks
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

class RefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        val store = Store(applicationContext)
        try {
            store.save(fetch())
        } catch (e: Exception) {
            Log.w("AdMobWidget", "Actualisation impossible", e)
            if (isOffline(e)) {
                store.saveOffline()
                RevenueWidget.render(applicationContext)
                // Réessaie après 30 s, 1 min, 2 min… puis attend l'heure suivante.
                return if (runAttemptCount < 5) Result.retry() else Result.success()
            }
            store.saveError(describe(e))
        }
        RevenueWidget.render(applicationContext)
        // Les autres erreurs demandent une action : inutile de réessayer avant l'heure suivante.
        return Result.success()
    }

    private fun fetch(): AccountRevenue {
        val token = token()
        return try {
            AdMobApi.fetch(token)
        } catch (e: HttpException) {
            if (e.code != 401) throw e
            // Jeton en cache expiré ou révoqué : on en redemande un, une seule fois.
            GoogleAuthUtil.clearToken(applicationContext, token)
            AdMobApi.fetch(token())
        }
    }

    private fun token(): String {
        val task = Identity.getAuthorizationClient(applicationContext).authorize(Auth.request)
        val result = Tasks.await(task, 30, TimeUnit.SECONDS)
        // hasResolution : Google veut afficher un écran, impossible depuis l'arrière-plan.
        if (result.hasResolution()) throw SignInRequiredException()
        return result.accessToken ?: throw SignInRequiredException()
    }

    private fun isOffline(e: Exception): Boolean {
        val cause = if (e is ExecutionException) e.cause else e
        return (cause is IOException && cause !is HttpException) ||
            (cause is ApiException && cause.statusCode == CommonStatusCodes.NETWORK_ERROR)
    }

    private fun describe(e: Exception): String = applicationContext.run {
        when {
            e is SignInRequiredException || (e is HttpException && e.code == 401) ->
                getString(R.string.status_sign_in)
            e is NoAdMobAccountException -> getString(R.string.status_no_account)
            e is HttpException -> getString(R.string.status_http, e.code, e.message.orEmpty())
            else -> getString(R.string.status_error, (e.cause ?: e).message.orEmpty())
        }
    }

    private class SignInRequiredException : Exception()

    companion object {
        private val online =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            val request = PeriodicWorkRequest.Builder(RefreshWorker::class.java, 1, TimeUnit.HOURS)
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("hourly", ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork("hourly")
        }

        fun refreshNow(context: Context) {
            val request = OneTimeWorkRequest.Builder(RefreshWorker::class.java)
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            // Une tâche prioritaire garde l'accès au réseau en économie d'énergie. Avant
            // Android 12, elle imposerait une notification : on s'en passe.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            // REPLACE : un appui relance tout de suite une tentative en attente.
            WorkManager.getInstance(context)
                .enqueueUniqueWork("now", ExistingWorkPolicy.REPLACE, request.build())
        }
    }
}
