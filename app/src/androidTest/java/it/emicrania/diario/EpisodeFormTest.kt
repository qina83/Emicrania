package it.emicrania.diario

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertTextContains
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EpisodeFormTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun defaultsTimeAndMedicationEffectCanBeSaved() {
        rule.onNodeWithText("Adesso").assertIsSelected()
        rule.onNode(hasText("Senza aura") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).assertIsSelected()
        rule.onNodeWithText("Azzera modulo").assertDoesNotExist()
        rule.onNodeWithText("1 ora fa").performClick().assertIsSelected()
        rule.onNodeWithText("Adesso").assertIsNotSelected()
        rule.onNodeWithText("1 · Lieve").assertIsSelected()
        rule.onNodeWithText("3 · Forte").performScrollTo().performClick()
        rule.onNodeWithText("Altri sintomi associati").performScrollTo().performTextInput("Nausea e sensibilità alla luce")
        rule.runOnUiThread {
            WindowCompat.getInsetsController(rule.activity.window, rule.activity.window.decorView)
                .hide(WindowInsetsCompat.Type.ime())
        }

        rule.onNodeWithContentDescription("Apri menu").performClick()
        rule.onNodeWithText("Farmaci").performClick()
        val medication = "Farmaco test ${System.currentTimeMillis()}"
        rule.onNodeWithText("Nome farmaco").performTextInput(medication)
        rule.onNodeWithText("Aggiungi farmaco").performClick()
        rule.onNodeWithContentDescription("Apri menu").performClick()
        rule.onNodeWithText("Diario").performClick()

        rule.onNodeWithText(medication).performScrollTo().performClick()
        rule.onNodeWithText("Il farmaco ha fatto effetto?").assertExists()
        rule.onNodeWithText("No").performScrollTo().performClick().assertIsSelected()
        rule.onNodeWithText("Registra episodio").performScrollTo().performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Effetto: no").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Adesso").assertIsSelected()
        rule.onNode(hasText("Senza aura") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).assertIsSelected()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Episodio salvato.").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText("Storico").performClick()
        rule.onNodeWithText(medication).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("3 · Forte").assertIsSelected()
        rule.onNodeWithText("Altri sintomi associati").assertTextContains("Nausea e sensibilità alla luce")
        rule.onNodeWithText("Elimina episodio").performScrollTo().performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Eliminare questo episodio?").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Eliminare questo episodio?").assertExists()
        rule.onNode(hasText("Annulla") and hasAnyAncestor(isDialog())).performClick()
        rule.onNodeWithText("Elimina episodio").performClick()
        rule.onNodeWithText("Elimina dal telefono").performClick()
        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("Salva modifiche").fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithText("Storico").performClick()
        rule.onNodeWithText(medication).assertDoesNotExist()
    }
}
