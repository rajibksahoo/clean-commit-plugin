package com.cleancommit.git.repository

import com.cleancommit.model.BranchInfo
import org.junit.Assert.*
import org.junit.Test

class BranchDetectionServiceTest {

    @Test
    fun `quick select branches filters only default branches`() {
        val defaultBranches = BranchDetectionService.DEFAULT_BRANCHES
        assertTrue(defaultBranches.contains("develop"))
        assertTrue(defaultBranches.contains("master"))
        assertTrue(defaultBranches.contains("main"))
        assertEquals(3, defaultBranches.size)
    }

    @Test
    fun `BranchInfo fullRemoteName includes remote prefix`() {
        val info = BranchInfo(
            name = "feature/auth",
            remoteName = "origin",
            isRemote = true,
        )
        assertEquals("origin/feature/auth", info.fullRemoteName)
    }

    @Test
    fun `BranchInfo fullRemoteName without remote returns name only`() {
        val info = BranchInfo(name = "feature/auth")
        assertEquals("feature/auth", info.fullRemoteName)
    }

    @Test
    fun `change stats totalModified aggregates correctly`() {
        val stats = BranchDetectionService.ChangeStats(
            modified = 3,
            added = 2,
            deleted = 1,
            untracked = 4,
        )
        assertEquals(6, stats.totalModified)
        assertEquals(4, stats.untracked)
    }
}
