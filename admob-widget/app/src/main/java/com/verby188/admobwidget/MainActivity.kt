package com.verby188.admobwidget

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import java.security.MessageDigest

/** Connexion du compte Google (une fois) et rappel des valeurs à saisir dans Google Cloud. */
class MainActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {

    private val prefs by lazy { getSharedPreferences("revenue", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<Button>(R.id.connect).setOnClickListener { connect() }
        findViewById<TextView>(R.id.setup).text =
            getString(R.string.setup, packageName, signingSha1())
    }

    override fun onStart() {
        super.onStart()
        prefs.registerOnSharedPreferenceChangeListener(this)
        show()
    }

    override fun onStop() {
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        super.onStop()
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) = show()

    private fun show(status: String? = null) {
        val store = Store(this)
        findViewById<TextView>(R.id.today).text = store.today
        findViewById<TextView>(R.id.yesterday).text = store.yesterday
        findViewById<TextView>(R.id.month).text = store.month
        findViewById<TextView>(R.id.status).text = status ?: store.status
    }

    private fun connect() {
        show(getString(R.string.status_refreshing))
        Identity.getAuthorizationClient(this).authorize(Auth.request)
            .addOnSuccessListener(this) { result ->
                val consent = result.pendingIntent
                if (consent != null) {
                    startIntentSenderForResult(consent.intentSender, REQUEST_CONSENT, null, 0, 0, 0)
                } else {
                    RefreshWorker.refreshNow(this)
                }
            }
            .addOnFailureListener(this) { showFailure(it) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CONSENT) return
        try {
            Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data)
            RefreshWorker.refreshNow(this)
        } catch (e: ApiException) {
            showFailure(e)
        }
    }

    private fun showFailure(e: Exception) = show(
        when ((e as? ApiException)?.statusCode) {
            CommonStatusCodes.CANCELED -> getString(R.string.status_cancelled)
            CommonStatusCodes.DEVELOPER_ERROR -> getString(R.string.status_misconfigured)
            else -> getString(R.string.status_error, e.message.orEmpty())
        }
    )

    /** Empreinte de la clé qui a signé cet APK : c'est elle que Google Cloud demande. */
    @Suppress("DEPRECATION")
    private fun signingSha1(): String {
        val signature = packageManager
            .getPackageInfo(packageName, PackageManager.GET_SIGNATURES).signatures!!.first()
        return MessageDigest.getInstance("SHA-1").digest(signature.toByteArray())
            .joinToString(":") { "%02X".format(it) }
    }

    private companion object {
        const val REQUEST_CONSENT = 1
    }
}
