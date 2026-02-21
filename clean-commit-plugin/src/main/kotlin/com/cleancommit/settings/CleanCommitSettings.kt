package com.cleancommit.settings

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project

@Service(Service.Level.PROJECT)
@State(
    name = "CleanCommitSettings",
    storages = [Storage(StoragePathMacros.WORKSPACE_FILE)]
)
class CleanCommitSettings : PersistentStateComponent<CleanCommitSettings.State> {

    data class State(
        var defaultTargetBranch: String = "develop",
        var alwaysSquash: Boolean = true,
        var includeUncommittedByDefault: Boolean = true,
        var protectedBranches: MutableList<String> = mutableListOf("main", "master"),
        var confirmBeforeForcePush: Boolean = true,
        var createBackupRefBeforeForcePush: Boolean = true,
        var showCommandPreview: Boolean = true,
    )

    private var myState = State()

    override fun getState(): State = myState

    override fun loadState(state: State) {
        myState = state
    }

    companion object {
        fun getInstance(project: Project): CleanCommitSettings =
            project.service<CleanCommitSettings>()
    }
}
