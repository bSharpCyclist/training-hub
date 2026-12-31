package com.traininghub.app

import com.traininghub.app.ui.components.sourceBadgeLabel
import com.traininghub.app.ui.settings.buildVersionDiagnosticsText
import com.traininghub.app.ui.settings.formatVersionBadge
import com.traininghub.app.ui.settings.formatVersionLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppVersionInfoTest {

    @Test
    fun `formatVersionBadge formats release and debug badges`() {
        assertEquals("v1.0.16", formatVersionBadge("1.0.16", isDebug = false))
        assertEquals("v1.0.16 · debug", formatVersionBadge("1.0.16", isDebug = true))
    }

    @Test
    fun `formatVersionLabel formats release and debug labels`() {
        assertEquals("v1.0.16 (Build 17)", formatVersionLabel("1.0.16", 17, isDebug = false))
        assertEquals("v1.0.16 (Build 17) · Debug", formatVersionLabel("1.0.16", 17, isDebug = true))
    }

    @Test
    fun `buildVersionDiagnosticsText includes version, build, DB schema, and Android API`() {
        assertEquals(
            "Training Hub v1.0.16 (Build 17) · DB v6 · Android 16 (API 36)",
            buildVersionDiagnosticsText(
                versionName = "1.0.16",
                versionCode = 17,
                dbSchemaVersion = 6,
                isDebug = false,
                androidRelease = "16",
                sdkInt = 36
            )
        )
        assertEquals(
            "Training Hub v1.0.16 (Build 17) · Debug · DB v6 · Android 15 (API 35)",
            buildVersionDiagnosticsText(
                versionName = "1.0.16",
                versionCode = 17,
                dbSchemaVersion = 6,
                isDebug = true,
                androidRelease = "15",
                sdkInt = 35
            )
        )
    }

    @Test
    fun `sourceBadgeLabel maps Local and Hevy case-insensitively and ignores other sources`() {
        assertEquals("Local", sourceBadgeLabel("LOCAL"))
        assertEquals("Local", sourceBadgeLabel("local"))
        assertEquals("Hevy", sourceBadgeLabel("HEVY"))
        assertEquals("Hevy", sourceBadgeLabel("hevy"))
        assertNull(sourceBadgeLabel("SEED"))
        assertNull(sourceBadgeLabel(""))
    }
}
