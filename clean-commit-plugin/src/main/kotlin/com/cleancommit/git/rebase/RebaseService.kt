package com.cleancommit.git.rebase

import com.cleancommit.model.CleanCommitException
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.project.Project
import git4idea.commands.Git
import git4idea.commands.GitCommand
import git4idea.commands.GitLineHandler
import git4idea.repo.GitRepository

@Service(Service.Level.PROJECT)
class RebaseService(private val project: Project) {

    enum class RebaseResult {
        SUCCESS,
        CONFLICT,
        FAILED,
    }

    /**
     * Stash any uncommitted changes. Returns true if a stash was created.
     */
    fun stashChanges(repo: GitRepository, indicator: ProgressIndicator): Boolean {
        indicator.text = "Stashing uncommitted changes..."
        val handler = GitLineHandler(project, repo.root, GitCommand.STASH)
        handler.addParameters("push", "-m", "clean-commit-auto-stash")
        val result = Git.getInstance().runCommand(handler)
        // "No local changes to save" means nothing was stashed
        return result.success() &&
            !result.errorOutputAsJoinedString.contains("No local changes to save")
    }

    /**
     * Pop the most recent stash entry.
     */
    fun stashPop(repo: GitRepository, indicator: ProgressIndicator) {
        indicator.text = "Restoring stashed changes..."
        val handler = GitLineHandler(project, repo.root, GitCommand.STASH)
        handler.addParameters("pop")
        Git.getInstance().runCommand(handler)
    }

    /**
     * Checkout the target branch.
     */
    fun checkoutBranch(repo: GitRepository, branchName: String, indicator: ProgressIndicator) {
        indicator.text = "Switching to $branchName..."
        val handler = GitLineHandler(project, repo.root, GitCommand.CHECKOUT)
        handler.addParameters(branchName)
        val result = Git.getInstance().runCommand(handler)
        if (!result.success()) {
            throw CleanCommitException.FetchFailedError(
                "Failed to checkout $branchName: ${result.errorOutputAsJoinedString}"
            )
        }
    }

    /**
     * Pull latest from origin for the current branch.
     */
    fun pullOrigin(repo: GitRepository, branchName: String, indicator: ProgressIndicator) {
        indicator.text = "Pulling latest $branchName from origin..."
        val handler = GitLineHandler(project, repo.root, GitCommand.PULL)
        handler.addParameters("origin", branchName)
        val result = Git.getInstance().runCommand(handler)
        if (!result.success()) {
            throw CleanCommitException.FetchFailedError(
                "Failed to pull $branchName: ${result.errorOutputAsJoinedString}"
            )
        }
    }

    /**
     * Rebase current branch onto a local branch (not origin/branch).
     */
    fun rebaseOnto(
        repo: GitRepository,
        targetBranch: String,
        indicator: ProgressIndicator,
    ): RebaseResult {
        indicator.text = "Rebasing onto $targetBranch..."
        val handler = GitLineHandler(project, repo.root, GitCommand.REBASE)
        handler.addParameters(targetBranch)

        val result = Git.getInstance().runCommand(handler)

        return when {
            result.success() -> RebaseResult.SUCCESS
            hasConflicts(repo) -> RebaseResult.CONFLICT
            else -> RebaseResult.FAILED
        }
    }

    /**
     * Get the merge-base between HEAD and a target ref.
     */
    fun getMergeBase(repo: GitRepository, targetRef: String): String? {
        val handler = GitLineHandler(project, repo.root, GitCommand.MERGE_BASE)
        handler.addParameters("HEAD", targetRef)
        val result = Git.getInstance().runCommand(handler)
        return if (result.success()) {
            result.output.firstOrNull { it.isNotBlank() }?.trim()
        } else {
            null
        }
    }

    /**
     * Check if there are changes between merge-base and HEAD.
     */
    fun getChangedFilesSinceMergeBase(repo: GitRepository, mergeBase: String): List<String> {
        val handler = GitLineHandler(project, repo.root, GitCommand.DIFF)
        handler.addParameters("--name-only", mergeBase, "HEAD")
        val result = Git.getInstance().runCommand(handler)
        return if (result.success()) {
            result.output.filter { it.isNotBlank() }
        } else {
            emptyList()
        }
    }

    /**
     * Squash all commits since merge-base into a single commit using reset --soft.
     * This is reliable across all platforms (no GIT_SEQUENCE_EDITOR needed).
     */
    fun squashCommits(
        repo: GitRepository,
        mergeBase: String,
        squashMessage: String,
        indicator: ProgressIndicator,
    ): RebaseResult {
        indicator.text = "Squashing commits..."

        // Step 1: git reset --soft <merge_base>
        val resetHandler = GitLineHandler(project, repo.root, GitCommand.RESET)
        resetHandler.addParameters("--soft", mergeBase)
        val resetResult = Git.getInstance().runCommand(resetHandler)

        if (!resetResult.success()) {
            throw CleanCommitException.SquashFailedError(
                "Reset failed: ${resetResult.errorOutputAsJoinedString}"
            )
        }

        // Step 2: git commit -m "<message>"
        val commitHandler = GitLineHandler(project, repo.root, GitCommand.COMMIT)
        commitHandler.addParameters("-m", squashMessage)
        val commitResult = Git.getInstance().runCommand(commitHandler)

        if (!commitResult.success()) {
            if (commitResult.errorOutputAsJoinedString.contains("nothing to commit")) {
                return RebaseResult.SUCCESS
            }
            throw CleanCommitException.SquashFailedError(
                "Commit after squash failed: ${commitResult.errorOutputAsJoinedString}"
            )
        }

        return RebaseResult.SUCCESS
    }

    /**
     * Get the last commit message on the current branch.
     */
    fun getLastCommitMessage(repo: GitRepository): String {
        val handler = GitLineHandler(project, repo.root, GitCommand.LOG)
        handler.addParameters("-1", "--pretty=format:%B")
        val result = Git.getInstance().runCommand(handler)
        return if (result.success()) {
            result.output.joinToString("\n").trim()
        } else {
            ""
        }
    }

    /**
     * Abort an in-progress rebase.
     */
    fun abortRebase(repo: GitRepository) {
        val handler = GitLineHandler(project, repo.root, GitCommand.REBASE)
        handler.addParameters("--abort")
        Git.getInstance().runCommand(handler)
    }

    /**
     * Get list of files with conflicts during an active rebase.
     */
    fun getConflictingFiles(repo: GitRepository): List<String> {
        val handler = GitLineHandler(project, repo.root, GitCommand.DIFF)
        handler.addParameters("--name-only", "--diff-filter=U")
        val result = Git.getInstance().runCommand(handler)
        return if (result.success()) {
            result.output.filter { it.isNotBlank() }
        } else {
            emptyList()
        }
    }

    private fun hasConflicts(repo: GitRepository): Boolean {
        val handler = GitLineHandler(project, repo.root, GitCommand.DIFF)
        handler.addParameters("--name-only", "--diff-filter=U")
        val result = Git.getInstance().runCommand(handler)
        return result.success() && result.output.any { it.isNotBlank() }
    }

    companion object {
        fun getInstance(project: Project): RebaseService =
            project.service<RebaseService>()
    }
}
