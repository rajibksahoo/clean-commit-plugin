package com.cleancommit.settings

import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.project.Project
import com.intellij.ui.dsl.builder.COLUMNS_LARGE
import com.intellij.ui.dsl.builder.COLUMNS_MEDIUM
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.columns
import com.intellij.ui.dsl.builder.panel

class CleanCommitConfigurable(private val project: Project) :
    BoundConfigurable("Clean Commit") {

    override fun getDisplayName(): String = "Clean Commit"

    override fun createPanel() = panel {
        val settings = CleanCommitSettings.getInstance(project)
        val state = settings.state

        group("Defaults") {
            row("Default target branch:") {
                textField()
                    .bindText(state::defaultTargetBranch)
                    .columns(COLUMNS_MEDIUM)
            }
            row {
                checkBox("Squash commits by default")
                    .bindSelected(state::alwaysSquash)
            }
            row {
                checkBox("Include uncommitted changes by default")
                    .bindSelected(state::includeUncommittedByDefault)
            }
        }

        group("Safety") {
            row {
                checkBox("Confirm before force push")
                    .bindSelected(state::confirmBeforeForcePush)
            }
            row {
                checkBox("Create backup ref before force push")
                    .bindSelected(state::createBackupRefBeforeForcePush)
            }
            row("Protected branches (comma-separated):") {
                textField()
                    .bindText(
                        { state.protectedBranches.joinToString(", ") },
                        { value ->
                            state.protectedBranches.clear()
                            state.protectedBranches.addAll(
                                value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            )
                        }
                    )
                    .columns(COLUMNS_LARGE)
            }
        }

        group("UI") {
            row {
                checkBox("Show command preview")
                    .bindSelected(state::showCommandPreview)
            }
        }
    }
}
