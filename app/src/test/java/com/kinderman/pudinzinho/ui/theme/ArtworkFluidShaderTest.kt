package com.kinderman.pudinzinho.ui.theme

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkFluidShaderTest {
    @Test
    fun `shader does not shadow builtin distance function`() {
        assertFalse(Regex("""\bfloat\s+distance\b""").containsMatchIn(ARTWORK_FLUID_SHADER))
    }

    @Test
    fun `shader guards against zero resolution divisor`() {
        assertTrue(ARTWORK_FLUID_SHADER.contains("max(min(resolution.x, resolution.y), 1.0)"))
    }
}
