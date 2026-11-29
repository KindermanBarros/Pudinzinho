package com.kinderman.pudinzinho.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File

class PudinzinhoScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun welcomePreservesOriginalIdentityAndOpensMemories() {
        var opened = false
        compose.setContent { PudinzinhoTheme { HomeScreen(AppUiState(restoring = false), {}, { opened = true }, {}, {}) } }
        compose.onNodeWithText("Hey, pudinzinho ♡").assertIsDisplayed()
        compose.onNodeWithContentDescription("Ilustração do presente original").assertIsDisplayed()
        screenshot("welcome-light")
        compose.onNodeWithText("Abrir nossas lembranças").performScrollTo().performClick()
        compose.runOnIdle { check(opened) }
    }

    @Test fun welcomeDarkTheme() {
        compose.setContent { PudinzinhoTheme(dark = true) { HomeScreen(AppUiState(restoring = false), {}, {}, {}, {}) } }
        compose.onNodeWithText("Hey, pudinzinho ♡").assertIsDisplayed()
        screenshot("welcome-dark")
    }

    @Test fun memoriesCanAdvanceAndBeFavorited() {
        compose.setContent { PudinzinhoTheme { MemoriesScreen() } }
        compose.onNodeWithText("Outra lembrança").assertIsDisplayed().performClick()
        compose.onAllNodes(hasContentDescription("Guardar nos favoritos") or hasContentDescription("Remover dos favoritos"))[0].performClick()
        screenshot("memories")
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { out ->
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
