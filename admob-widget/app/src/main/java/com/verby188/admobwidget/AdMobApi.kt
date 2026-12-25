package com.verby188.admobwidget

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.ZoneId

class HttpException(val code: Int, message: String) : IOException(message)
class NoAdMobAccountException : Exception()

class AccountRevenue(val revenue: Revenue, val currency: String)

object AdMobApi {
    private const val BASE = "https://admob.googleapis.com/v1/"

    /** Appels réseau bloquants : à lancer hors du thread principal. */
    fun fetch(token: String): AccountRevenue {
        val account = JSONObject(call("accounts", token)).optJSONArray("account")?.optJSONObject(0)
            ?: throw NoAdMobAccountException()
        // « Aujourd'hui » au sens d'AdMob : dans le fuseau horaire du compte.
        val today = LocalDate.now(ZoneId.of(account.getString("reportingTimeZone")))
        // Rapport de médiation, et non networkReport : il inclut Meta, comme le total de la console.
        val json = call(
            "${account.getString("name")}/mediationReport:generate", token, Report.requestBody(today)
        )
        return AccountRevenue(Report.parse(json, today), account.getString("currencyCode"))
    }

    private fun call(path: String, token: String, body: String? = null): String {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val error = conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val message = runCatching {
                    JSONObject(error).getJSONObject("error").getString("message")
                }.getOrDefault("")
                throw HttpException(code, message)
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
