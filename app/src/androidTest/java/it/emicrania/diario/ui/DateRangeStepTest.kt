package it.emicrania.diario.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import it.emicrania.diario.EpisodeForm
import org.junit.Rule
import org.junit.Test

class DateRangeStepTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun bothDatesHaveSeparatePickerControls() {
        val form = EpisodeForm()
        rule.setContent {
            Column { DateRangeStep(form) {} }
        }

        rule.onNodeWithText("Inizio").assertExists()
        rule.onNodeWithText("Fine").assertExists()
        rule.onNodeWithText("Adesso").assertDoesNotExist()
        rule.onNodeWithText("1 ora fa").assertDoesNotExist()
        rule.onNodeWithContentDescription("Inizio: ${formattedTime(form.time)}").assertHasClickAction()
        rule.onNodeWithContentDescription("Fine: ${formattedTime(form.endTime)}").assertHasClickAction()
    }
}
