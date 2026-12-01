package it.emicrania.diario.ui

import it.emicrania.diario.data.Episode
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.temporal.ChronoUnit

class HistoryTest {
    private val now = Instant.parse("2026-11-25T12:00:00Z")

    private fun episode(
        id: String,
        time: Instant = now,
        aura: Boolean = false,
        effect: String = "not_applicable"
    ) = Episode(id, time.toString(), time.plusSeconds(1800).toString(), aura, "none", "Nessuno", effect)

    @Test
    fun summaryCountsThirtyDaysIncludingBoundaryButNotFuture() {
        val records = listOf(
            episode("now", aura = true, effect = "pending"),
            episode("boundary", now.minus(30, ChronoUnit.DAYS)),
            episode("old", now.minus(30, ChronoUnit.DAYS).minusSeconds(1), aura = true),
            episode("future", now.plusSeconds(1), effect = "pending")
        )
        assertEquals(HistorySummary(2, 2, 2), summarizeHistory(records, now))
    }

    @Test
    fun filtersPreserveOrderAndMatchAuraAndEffect() {
        val records = listOf(
            episode("a", aura = true, effect = "pending"),
            episode("b", aura = false, effect = "yes"),
            episode("c", aura = true, effect = "no")
        )
        assertEquals(records, filterHistory(records, HistoryFilter.ALL))
        assertEquals(listOf("a", "c"), filterHistory(records, HistoryFilter.AURA).map { it.id })
        assertEquals(listOf("a"), filterHistory(records, HistoryFilter.PENDING_EFFECT).map { it.id })
    }
}
