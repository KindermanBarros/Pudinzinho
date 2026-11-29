package com.kinderman.pudinzinho.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kinderman.pudinzinho.MainActivity
import org.junit.Rule
import org.junit.Test

class NavigationSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun realAppRestoresTheMemoryScreenAndCardAfterActivityRecreation() {
        compose.onNodeWithText("Hey, pudinzinho ♡").assertIsDisplayed()
        compose.onNodeWithText("Lembranças").performClick()
        compose.onNodeWithText("Outra lembrança").assertIsDisplayed().performClick()
        val card = compose.onNode(hasContentDescription("Lembrança ", substring = true))
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Outra lembrança").assertIsDisplayed()
        compose.onNodeWithContentDescription(card).assertIsDisplayed()
        compose.onNodeWithContentDescription("Configurações").performClick()
        compose.onNodeWithText("Do nosso jeitinho").assertIsDisplayed()
    }
}
