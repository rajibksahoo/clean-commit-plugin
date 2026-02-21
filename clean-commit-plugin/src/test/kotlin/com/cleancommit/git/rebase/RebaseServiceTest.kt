package com.cleancommit.git.rebase

import com.cleancommit.model.CleanCommitException
import org.junit.Assert.*
import org.junit.Test

class RebaseServiceTest {

    @Test
    fun `RebaseResult enum has expected values`() {
        val values = RebaseService.RebaseResult.values()
        assertEquals(3, values.size)
        assertTrue(values.contains(RebaseService.RebaseResult.SUCCESS))
        assertTrue(values.contains(RebaseService.RebaseResult.CONFLICT))
        assertTrue(values.contains(RebaseService.RebaseResult.FAILED))
    }

    @Test
    fun `SquashFailedError contains reason`() {
        val error = CleanCommitException.SquashFailedError("merge conflict")
        assertTrue(error.message!!.contains("merge conflict"))
    }

    @Test
    fun `FetchFailedError contains remote name`() {
        val error = CleanCommitException.FetchFailedError("origin")
        assertTrue(error.message!!.contains("origin"))
    }

    @Test
    fun `RebaseConflictError lists conflicting files`() {
        val files = listOf("src/Main.kt", "build.gradle.kts")
        val error = CleanCommitException.RebaseConflictError(files)
        assertEquals(2, error.conflictingFiles.size)
        assertTrue(error.message!!.contains("2 file(s)"))
    }
}
