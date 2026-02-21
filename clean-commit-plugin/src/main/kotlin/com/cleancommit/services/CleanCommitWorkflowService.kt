package com.cleancommit.services

import com.cleancommit.git.push.PushService
import com.cleancommit.git.rebase.RebaseService
import com.cleancommit.git.repository.BranchDetectionService
import com.cleancommit.git.staging.StagingService
import com.cleancommit.model.CleanCommitConfig
import com.cleancommit.model.CleanCommitException
import com.cleancommit.model.StepStatus
import com.cleancommit.settings.CleanCommitSettings
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project

@Service(Service.Level.PROJECT)
class CleanCommitWorkflowService(private val project: Project) {

    /**
     * Execute the full clean commit workflow in a background task.
     *
     * New workflow (matches proven git bash steps):
     * 1. Stash uncommitted changes (if any)
     * 2. Stage + Commit (if includeUncommitted)
     * 3. Checkout target branch
     * 4. Pull latest target branch
     * 5. Checkout back to original branch
     * 6. Rebase onto target
     * 7. Squash via reset --soft (if enabled)
     * 8. Force push with --force-with-lease
     * 9. Restore stash (if stashed)
     */
    fun execute(config: CleanCommitConfig) {
        val stateManager = project.service<CleanCommitStateManager>()
        stateManager.resetWorkflowState()
        stateManager.setRunning(true)

        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Clean Commit", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        executeWorkflow(config, indicator, stateManager)
                    } catch (e: CleanCommitException) {
                        stateManager.setRunning(false)
                        stateManager.setError(e.message)
                        notifyError(e)
                    } catch (e: Exception) {
                        stateManager.setRunning(false)
                        stateManager.setError("Unexpected error: ${e.message}")
                        notifyError(e)
                    }
                }
            }
        )
    }

    private fun executeWorkflow(
        config: CleanCommitConfig,
        indicator: ProgressIndicator,
        stateManager: CleanCommitStateManager,
    ) {
        val branchService = project.service<BranchDetectionService>()
        val rebaseService = project.service<RebaseService>()
        val stagingService = project.service<StagingService>()
        val pushService = project.service<PushService>()

        val repo = branchService.getRepository()
            ?: throw CleanCommitException.NoRepositoryError()

        val currentBranch = repo.currentBranch?.name
            ?: throw CleanCommitException.NoBranchError()

        val steps = stateManager.state.value.planSteps
        var stepIndex = 0

        indicator.isIndeterminate = false
        indicator.fraction = 0.0

        // Track whether we stashed so we can restore later
        var didStash = false

        // Step: Stage all (if includeUnstaged)
        if (config.includeUnstaged) {
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            indicator.text = "Staging all files..."
            stagingService.stageAll(repo)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)
        }

        // Step: Commit (if includeUncommitted)
        if (config.includeUncommitted) {
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            indicator.text = "Committing changes..."
            if (!config.includeUnstaged) {
                stagingService.stageTracked(repo)
            }
            stagingService.commit(repo, config.commitMessage.ifEmpty { "wip: stage changes" })
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)
        }

        // Step: Stash uncommitted changes (only if NOT committing them)
        if (!config.includeUncommitted) {
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            didStash = rebaseService.stashChanges(repo, indicator)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)
        }

        try {
            // Step: Checkout target branch
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            rebaseService.checkoutBranch(repo, config.targetBranch, indicator)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)

            // Step: Pull latest target
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            rebaseService.pullOrigin(repo, config.targetBranch, indicator)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)

            // Step: Checkout back to original branch
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            rebaseService.checkoutBranch(repo, currentBranch, indicator)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)

            // Step: Rebase onto target
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            val rebaseResult = rebaseService.rebaseOnto(repo, config.targetBranch, indicator)

            when (rebaseResult) {
                RebaseService.RebaseResult.SUCCESS -> {
                    stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
                    stepIndex++
                }
                RebaseService.RebaseResult.CONFLICT -> {
                    stateManager.updateStepStatus(stepIndex, StepStatus.FAILED)
                    val conflicts = rebaseService.getConflictingFiles(repo)
                    stateManager.setRunning(false)
                    stateManager.setError("Rebase conflicts in ${conflicts.size} file(s)")
                    notifyConflict(conflicts)
                    return
                }
                RebaseService.RebaseResult.FAILED -> {
                    stateManager.updateStepStatus(stepIndex, StepStatus.FAILED)
                    stateManager.setRunning(false)
                    throw CleanCommitException.SquashFailedError("Rebase failed")
                }
            }
            indicator.fraction = stepProgress(stepIndex, steps.size)

            // Step: Squash (if enabled)
            if (config.squashCommits) {
                stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
                indicator.text = "Squashing commits..."

                // Find merge-base between HEAD and local target branch
                // (we just pulled target, so local target == origin/target)
                val mergeBase = rebaseService.getMergeBase(repo, config.targetBranch)
                    ?: throw CleanCommitException.SquashFailedError(
                        "Could not determine merge-base with ${config.targetBranch}"
                    )

                // Check if there are changes to squash
                val changedFiles = rebaseService.getChangedFilesSinceMergeBase(repo, mergeBase)

                if (changedFiles.isNotEmpty()) {
                    // Use the commit message from the UI
                    val squashMsg = config.squashMessage.ifEmpty {
                        rebaseService.getLastCommitMessage(repo)
                            .ifEmpty { "squash: combined commits" }
                    }

                    val squashResult = rebaseService.squashCommits(
                        repo, mergeBase, squashMsg, indicator
                    )

                    when (squashResult) {
                        RebaseService.RebaseResult.SUCCESS -> {
                            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
                        }
                        else -> {
                            stateManager.updateStepStatus(stepIndex, StepStatus.FAILED)
                            stateManager.setRunning(false)
                            throw CleanCommitException.SquashFailedError("Squash failed")
                        }
                    }
                } else {
                    // No changes to squash — skip
                    stateManager.updateStepStatus(stepIndex, StepStatus.SKIPPED)
                }
                stepIndex++
                indicator.fraction = stepProgress(stepIndex, steps.size)
            }

            // Step: Force push
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            indicator.text = "Pushing with --force-with-lease..."

            val pushResult = pushService.forcePushWithLease(repo)
            stateManager.setLastBackupRef(pushResult.backupRef)

            when (pushResult.result) {
                PushService.PushResult.SUCCESS -> {
                    stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
                    indicator.fraction = 1.0
                    notifySuccess(pushResult.backupRef)
                }
                PushService.PushResult.REJECTED -> {
                    stateManager.updateStepStatus(stepIndex, StepStatus.FAILED)
                    stateManager.setRunning(false)
                    throw CleanCommitException.PushRejectedError(
                        "Remote has new commits. Fetch and retry."
                    )
                }
                PushService.PushResult.FAILED -> {
                    stateManager.updateStepStatus(stepIndex, StepStatus.FAILED)
                    stateManager.setRunning(false)
                    throw CleanCommitException.PushRejectedError(
                        pushResult.errorMessage ?: "Push failed"
                    )
                }
            }
        } finally {
            // Step: Restore stash (always attempt if we stashed)
            if (didStash) {
                rebaseService.stashPop(repo, indicator)
            }
        }

        stateManager.setRunning(false)

        // Refresh repository state after successful workflow
        stateManager.refreshFromRepository()
    }

    /**
     * Execute only the clean steps (stash, checkout, pull, rebase, squash) without pushing.
     * Allows the user to verify the branch looks clean before pushing.
     */
    fun executeClean(config: CleanCommitConfig) {
        val stateManager = project.service<CleanCommitStateManager>()
        stateManager.resetWorkflowState()
        stateManager.setRunning(true)

        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Clean Commit — Cleaning", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        executeCleanOnly(config, indicator, stateManager)
                    } catch (e: CleanCommitException) {
                        stateManager.setRunning(false)
                        stateManager.setError(e.message)
                        notifyError(e)
                    } catch (e: Exception) {
                        stateManager.setRunning(false)
                        stateManager.setError("Unexpected error: ${e.message}")
                        notifyError(e)
                    }
                }
            }
        )
    }

    /**
     * Execute only the force push step.
     * Should be called after executeClean has completed successfully.
     */
    fun executePush() {
        val stateManager = project.service<CleanCommitStateManager>()
        stateManager.setError(null)
        stateManager.setRunning(true)

        ProgressManager.getInstance().run(
            object : Task.Backgroundable(project, "Clean Commit — Pushing", true) {
                override fun run(indicator: ProgressIndicator) {
                    try {
                        executePushOnly(indicator, stateManager)
                    } catch (e: CleanCommitException) {
                        stateManager.setRunning(false)
                        stateManager.setError(e.message)
                        notifyError(e)
                    } catch (e: Exception) {
                        stateManager.setRunning(false)
                        stateManager.setError("Unexpected error: ${e.message}")
                        notifyError(e)
                    }
                }
            }
        )
    }

    private fun executeCleanOnly(
        config: CleanCommitConfig,
        indicator: ProgressIndicator,
        stateManager: CleanCommitStateManager,
    ) {
        val branchService = project.service<BranchDetectionService>()
        val rebaseService = project.service<RebaseService>()
        val stagingService = project.service<StagingService>()

        val repo = branchService.getRepository()
            ?: throw CleanCommitException.NoRepositoryError()

        val currentBranch = repo.currentBranch?.name
            ?: throw CleanCommitException.NoBranchError()

        val steps = stateManager.state.value.planSteps
        var stepIndex = 0

        indicator.isIndeterminate = false
        indicator.fraction = 0.0

        var didStash = false

        // Step: Stage all (if includeUnstaged)
        if (config.includeUnstaged) {
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            indicator.text = "Staging all files..."
            stagingService.stageAll(repo)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)
        }

        // Step: Commit (if includeUncommitted)
        if (config.includeUncommitted) {
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            indicator.text = "Committing changes..."
            if (!config.includeUnstaged) {
                stagingService.stageTracked(repo)
            }
            stagingService.commit(repo, config.commitMessage.ifEmpty { "wip: stage changes" })
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)
        }

        // Step: Stash uncommitted changes (only if NOT committing them)
        if (!config.includeUncommitted) {
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            didStash = rebaseService.stashChanges(repo, indicator)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)
        }

        try {
            // Step: Checkout target branch
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            rebaseService.checkoutBranch(repo, config.targetBranch, indicator)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)

            // Step: Pull latest target
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            rebaseService.pullOrigin(repo, config.targetBranch, indicator)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)

            // Step: Checkout back to original branch
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            rebaseService.checkoutBranch(repo, currentBranch, indicator)
            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
            stepIndex++
            indicator.fraction = stepProgress(stepIndex, steps.size)

            // Step: Rebase onto target
            stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
            val rebaseResult = rebaseService.rebaseOnto(repo, config.targetBranch, indicator)

            when (rebaseResult) {
                RebaseService.RebaseResult.SUCCESS -> {
                    stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
                    stepIndex++
                }
                RebaseService.RebaseResult.CONFLICT -> {
                    stateManager.updateStepStatus(stepIndex, StepStatus.FAILED)
                    val conflicts = rebaseService.getConflictingFiles(repo)
                    stateManager.setRunning(false)
                    stateManager.setError("Rebase conflicts in ${conflicts.size} file(s)")
                    notifyConflict(conflicts)
                    return
                }
                RebaseService.RebaseResult.FAILED -> {
                    stateManager.updateStepStatus(stepIndex, StepStatus.FAILED)
                    stateManager.setRunning(false)
                    throw CleanCommitException.SquashFailedError("Rebase failed")
                }
            }
            indicator.fraction = stepProgress(stepIndex, steps.size)

            // Step: Squash (if enabled)
            if (config.squashCommits) {
                stateManager.updateStepStatus(stepIndex, StepStatus.RUNNING)
                indicator.text = "Squashing commits..."

                val mergeBase = rebaseService.getMergeBase(repo, config.targetBranch)
                    ?: throw CleanCommitException.SquashFailedError(
                        "Could not determine merge-base with ${config.targetBranch}"
                    )

                val changedFiles = rebaseService.getChangedFilesSinceMergeBase(repo, mergeBase)

                if (changedFiles.isNotEmpty()) {
                    val squashMsg = config.squashMessage.ifEmpty {
                        rebaseService.getLastCommitMessage(repo)
                            .ifEmpty { "squash: combined commits" }
                    }

                    val squashResult = rebaseService.squashCommits(
                        repo, mergeBase, squashMsg, indicator
                    )

                    when (squashResult) {
                        RebaseService.RebaseResult.SUCCESS -> {
                            stateManager.updateStepStatus(stepIndex, StepStatus.COMPLETED)
                        }
                        else -> {
                            stateManager.updateStepStatus(stepIndex, StepStatus.FAILED)
                            stateManager.setRunning(false)
                            throw CleanCommitException.SquashFailedError("Squash failed")
                        }
                    }
                } else {
                    stateManager.updateStepStatus(stepIndex, StepStatus.SKIPPED)
                }
                stepIndex++
                indicator.fraction = stepProgress(stepIndex, steps.size)
            }
        } finally {
            if (didStash) {
                rebaseService.stashPop(repo, indicator)
            }
        }

        stateManager.setRunning(false)
        notifyCleanSuccess()
        stateManager.refreshFromRepository()
    }

    private fun executePushOnly(
        indicator: ProgressIndicator,
        stateManager: CleanCommitStateManager,
    ) {
        val branchService = project.service<BranchDetectionService>()
        val pushService = project.service<PushService>()

        val repo = branchService.getRepository()
            ?: throw CleanCommitException.NoRepositoryError()

        indicator.isIndeterminate = false
        indicator.text = "Pushing with --force-with-lease..."

        val pushResult = pushService.forcePushWithLease(repo)
        stateManager.setLastBackupRef(pushResult.backupRef)

        when (pushResult.result) {
            PushService.PushResult.SUCCESS -> {
                stateManager.setRunning(false)
                indicator.fraction = 1.0
                notifySuccess(pushResult.backupRef)
            }
            PushService.PushResult.REJECTED -> {
                stateManager.setRunning(false)
                throw CleanCommitException.PushRejectedError(
                    "Remote has new commits. Fetch and retry."
                )
            }
            PushService.PushResult.FAILED -> {
                stateManager.setRunning(false)
                throw CleanCommitException.PushRejectedError(
                    pushResult.errorMessage ?: "Push failed"
                )
            }
        }

        stateManager.refreshFromRepository()
    }

    private fun notifyCleanSuccess() {
        NotificationGroupManager.getInstance()
            .getNotificationGroup("Clean Commit")
            .createNotification(
                "Clean Commit",
                "Branch cleaned successfully. Ready to push.",
                NotificationType.INFORMATION
            )
            .notify(project)
    }

    /**
     * Validate preconditions without executing anything.
     */
    fun validatePreconditions(config: CleanCommitConfig): List<String> {
        val warnings = mutableListOf<String>()
        val branchService = project.service<BranchDetectionService>()
        val settings = CleanCommitSettings.getInstance(project)

        val repo = branchService.getRepository()
        if (repo == null) {
            warnings.add("No Git repository found")
            return warnings
        }

        val currentBranch = repo.currentBranch
        if (currentBranch == null) {
            warnings.add("HEAD is detached")
            return warnings
        }

        if (currentBranch.name in settings.state.protectedBranches) {
            warnings.add("Current branch '${currentBranch.name}' is protected — force push will be blocked")
        }

        if (config.includeUncommitted && config.commitMessage.isBlank()) {
            warnings.add("Commit message is empty")
        }

        if (config.squashCommits) {
            warnings.add("Squash rewrites history — use only on private branches")
        }

        return warnings
    }

    private fun notifySuccess(backupRef: String?) {
        val message = buildString {
            append("Clean commit completed successfully.")
            if (backupRef != null) {
                append("\nPrevious state saved to $backupRef")
            }
        }
        NotificationGroupManager.getInstance()
            .getNotificationGroup("Clean Commit")
            .createNotification("Clean Commit", message, NotificationType.INFORMATION)
            .notify(project)
    }

    private fun notifyConflict(conflictingFiles: List<String>) {
        val fileList = conflictingFiles.take(5).joinToString("\n  • ", prefix = "\n  • ")
        val suffix = if (conflictingFiles.size > 5) {
            "\n  ... and ${conflictingFiles.size - 5} more"
        } else ""

        NotificationGroupManager.getInstance()
            .getNotificationGroup("Clean Commit")
            .createNotification(
                "Rebase Conflict",
                "Resolve conflicts and continue:$fileList$suffix",
                NotificationType.WARNING
            )
            .notify(project)
    }

    private fun notifyError(e: Exception) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup("Clean Commit")
            .createNotification(
                "Clean Commit Failed",
                e.message ?: "Unknown error",
                NotificationType.ERROR
            )
            .notify(project)
    }

    private fun stepProgress(current: Int, total: Int): Double {
        return if (total > 0) current.toDouble() / total else 0.0
    }

    companion object {
        fun getInstance(project: Project): CleanCommitWorkflowService =
            project.service<CleanCommitWorkflowService>()
    }
}
