package com.cleancommit.git.push

import com.cleancommit.model.CleanCommitException
import org.junit.Assert.*
import org.junit.Test

class PushServiceTest {

    @Test
    fun `PushResult enum has expected values`() {
        val values = PushService.PushResult.values()
        assertEquals(3, values.size)
        assertTrue(values.contains(PushService.PushResult.SUCCESS))
        assertTrue(values.contains(PushService.PushResult.REJECTED))
        assertTrue(values.contains(PushService.PushResult.FAILED))
    }

    @Test
    fun `ProtectedBranchError contains branch name`() {
        val error = CleanCommitException.ProtectedBranchError("main")
        assertTrue(error.message!!.contains("main"))
        assertEquals("main", error.branchName)
    }

    @Test
    fun `PushRejectedError contains reason`() {
        val error = CleanCommitException.PushRejectedError("remote has diverged")
        assertTrue(error.message!!.contains("remote has diverged"))
    }

    @Test
    fun `ForcePushResult carries backup ref`() {
        val result = PushService.ForcePushResult(
            result = PushService.PushResult.SUCCESS,
            backupRef = "refs/backup/feature-auth/2025-01-15T10-30-00",
            errorMessage = null,
        )
        assertNotNull(result.backupRef)
        assertNull(result.errorMessage)
        assertEquals(PushService.PushResult.SUCCESS, result.result)
    }
}
