package com.verby188.admobwidget

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReportTest {
    private fun row(day: String, micros: String?) =
        """{"row":{"dimensionValues":{"DATE":{"value":"$day"}},"metricValues":{"ESTIMATED_EARNINGS":{${
            micros?.let { "\"microsValue\":\"$it\"" }.orEmpty()
        }}}}}"""

    private fun response(vararg rows: String) =
        """[{"header":{"localizationSettings":{"currencyCode":"EUR"}}},${rows.joinToString("") { "$it," }}{"footer":{"matchingRowCount":"${rows.size}"}}]"""

    @Test
    fun sumsMonth() {
        val json = response(
            row("20261201", "1000000"), row("20261224", "2500000"), row("20261225", "300000")
        )
        assertEquals(Revenue(300000, 2500000, 3800000), Report.parse(json, LocalDate.of(2026, 12, 25)))
    }

    @Test
    fun firstOfMonthExcludesYesterdayFromMonth() {
        val json = response(row("20261231", "2000000"), row("20270101", "500000"))
        assertEquals(Revenue(500000, 2000000, 500000), Report.parse(json, LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun missingValuesAreZero() {
        assertEquals(Revenue(0, 0, 0), Report.parse(response(), LocalDate.of(2026, 12, 25)))
        assertEquals(
            Revenue(0, 0, 0),
            Report.parse(response(row("20261225", null)), LocalDate.of(2026, 12, 25))
        )
    }

    @Test
    fun requestAlwaysIncludesYesterday() {
        fun start(d: LocalDate) = JSONObject(Report.requestBody(d)).getJSONObject("reportSpec")
            .getJSONObject("dateRange").getJSONObject("startDate")
            .run { LocalDate.of(getInt("year"), getInt("month"), getInt("day")) }
        assertEquals(LocalDate.of(2026, 12, 31), start(LocalDate.of(2027, 1, 1)))
        assertEquals(LocalDate.of(2026, 12, 1), start(LocalDate.of(2026, 12, 25)))
    }
}
