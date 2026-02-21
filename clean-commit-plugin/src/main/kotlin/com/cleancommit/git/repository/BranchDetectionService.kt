package com.cleancommit.git.repository

import com.cleancommit.model.BranchInfo
import com.cleancommit.model.CommitInfo
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.vcs.changes.Change
import com.intellij.openapi.vcs.changes.ChangeListManager
import git4idea.history.GitHistoryUtils
import git4idea.repo.GitRepository
import git4idea.repo.GitRepositoryManager

@Service(Service.Level.PROJECT)
class BranchDetectionService(private val project: Project) {

    fun getRepository(): GitRepository? {
        val manager = GitRepositoryManager.getInstance(project)
        return manager.repositories.firstOrNull()
    }

    fun getCurrentBranch(): BranchInfo? {
        val repo = getRepository() ?: return null
        val branch = repo.currentBranch ?: return null
        val trackInfo = repo.branchTrackInfos.find { it.localBranch == branch }

        return BranchInfo(
            name = branch.name,
            remoteName = trackInfo?.remote?.name,
            isRemote = false,
            isDefault = branch.name in DEFAULT_BRANCHES,
            trackingBranch = trackInfo?.remoteBranch?.nameForLocalOperations,
            commitsBehind = 0,
            commitsAhead = 0,
        )
    }

    fun getRemoteBranches(): List<BranchInfo> {
        val repo = getRepository() ?: return emptyList()
        return repo.branches.remoteBranches.map { remoteBranch ->
            BranchInfo(
                name = remoteBranch.nameForRemoteOperations,
                remoteName = remoteBranch.remote.name,
                isRemote = true,
                isDefault = remoteBranch.nameForRemoteOperations in DEFAULT_BRANCHES,
                trackingBranch = null,
                commitsBehind = 0,
                commitsAhead = 0,
            )
        }
    }

    /**
     * Returns quick-select branch names (develop, master, main) that exist on remote.
     */
    fun getQuickSelectBranches(): List<String> {
        val remoteBranchNames = getRemoteBranches().map { it.name }.toSet()
        return DEFAULT_BRANCHES.filter { it in remoteBranchNames }
    }

    /**
     * Returns all remote branches except the quick-select ones.
     */
    fun getOtherRemoteBranches(): List<String> {
        val quickSelect = DEFAULT_BRANCHES.toSet()
        return getRemoteBranches()
            .map { it.name }
            .filter { it !in quickSelect }
            .distinct()
            .sorted()
    }

    /**
     * Returns commits on the current branch since it diverged from the target.
     */
    fun getCommitsOnBranch(targetBranch: String): List<CommitInfo> {
        val repo = getRepository() ?: return emptyList()
        return try {
            val commits = GitHistoryUtils.history(
                project,
                repo.root,
                "origin/$targetBranch..HEAD"
            )
            commits.map { commit ->
                CommitInfo(
                    hash = commit.id.toShortString(),
                    fullHash = commit.id.asString(),
                    message = commit.subject,
                    timestamp = commit.authorTime,
                    author = commit.author.name,
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * Returns change statistics for the hygiene bar.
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
        val DEFAULT_BRANCHES = listOf("develop", "master", "main")

        fun getInstance(project: Project): BranchDetectionService =
            project.service<BranchDetectionService>()
    }
}
