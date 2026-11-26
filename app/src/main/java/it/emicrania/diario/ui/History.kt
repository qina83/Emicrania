package it.emicrania.diario.ui

import it.emicrania.diario.data.Episode
import java.time.Instant
import java.time.temporal.ChronoUnit

enum class HistoryFilter(val label: String) {
    ALL("Tutti"), AURA("Con aura"), PENDING_EFFECT("Da valutare"), UNSENT("Da inviare")
}

data class HistorySummary(val last30Days: Int, val withAura: Int, val pendingEffect: Int)

fun summarizeHistory(records: List<Episode>, now: Instant): HistorySummary {
    val cutoff = now.minus(30, ChronoUnit.DAYS)
    return HistorySummary(
        last30Days = records.count {
            val time = Instant.parse(it.occurredAt)
            !time.isBefore(cutoff) && !time.isAfter(now)
        },
        withAura = records.count { it.aura },
        pendingEffect = records.count { it.effect == "pending" }
    )
}

fun filterHistory(records: List<Episode>, filter: HistoryFilter): List<Episode> = records.filter {
    when (filter) {
        HistoryFilter.ALL -> true
        HistoryFilter.AURA -> it.aura
        HistoryFilter.PENDING_EFFECT -> it.effect == "pending"
        HistoryFilter.UNSENT -> it.revision > it.syncedRevision
    }
}
