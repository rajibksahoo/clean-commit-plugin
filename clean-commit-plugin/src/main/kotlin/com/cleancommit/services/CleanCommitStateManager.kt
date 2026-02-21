package com.cleancommit.services

import com.cleancommit.git.rebase.RebaseService
import com.cleancommit.git.repository.BranchDetectionService
import com.cleancommit.git.staging.StagingService
import com.cleancommit.model.BranchInfo
import com.cleancommit.model.CommitInfo
import com.cleancommit.model.CommitPlanStep
import com.cleancommit.model.StepStatus
import com.cleancommit.settings.CleanCommitSettings
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Service(Service.Level.PROJECT)
class CleanCommitStateManager(private val project: Project) {

    data class UiState(
        val currentBranch: BranchInfo? = null,
        val targetBranch: String = "develop",
        val quickSelectBranches: List<String> = emptyList(),
        val otherBranches: List<String> = emptyList(),
        val squashEnabled: Boolean = true,
        val includeUncommitted: Boolean = true,
        val includeUnstaged: Boolean = false,
        val commitMessage: String = "",
        val squashMessage: String = "",
        val lastCommitMessage: String = "",
        val commitsToSquash: List<CommitInfo> = emptyList(),
        val changeStats: ChangeStatsSnapshot? = null,
        val workflowStepIndex: Int = -1,
        val planSteps: List<CommitPlanStep> = emptyList(),
        val errorMessage: String? = null,
        val isRunning: Boolean = false,
        val lastBackupRef: String? = null,
    )

    data class ChangeStatsSnapshot(
        val modified: Int,
        val untracked: Int,
        val commitsBehind: Int,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun updateTargetBranch(branch: String) {
        _state.value = _state.value.copy(targetBranch = branch)
        refreshCommitsToSquash()
        refreshPlanSteps()
    }

    fun toggleSquash(enabled: Boolean) {
        _state.value = _state.value.copy(squashEnabled = enabled)
        if (enabled) refreshCommitsToSquash()
        refreshPlanSteps()
    }

    fun toggleIncludeUncommitted(enabled: Boolean) {
        _state.value = _state.value.copy(includeUncommitted = enabled)
        refreshPlanSteps()
    }

    fun toggleIncludeUnstaged(enabled: Boolean) {
        _state.value = _state.value.copy(includeUnstaged = enabled)
        refreshPlanSteps()
    }

    fun updateCommitMessage(message: String) {
        _state.value = _state.value.copy(commitMessage = message)
        refreshPlanSteps()
    }

    fun updateSquashMessage(message: String) {
        _state.value = _state.value.copy(squashMessage = message)
        refreshPlanSteps()
    }

    fun setRunning(running: Boolean) {
        _state.value = _state.value.copy(isRunning = running)
    }

    fun updateStepStatus(stepIndex: Int, status: StepStatus) {
        val steps = _state.value.planSteps.toMutableList()
        if (stepIndex in steps.indices) {
            steps[stepIndex] = steps[stepIndex].copy(status = status)
            _state.value = _state.value.copy(
                planSteps = steps,
                workflowStepIndex = stepIndex,
            )
        }
    }

    fun setError(message: String?) {
        _state.value = _state.value.copy(errorMessage = message)
    }

    fun setLastBackupRef(ref: String?) {
        _state.value = _state.value.copy(lastBackupRef = ref)
    }

    /**
     * Refresh all branch and file status information from the repository.
     */
    fun refreshFromRepository() {
        val branchService = project.service<BranchDetectionService>()
        val rebaseService = project.service<RebaseService>()
        val stagingService = project.service<StagingService>()

        val currentBranch = branchService.getCurrentBranch()
        val quickSelect = branchService.getQuickSelectBranches()
        val others = branchService.getOtherRemoteBranches()
        val changeStats = stagingService.getChangeStats()

        // Get last commit message to pre-fill the squash message field
        val repo = branchService.getRepository()
        val lastMsg = if (repo != null) rebaseService.getLastCommitMessage(repo) else ""

        val settings = CleanCommitSettings.getInstance(project)
        val defaultTarget = if (settings.state.defaultTargetBranch in quickSelect) {
            settings.state.defaultTargetBranch
        } else {
            quickSelect.firstOrNull() ?: settings.state.defaultTargetBranch
        }

        _state.value = _state.value.copy(
            currentBranch = currentBranch,
            targetBranch = defaultTarget,
            quickSelectBranches = quickSelect,
            otherBranches = others,
            squashEnabled = settings.state.alwaysSquash,
            includeUncommitted = settings.state.includeUncommittedByDefault,
            lastCommitMessage = lastMsg,
            changeStats = ChangeStatsSnapshot(
                modified = changeStats.totalModified,
                untracked = changeStats.untracked,
                commitsBehind = currentBranch?.commitsBehind ?: 0,
            ),
        )

        refreshCommitsToSquash()
        refreshPlanSteps()
    }

    fun resetToDefaults() {
        val settings = CleanCommitSettings.getInstance(project)
        _state.value = _state.value.copy(
            targetBranch = settings.state.defaultTargetBranch,
            squashEnabled = settings.state.alwaysSquash,
            includeUncommitted = settings.state.includeUncommittedByDefault,
            includeUnstaged = false,
            commitMessage = "",
            squashMessage = "",
            errorMessage = null,
            isRunning = false,
            lastBackupRef = null,
        )
        refreshCommitsToSquash()
        refreshPlanSteps()
    }

    fun resetWorkflowState() {
        val steps = _state.value.planSteps.map {
            it.copy(status = StepStatus.PENDING)
        }
        _state.value = _state.value.copy(
            planSteps = steps,
            workflowStepIndex = -1,
            isRunning = false,
            errorMessage = null,
        )
    }

    private fun refreshCommitsToSquash() {
        if (!_state.value.squashEnabled) {
            _state.value = _state.value.copy(commitsToSquash = emptyList())
            return
        }
        val branchService = project.service<BranchDetectionService>()
        val commits = branchService.getCommitsOnBranch(_state.value.targetBranch)
        _state.value = _state.value.copy(commitsToSquash = commits)
    }

    /**
     * Build the command preview steps based on current state.
     */
    private fun refreshPlanSteps() {
        val s = _state.value
        val branchName = s.currentBranch?.name ?: "<branch>"
        val target = s.targetBranch
        val steps = mutableListOf<CommitPlanStep>()
        var order = 1

        // Stage all files (only if include unstaged is ON)
        if (s.includeUnstaged) {
            steps.add(CommitPlanStep(
                order = order++,
                description = "Stage all files",
                gitCommand = "git add -A",
            ))
        }

        // Commit staged changes (only if include uncommitted is ON)
        if (s.includeUncommitted) {
            val msg = s.commitMessage.ifEmpty { "<commit message>" }.take(20).let {
                if (s.commitMessage.length > 20) "$it..." else it
            }
            steps.add(CommitPlanStep(
                order = order++,
                description = "Commit staged changes",
                gitCommand = "git commit -m \"$msg\"",
            ))
        }

        // Stash (only if include uncommitted is OFF)
        if (!s.includeUncommitted) {
            steps.add(CommitPlanStep(
                order = order++,
                description = "Stash uncommitted changes",
                gitCommand = "git stash push -m \"clean-commit-auto-stash\"",
            ))
        }

        // Checkout target
        steps.add(CommitPlanStep(
            order = order++,
            description = "Checkout $target",
            gitCommand = "git checkout $target",
        ))

        // Pull latest target
        steps.add(CommitPlanStep(
            order = order++,
            description = "Pull latest $target",
            gitCommand = "git pull origin $target",
        ))

        // Checkout back
        steps.add(CommitPlanStep(
            order = order++,
            description = "Checkout $branchName",
            gitCommand = "git checkout $branchName",
        ))

        // Rebase onto target
        steps.add(CommitPlanStep(
            order = order++,
            description = "Rebase onto $target",
            gitCommand = "git rebase $target",
        ))

        // Squash (only if squash is ON)
        if (s.squashEnabled) {
            val commitCount = s.commitsToSquash.size
            val sqMsg = s.squashMessage.ifEmpty { "<squash message>" }.take(20).let {
                if (s.squashMessage.length > 20) "$it..." else it
            }
            steps.add(CommitPlanStep(
                order = order++,
                description = "Squash $commitCount commits",
                gitCommand = "git reset --soft \$(merge-base) && git commit -m \"$sqMsg\"",
            ))
        }

        // Force push
        steps.add(CommitPlanStep(
            order = order++,
            description = "Force push with lease",
            gitCommand = "git push --force-with-lease origin $branchName",
        ))

        // Restore stash (only if include uncommitted is OFF)
        if (!s.includeUncommitted) {
            steps.add(CommitPlanStep(
                order = order++,
                description = "Restore stash",
                gitCommand = "git stash pop",
            ))
        }

        _state.value = _state.value.copy(planSteps = steps)
    }

    companion object {
        fun getInstance(project: Project): CleanCommitStateManager =
            project.service<CleanCommitStateManager>()
    }
}
