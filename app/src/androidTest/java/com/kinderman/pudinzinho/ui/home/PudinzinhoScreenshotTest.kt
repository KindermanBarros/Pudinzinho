package com.kinderman.pudinzinho.ui.home

import com.kinderman.pudinzinho.ui.memories.MemoriesScreen
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.io.PlatformTestStorageRegistry
import org.junit.Rule
import org.junit.Test

class PudinzinhoScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun welcomePreservesOriginalIdentityAndOpensMemories() {
        var opened = false
        compose.setContent { PudinzinhoTheme(dark = false) { Surface(Modifier.fillMaxSize()) { HomeScreen(AppUiState(restoring = false), {}, { opened = true }, {}, {}) } } }
        compose.onNodeWithText("Hey, pudinzinho ♡").assertIsDisplayed()
        compose.onNodeWithContentDescription("Ilustração do presente original").performScrollTo().assertIsDisplayed()
        screenshot("welcome-light")
        compose.onNodeWithText("Abrir nossas lembranças").performScrollTo().performClick()
        compose.runOnIdle { check(opened) }
    }

    @Test fun welcomeDarkTheme() {
        compose.setContent { PudinzinhoTheme(dark = true) { Surface(Modifier.fillMaxSize()) { HomeScreen(AppUiState(restoring = false), {}, {}, {}, {}) } } }
        compose.onNodeWithText("Hey, pudinzinho ♡").assertIsDisplayed()
        screenshot("welcome-dark")
    }

    @Test fun memoriesCanAdvanceAndBeFavorited() {
        compose.setContent { PudinzinhoTheme { Surface(Modifier.fillMaxSize()) { MemoriesScreen() } } }
        compose.onNodeWithText("Outra lembrança").assertIsDisplayed().performClick()
        compose.onAllNodes(hasContentDescription("Guardar nos favoritos") or hasContentDescription("Remover dos favoritos"))[0].performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasStateDescription("Lembrança carregada")).fetchSemanticsNodes().isNotEmpty()
        }
        screenshot("memories")
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        // AGP pulls TestStorage outputs before uninstalling the target application.
        PlatformTestStorageRegistry.getInstance().openOutputFile("screenshots/$name.png").use { out ->
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
