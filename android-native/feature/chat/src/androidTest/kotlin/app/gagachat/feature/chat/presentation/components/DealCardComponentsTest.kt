package app.gagachat.feature.chat.presentation.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class DealCardComponentsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun composerShowsRequiredCommercialFieldsAndDisclaimer() {
        compose.setContent {
            MaterialTheme {
                DealCardComposerDialog(onDismiss = {}, onSend = {})
            }
        }

        compose.onNodeWithText("Create Deal Card").assertIsDisplayed()
        compose.onNodeWithText("Item or service *").assertIsDisplayed()
        compose.onNodeWithText("Quantity *").assertIsDisplayed()
        compose.onNodeWithText("Unit price *").assertIsDisplayed()
        compose.onNodeWithText("Currency *").assertIsDisplayed()
        compose.onNodeWithText(
            "A Deal Card is a discussion record, not an invoice, payment, escrow, or legal contract.",
        ).assertIsDisplayed()
    }

    @Test fun composerRejectsMissingRequiredItemBeforeCallingSend() {
        var sent = false
        compose.setContent {
            MaterialTheme {
                DealCardComposerDialog(onDismiss = {}, onSend = { sent = true })
            }
        }

        compose.onNodeWithText("Send Deal Card").performClick()
        compose.onNodeWithText("Item name must contain 1–120 characters.").assertIsDisplayed()
        assertFalse(sent)
    }
}
