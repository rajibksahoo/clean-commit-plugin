package com.cleancommit.git.push

import com.cleancommit.model.CleanCommitException
import com.cleancommit.settings.CleanCommitSettings
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import git4idea.commands.Git
import git4idea.commands.GitCommand
import git4idea.commands.GitLineHandler
import git4idea.repo.GitRepository
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Service(Service.Level.PROJECT)
class PushService(private val project: Project) {

    enum class PushResult {
        SUCCESS,
        REJECTED,
        FAILED,
    }

    /**
     * Create a backup ref pointing to current HEAD before force push.
     * Returns the ref name for display in success notification.
     */
    fun createBackupRef(repo: GitRepository): String {
        val branchName = repo.currentBranch?.name ?: "detached"
        val sanitizedBranch = branchName.replace("/", "-")
        val timestamp = LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH-mm-ss"))
        val refName = "refs/backup/$sanitizedBranch/$timestamp"

        val handler = GitLineHandler(project, repo.root, GitCommand.UPDATE_REF)
        handler.addParameters(refName, "HEAD")
        Git.getInstance().runCommand(handler)

        return refName
    }

    /**
     * Force push with --force-with-lease to origin.
     * Validates protected branches and creates backup ref if configured.
     */
    fun forcePushWithLease(repo: GitRepository): ForcePushResult {
        val settings = CleanCommitSettings.getInstance(project)

        val branch = repo.currentBranch
            ?: throw CleanCommitException.NoBranchError()

        // Check protected branch
        if (branch.name in settings.state.protectedBranches) {
            throw CleanCommitException.ProtectedBranchError(branch.name)
        }

        // Create backup ref
        var backupRef: String? = null
        if (settings.state.createBackupRefBeforeForcePush) {
            backupRef = createBackupRef(repo)
        }

        // Execute force push
        val handler = GitLineHandler(project, repo.root, GitCommand.PUSH)
        handler.addParameters("--force-with-lease", "origin", branch.name)

        val result = Git.getInstance().runCommand(handler)

        val pushResult = when {
            result.success() -> PushResult.SUCCESS
            isLeaseRejection(result.errorOutputAsJoinedString) -> PushResult.REJECTED
            else -> PushResult.FAILED
        }

        return ForcePushResult(
            result = pushResult,
            backupRef = backupRef,
            errorMessage = if (pushResult != PushResult.SUCCESS) {
                result.errorOutputAsJoinedString
            } else null,
        )
    }

    /**
     * Dry-run push to validate without modifying the remote.
     */
    fun dryRunPush(repo: GitRepository): Boolean {
        val branch = repo.currentBranch ?: return false
        val handler = GitLineHandler(project, repo.root, GitCommand.PUSH)
        handler.addParameters("--dry-run", "--force-with-lease", "origin", branch.name)
        val result = Git.getInstance().runCommand(handler)
        return result.success()
    }

    private fun isLeaseRejection(errorOutput: String): Boolean {
        return errorOutput.contains("stale info") ||
            errorOutput.contains("[rejected]") ||
            errorOutput.contains("failed to push")
    }

    data class ForcePushResult(
        val result: PushResult,
        val backupRef: String?,
        val errorMessage: String?,
    )

    companion object {
        fun getInstance(project: Project): PushService =
            project.service<PushService>()
    }
}
