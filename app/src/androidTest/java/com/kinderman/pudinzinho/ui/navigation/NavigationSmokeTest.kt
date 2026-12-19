package com.kinderman.pudinzinho.ui.navigation

import com.kinderman.pudinzinho.data.auth.SecureStore

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kinderman.pudinzinho.MainActivity
import android.content.Intent
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.Rule
import org.junit.Test
import org.junit.Before

class NavigationSmokeTest {
    @Before fun dismissOptionalMediaPrompt() {
        val dismiss = compose.onAllNodesWithText("Agora não")
        if (dismiss.fetchSemanticsNodes().isNotEmpty()) dismiss[0].performClick()
    }

    @Test fun navigationUsesIconsWithoutVisibleLabels() {
        compose.onNodeWithContentDescription("Início").assertIsDisplayed()
        compose.onNodeWithContentDescription("Nossa Trilha").assertIsDisplayed()
        compose.onNodeWithContentDescription("Nossos Jogos").assertIsDisplayed()
        compose.onNodeWithContentDescription("Lembranças").assertIsDisplayed()
        compose.onNodeWithText("Início").assertDoesNotExist()
        compose.onNodeWithText("Nossa Trilha").assertDoesNotExist()
        compose.onNodeWithText("Nossos Jogos").assertDoesNotExist()
        compose.onNodeWithText("Lembranças").assertDoesNotExist()
        androidx.test.platform.io.PlatformTestStorageRegistry.getInstance()
            .openOutputFile("screenshots/navigation-icons.png").use { output ->
                compose.onRoot().captureToImage().asAndroidBitmap()
                    .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)
            }
    }

    @Test fun searchIsCenteredAndLibraryOpensItsOwnCollections() {
        val library = compose.onNodeWithContentDescription("Nossa Trilha")
        val search = compose.onNodeWithContentDescription("Busca")
        val games = compose.onNodeWithContentDescription("Nossos Jogos")
        assertTrue(library.fetchSemanticsNode().boundsInRoot.center.x <
            search.fetchSemanticsNode().boundsInRoot.center.x)
        assertTrue(search.fetchSemanticsNode().boundsInRoot.center.x <
            games.fetchSemanticsNode().boundsInRoot.center.x)
        library.performClick()
        compose.onNodeWithTag("library-hub").assertIsDisplayed()
        search.performClick()
        compose.onNodeWithTag("global-search").assertIsDisplayed()
        compose.onNodeWithTag("library-hub").assertDoesNotExist()
    }

    private val compose = createAndroidComposeRule<MainActivity>()
    private val resetTheme = object : ExternalResource() {
        override fun before() {
            InstrumentationRegistry.getInstrumentation().targetContext
                .getSharedPreferences("pudinzinho_preferences", 0).edit().remove("dark").commit()
        }
    }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(resetTheme).around(compose)

    @Test fun realAppRestoresTheMemoryScreenAndCardAfterActivityRecreation() {
        compose.onNodeWithText("Hey, pudinzinho ♡").assertIsDisplayed()
        compose.onNodeWithContentDescription("Lembranças").performClick()
        compose.onNodeWithText("Outra lembrança").assertIsDisplayed().performClick()
        val card = compose.onNode(hasContentDescription("Lembrança ", substring = true))
            .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Outra lembrança").assertIsDisplayed()
        compose.onNodeWithContentDescription(card).assertIsDisplayed()
        compose.onNodeWithContentDescription("Configurações").performClick()
        compose.onNodeWithText("Do nosso jeitinho").assertIsDisplayed()
    }

    @Test fun browserReturnReusesTheOpenActivityAndSurvivesRecreation() {
        val original = compose.activity
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = SecureStore(context)
        store.write("pending", JSONObject().put("state", "browser-return-test")
            .put("verifier", "test-verifier").put("created", System.currentTimeMillis()).toString())
        compose.onNodeWithContentDescription("Lembranças").performClick()
        context.startActivity(Intent(Intent.ACTION_VIEW,
            Uri.parse("pudinzinho://callback?state=browser-return-test&error=access_denied"))
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Conexão Spotify cancelada.").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Conexão Spotify cancelada.").assertIsDisplayed()
        compose.onNodeWithText("Outra lembrança").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { assertSame(original, it) }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Conexão Spotify cancelada.").assertIsDisplayed()
        compose.onNodeWithText("Inicie a conexão Spotify novamente.").assertDoesNotExist()
    }

    @Test fun darkIsTheDefaultAndExplicitLightChoicePersists() {
        val preferences = compose.activity.getSharedPreferences("pudinzinho_preferences", 0)
        compose.onNodeWithContentDescription("Configurações").performClick()
        compose.onNodeWithTag("theme-dark-switch")
            .performScrollTo().assertIsOn().performClick()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("theme-dark-switch")
            .performScrollTo().assertIsOff()
        compose.runOnIdle { assertFalse(preferences.getBoolean("dark", true)) }
        compose.onNodeWithText("Kinderman fez o primeiro Pudinzinho. Lyndsay fez o segundo. Este é o terceiro capítulo da nossa história.")
            .performScrollTo().assertIsDisplayed()
        compose.runOnIdle { preferences.edit().remove("dark").commit() }
    }
}
