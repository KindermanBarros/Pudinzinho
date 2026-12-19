package com.kinderman.pudinzinho.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherIconSwitcherTest {
    @Test
    fun `skips package manager calls when target matches last applied alias`() {
        var calls = 0
        val changed = LauncherIconSwitcher.applyAliasChange(
            target = ".MainActivityCoral",
            lastApplied = ".MainActivityCoral",
            isEnabled = { calls++; false },
            setEnabled = { _, _ -> calls++ },
        )
        assertFalse(changed)
        assertEquals(0, calls)
    }

    @Test
    fun `enables target before disabling previous alias`() {
        val log = mutableListOf<String>()
        val states = mutableMapOf(".MainActivityPlum" to true)
        val changed = LauncherIconSwitcher.applyAliasChange(
            target = ".MainActivityCoral",
            lastApplied = ".MainActivityPlum",
            isEnabled = { states[it] == true },
            setEnabled = { alias, enabled ->
                log += "$alias=$enabled"
                states[alias] = enabled
            },
        )
        assertTrue(changed)
        assertEquals(listOf(".MainActivityCoral=true", ".MainActivityPlum=false"), log)
    }

    @Test
    fun `aborts without disabling old alias when enabling target fails`() {
        val log = mutableListOf<String>()
        val states = mutableMapOf(".MainActivityPlum" to true)
        val changed = LauncherIconSwitcher.applyAliasChange(
            target = ".MainActivityCoral",
            lastApplied = null,
            isEnabled = { states[it] == true },
            setEnabled = { alias, enabled ->
                log += "$alias=$enabled"
                if (alias == ".MainActivityCoral") throw SecurityException("denied")
                states[alias] = enabled
            },
        )
        assertFalse(changed)
        assertEquals(listOf(".MainActivityCoral=true"), log)
        assertEquals(true, states[".MainActivityPlum"])
    }
}
