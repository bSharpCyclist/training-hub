package com.traininghub.app

import com.traininghub.app.data.repository.GeminiCoachRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachThreadTitleTest {

    @Test
    fun `derives concise title from first user prompt`() {
        assertEquals(
            "Build a Saturday workout routine",
            GeminiCoachRepository.deriveThreadTitle("  Build a Saturday workout routine\nwith squats  ")
        )
    }

    @Test
    fun `truncates long prompts cleanly at word boundary`() {
        val prompt = "Recommend and build a Saturday workout routine in my Saturday folder based on my recent Hevy workouts and air-bike fatigue."
        val title = GeminiCoachRepository.deriveThreadTitle(prompt)
        assertTrue("Expected title <= 46 chars, got ${title.length}: $title", title.length <= 46)
        assertTrue(title.endsWith("…"))
    }

    @Test
    fun `falls back to Coaching Chat when blank`() {
        assertEquals("Coaching Chat", GeminiCoachRepository.deriveThreadTitle("   \n  "))
    }
}
