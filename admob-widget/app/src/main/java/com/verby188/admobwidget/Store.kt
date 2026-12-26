package com.verby188.admobwidget

import android.content.Context
import java.text.NumberFormat
import java.util.Currency
import android.text.format.DateUtils

/** Dernier résultat connu, affiché tel quel tant qu'une actualisation n'a pas réussi. */
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("revenue", Context.MODE_PRIVATE)

    fun save(result: AccountRevenue) = prefs.edit()
        .putLong("today", result.revenue.today)
        .putLong("yesterday", result.revenue.yesterday)
        .putLong("month", result.revenue.month)
        .putString("week", result.revenue.week.joinToString(","))
        .putString("currency", result.currency)
        .putLong("updatedAt", System.currentTimeMillis())
        .remove("error")
        .remove("offline")
        .apply()

    fun saveError(message: String) = prefs.edit().putString("error", message).apply()

    /** Les derniers montants restent valables : on garde leur heure à l'écran. */
    fun saveOffline() = prefs.edit().remove("error").putBoolean("offline", true).apply()

    val today get() = amount("today")
    val yesterday get() = amount("yesterday")
    val month get() = amount("month")

    /** Vide tant qu'aucune actualisation n'a fourni le détail par jour. */
    val week: List<Long>
        get() = prefs.getString("week", null)?.split(",")?.map { it.toLong() }.orEmpty()

    val hasError get() = prefs.contains("error")

    /** Une erreur s'il y en a une, sinon l'heure (ou la date) des chiffres affichés. */
    val status: String
        get() {
            prefs.getString("error", null)?.let { return it }
            val at = prefs.getLong("updatedAt", 0L)
            val offline = prefs.getBoolean("offline", false)
            if (at == 0L) return context.getString(
                if (offline) R.string.status_offline else R.string.status_sign_in
            )
            // La date seulement si les chiffres ne sont pas du jour.
            val date = if (DateUtils.isToday(at)) 0
            else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NUMERIC_DATE or DateUtils.FORMAT_NO_YEAR
            val time = DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_TIME or date)
            return context.getString(
                if (offline) R.string.status_updated_offline else R.string.status_updated,
                time
            )
        }

    private fun amount(key: String): String {
        val code = prefs.getString("currency", null) ?: return "–"
        return NumberFormat.getCurrencyInstance()
            .apply { currency = Currency.getInstance(code) }
            .format(prefs.getLong(key, 0L) / 1_000_000.0)
    }
}
