package com.cleancommit.services

import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import git4idea.repo.GitRepository
import git4idea.repo.GitRepositoryChangeListener

class CleanCommitStartupActivity : ProjectActivity {

    override suspend fun execute(project: Project) {
        val stateManager = project.service<CleanCommitStateManager>()

        // Initial refresh of branch and file status
        stateManager.refreshFromRepository()

        // Subscribe to Git repository changes (branch switch, fetch, commit, etc.)
        project.messageBus.connect().subscribe(
            GitRepository.GIT_REPO_CHANGE,
            GitRepositoryChangeListener {
                stateManager.refreshFromRepository()
            }
        )
    }
}
