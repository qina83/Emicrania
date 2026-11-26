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
        effect: String = "not_applicable",
        revision: Int = 1,
        synced: Int = 1
    ) = Episode(id, time.toString(), aura, "none", "Nessuno", effect, revision, synced)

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
    fun filtersPreserveOrderAndUseRevisionAndEffect() {
        val records = listOf(
            episode("a", aura = true, effect = "pending", revision = 2, synced = 1),
            episode("b", aura = false, effect = "yes"),
            episode("c", aura = true, effect = "no", revision = 3, synced = 3)
        )
        assertEquals(records, filterHistory(records, HistoryFilter.ALL))
        assertEquals(listOf("a", "c"), filterHistory(records, HistoryFilter.AURA).map { it.id })
        assertEquals(listOf("a"), filterHistory(records, HistoryFilter.PENDING_EFFECT).map { it.id })
        assertEquals(listOf("a"), filterHistory(records, HistoryFilter.UNSENT).map { it.id })
    }
}
