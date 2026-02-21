package com.cleancommit.settings

import org.junit.Assert.*
import org.junit.Test

class CleanCommitSettingsTest {

    @Test
    fun `default state has expected values`() {
        val state = CleanCommitSettings.State()
        assertEquals("develop", state.defaultTargetBranch)
        assertTrue(state.alwaysSquash)
        assertTrue(state.includeUncommittedByDefault)
        assertTrue(state.confirmBeforeForcePush)
        assertTrue(state.createBackupRefBeforeForcePush)
        assertTrue(state.showCommandPreview)
    }

    @Test
    fun `default protected branches include main and master`() {
        val state = CleanCommitSettings.State()
        assertTrue(state.protectedBranches.contains("main"))
        assertTrue(state.protectedBranches.contains("master"))
        assertEquals(2, state.protectedBranches.size)
    }

    @Test
    fun `state can be modified`() {
        val state = CleanCommitSettings.State()
        state.defaultTargetBranch = "main"
        state.alwaysSquash = false
        state.protectedBranches.add("develop")

        assertEquals("main", state.defaultTargetBranch)
        assertFalse(state.alwaysSquash)
        assertEquals(3, state.protectedBranches.size)
    }

    @Test
    fun `settings loadState replaces state`() {
        val settings = CleanCommitSettings()
        val newState = CleanCommitSettings.State(
            defaultTargetBranch = "main",
            alwaysSquash = false,
        )
        settings.loadState(newState)

        assertEquals("main", settings.state.defaultTargetBranch)
        assertFalse(settings.state.alwaysSquash)
    }
}
