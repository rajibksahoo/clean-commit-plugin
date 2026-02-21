package com.cleancommit.git.staging

import com.cleancommit.model.CleanCommitException
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.vcs.changes.Change
import com.intellij.openapi.vcs.changes.ChangeListManager
import git4idea.commands.Git
import git4idea.commands.GitCommand
import git4idea.commands.GitLineHandler
import git4idea.repo.GitRepository

@Service(Service.Level.PROJECT)
class StagingService(private val project: Project) {

    /**
     * Stage all modified and untracked files (git add -A).
     */
    fun stageAll(repo: GitRepository) {
        val handler = GitLineHandler(project, repo.root, GitCommand.ADD)
        handler.addParameters("-A")
        val result = Git.getInstance().runCommand(handler)
        if (!result.success()) {
            throw CleanCommitException.SquashFailedError(
                "Failed to stage files: ${result.errorOutputAsJoinedString}"
            )
        }
    }

    /**
     * Stage only already-tracked modified files (git add -u).
     */
    fun stageTracked(repo: GitRepository) {
        val handler = GitLineHandler(project, repo.root, GitCommand.ADD)
        handler.addParameters("-u")
        val result = Git.getInstance().runCommand(handler)
        if (!result.success()) {
            throw CleanCommitException.SquashFailedError(
                "Failed to stage tracked files: ${result.errorOutputAsJoinedString}"
            )
        }
    }

    /**
     * Commit staged files with the given message.
     */
    fun commit(repo: GitRepository, message: String) {
        val handler = GitLineHandler(project, repo.root, GitCommand.COMMIT)
        handler.addParameters("-m", message)
        val result = Git.getInstance().runCommand(handler)
        if (!result.success()) {
            // "nothing to commit" is not a failure
            if (result.errorOutputAsJoinedString.contains("nothing to commit")) {
                return
            }
            throw CleanCommitException.SquashFailedError(
                "Commit failed: ${result.errorOutputAsJoinedString}"
            )
        }
    }

    /**
     * Returns counts of different change types for the hygiene bar display.
     */
    fun getChangeStats(): ChangeStats {
        val changeListManager = ChangeListManager.getInstance(project)
        val changes = changeListManager.allChanges
        val unversioned = changeListManager.unversionedFilesPaths

        return ChangeStats(
            modified = changes.count {
                it.type == Change.Type.MODIFICATION || it.type == Change.Type.MOVED
            },
            added = changes.count { it.type == Change.Type.NEW },
            deleted = changes.count { it.type == Change.Type.DELETED },
            untracked = unversioned.size,
        )
    }

    data class ChangeStats(
        val modified: Int,
        val added: Int,
        val deleted: Int,
        val untracked: Int,
    ) {
        val totalModified: Int get() = modified + added + deleted
    }

    companion object {
        fun getInstance(project: Project): StagingService =
            project.service<StagingService>()
    }
}
