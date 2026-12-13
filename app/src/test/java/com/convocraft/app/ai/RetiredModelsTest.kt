package com.convocraft.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RetiredModelsTest {

    @Test
    fun retiredModelsAreNotOfferedAsPresets() {
        val presetIds = ModelRouter.PRESETS.map { it.id.lowercase() }
        ModelRouter.RETIRED_MODELS.forEach { retired ->
            assertFalse("$retired is still a preset", retired in presetIds)
        }
    }

    @Test
    fun savedRetiredModelFallsBackToDefault() {
        val default = "nvidia/nemotron-3.5-lightning-30b-a3b"
        assertEquals(default, ModelRouter.replaceRetired("mistralai/mistral-large-4-1t-a52b", default))
        assertEquals(default, ModelRouter.replaceRetired(" nvidia/nemotron-3.5-bolt-e4b ", default))
        assertEquals(default, ModelRouter.replaceRetired(null, default))
        assertEquals(default, ModelRouter.replaceRetired("  ", default))
    }

    @Test
    fun customModelIsKept() {
        assertEquals("meta/llama-4-maverick", ModelRouter.replaceRetired("meta/llama-4-maverick", "x"))
    }
}
