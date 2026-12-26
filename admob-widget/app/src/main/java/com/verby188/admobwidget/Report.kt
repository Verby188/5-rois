package com.verby188.admobwidget

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Revenus en micros (1 000 000 = 1 unité de la devise du compte). */
data class Revenue(
    val today: Long,
    val yesterday: Long,
    val month: Long,
    /** Les 7 derniers jours, du plus ancien à aujourd'hui. */
    val week: List<Long>
)

/** Construction de la requête et lecture de la réponse mediationReport:generate. */
object Report {

    /** Le mois en cours et les 7 derniers jours, même s'ils débordent sur le mois précédent. */
    fun requestBody(today: LocalDate): String {
        val start = minOf(today.withDayOfMonth(1), today.minusDays(6))
        val spec = JSONObject()
            .put("dateRange", JSONObject().put("startDate", date(start)).put("endDate", date(today)))
            .put("dimensions", JSONArray().put("DATE"))
            .put("metrics", JSONArray().put("ESTIMATED_EARNINGS"))
        return JSONObject().put("reportSpec", spec).toString()
    }

    /** La réponse est un tableau : un en-tête, une ligne par jour, un pied de page. */
    fun parse(json: String, today: LocalDate): Revenue {
        val byDay = HashMap<LocalDate, Long>()
        val items = JSONArray(json)
        for (i in 0 until items.length()) {
            val row = items.getJSONObject(i).optJSONObject("row") ?: continue
            val day = LocalDate.parse(
                row.getJSONObject("dimensionValues").getJSONObject("DATE").getString("value"),
                DateTimeFormatter.BASIC_ISO_DATE
            )
            // microsValue est omis par l'API quand il vaut zéro.
            val micros = row.optJSONObject("metricValues")
                ?.optJSONObject("ESTIMATED_EARNINGS")?.optLong("microsValue") ?: 0L
            byDay[day] = (byDay[day] ?: 0L) + micros
        }
        return Revenue(
            today = byDay[today] ?: 0L,
            yesterday = byDay[today.minusDays(1)] ?: 0L,
            month = byDay.filterKeys { it >= today.withDayOfMonth(1) }.values.sum(),
            week = (6L downTo 0L).map { byDay[today.minusDays(it)] ?: 0L }
        )
    }

    private fun date(d: LocalDate) = JSONObject()
        .put("year", d.year).put("month", d.monthValue).put("day", d.dayOfMonth)
}
