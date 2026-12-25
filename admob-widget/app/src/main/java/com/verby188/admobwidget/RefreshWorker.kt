package com.verby188.admobwidget

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.tasks.Tasks
import java.io.IOException
import java.util.concurrent.TimeUnit

class RefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        val store = Store(applicationContext)
        try {
            store.save(fetch())
        } catch (e: Exception) {
            Log.w("AdMobWidget", "Actualisation impossible", e)
            store.saveError(describe(e))
        }
        RevenueWidget.render(applicationContext)
        // Pas de nouvelle tentative immédiate : la prochaine a lieu dans l'heure.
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

    private fun describe(e: Exception): String = applicationContext.run {
        when {
            e is SignInRequiredException || (e is HttpException && e.code == 401) ->
                getString(R.string.status_sign_in)
            e is NoAdMobAccountException -> getString(R.string.status_no_account)
            e is HttpException -> getString(R.string.status_http, e.code, e.message.orEmpty())
            e is IOException -> getString(R.string.status_offline)
            else -> getString(R.string.status_error, (e.cause ?: e).message.orEmpty())
        }
    }

    private class SignInRequiredException : Exception()

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequest.Builder(RefreshWorker::class.java, 1, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("hourly", ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork("hourly")
        }

        fun refreshNow(context: Context) = WorkManager.getInstance(context).enqueueUniqueWork(
            "now", ExistingWorkPolicy.KEEP, OneTimeWorkRequest.from(RefreshWorker::class.java)
        )
    }
}
