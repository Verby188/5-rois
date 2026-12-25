package com.verby188.admobwidget

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Revenus en micros (1 000 000 = 1 unité de la devise du compte). */
data class Revenue(val today: Long, val yesterday: Long, val month: Long)

/** Construction de la requête et lecture de la réponse mediationReport:generate. */
object Report {

    /** Du 1er du mois à aujourd'hui, en incluant hier même quand on est le 1er. */
    fun requestBody(today: LocalDate): String {
        val start = minOf(today.withDayOfMonth(1), today.minusDays(1))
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
            month = byDay.filterKeys { it >= today.withDayOfMonth(1) }.values.sum()
        )
    }

    private fun date(d: LocalDate) = JSONObject()
        .put("year", d.year).put("month", d.monthValue).put("day", d.dayOfMonth)
}
