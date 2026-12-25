package com.verby188.admobwidget

import android.content.Context
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Currency
import java.util.Date
import android.text.format.DateUtils

/** Dernier résultat connu, affiché tel quel tant qu'une actualisation n'a pas réussi. */
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("revenue", Context.MODE_PRIVATE)

    fun save(result: AccountRevenue) = prefs.edit()
        .putLong("today", result.revenue.today)
        .putLong("yesterday", result.revenue.yesterday)
        .putLong("month", result.revenue.month)
        .putString("currency", result.currency)
        .putLong("updatedAt", System.currentTimeMillis())
        .remove("error")
        .apply()

    fun saveError(message: String) = prefs.edit().putString("error", message).apply()

    val today get() = amount("today")
    val yesterday get() = amount("yesterday")
    val month get() = amount("month")

    /** Une erreur s'il y en a une, sinon l'heure (ou la date) des chiffres affichés. */
    val status: String
        get() {
            prefs.getString("error", null)?.let { return it }
            val at = prefs.getLong("updatedAt", 0L)
            if (at == 0L) return context.getString(R.string.status_sign_in)
            val format = if (DateUtils.isToday(at)) DateFormat.getTimeInstance(DateFormat.SHORT)
            else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            return context.getString(R.string.status_updated, format.format(Date(at)))
        }

    private fun amount(key: String): String {
        val code = prefs.getString("currency", null) ?: return "–"
        return NumberFormat.getCurrencyInstance()
            .apply { currency = Currency.getInstance(code) }
            .format(prefs.getLong(key, 0L) / 1_000_000.0)
    }
}
