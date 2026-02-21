package com.cleancommit.services

import com.cleancommit.model.CleanCommitConfig
import com.cleancommit.model.CleanCommitException
import com.cleancommit.model.CommitPlanStep
import com.cleancommit.model.StepStatus
import org.junit.Assert.*
import org.junit.Test

class CleanCommitWorkflowServiceTest {

    @Test
    fun `CleanCommitConfig has correct defaults`() {
        val config = CleanCommitConfig()
        assertEquals("develop", config.targetBranch)
        assertTrue(config.squashCommits)
        assertTrue(config.includeUncommitted)
        assertFalse(config.includeUnstaged)
        assertEquals("", config.commitMessage)
    }

    @Test
    fun `CommitPlanStep defaults to PENDING status`() {
        val step = CommitPlanStep(
            order = 1,
            description = "Fetch from origin",
            gitCommand = "git fetch origin",
        )
        assertEquals(StepStatus.PENDING, step.status)
    }

    @Test
    fun `CommitPlanStep status can be updated via copy`() {
        val step = CommitPlanStep(
            order = 1,
            description = "Fetch",
            gitCommand = "git fetch origin",
        )
        val updated = step.copy(status = StepStatus.COMPLETED)
        assertEquals(StepStatus.COMPLETED, updated.status)
        assertEquals(StepStatus.PENDING, step.status) // original unchanged
    }

    @Test
    fun `sealed exception hierarchy is exhaustive`() {
        val exceptions: List<CleanCommitException> = listOf(
            CleanCommitException.ProtectedBranchError("main"),
            CleanCommitException.RebaseConflictError(listOf("file.kt")),
            CleanCommitException.PushRejectedError("reason"),
            CleanCommitException.NoRepositoryError(),
            CleanCommitException.NoBranchError(),
            CleanCommitException.WorkflowCancelled(),
            CleanCommitException.FetchFailedError("origin"),
            CleanCommitException.SquashFailedError("reason"),
        )

        assertEquals(8, exceptions.size)
        exceptions.forEach { e ->
            assertNotNull(e.message)
        }
    }

    @Test
    fun `config with custom values`() {
        val config = CleanCommitConfig(
            targetBranch = "main",
            squashCommits = false,
            includeUncommitted = false,
            includeUnstaged = true,
            commitMessage = "feat: new feature",
        )
        assertEquals("main", config.targetBranch)
        assertFalse(config.squashCommits)
        assertFalse(config.includeUncommitted)
        assertTrue(config.includeUnstaged)
        assertEquals("feat: new feature", config.commitMessage)
    }
}
