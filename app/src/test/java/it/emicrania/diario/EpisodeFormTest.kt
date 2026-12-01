package it.emicrania.diario

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeFormTest {
    @Test
    fun newFormDefaultsToOneHourEndingNow() {
        val before = System.currentTimeMillis()
        val form = EpisodeForm()
        val after = System.currentTimeMillis()

        assertTrue(form.endTime in before..after)
        assertEquals(3_600_000L, form.endTime - form.time)
        assertEquals(TimeSelection.CUSTOM, form.timeSelection)
        assertEquals(EndTimeSelection.CUSTOM, form.endTimeSelection)
    }
}
