package com.cleancommit.ui.dialogs

import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent

/**
 * Force-push confirmation dialog matching the HTML mockup's modal.
 * Shows branch name, --force-with-lease explanation, and cancel/confirm actions.
 */
class ForcePushConfirmDialog(
    project: Project,
    private val branchName: String,
    private val warnings: List<String> = emptyList(),
) : DialogWrapper(project) {

    init {
        title = "Force Push Confirmation"
        setOKButtonText("Force Push")
        setCancelButtonText("Cancel")
        init()
    }

    override fun createCenterPanel(): JComponent = panel {
        row {
            label("This will force-push to the remote branch using --force-with-lease.")
        }
        row {
            label("Branch: origin/$branchName").bold()
        }

        if (warnings.isNotEmpty()) {
            separator()
            group("Warnings") {
                warnings.forEach { warning ->
                    row {
                        label("⚠ $warning")
                    }
                }
            }
        }

        separator()
        row {
            comment(
                "--force-with-lease is safer than --force — it will reject the push " +
                    "if the remote has commits you haven't fetched. " +
                    "Existing remote history will still be rewritten."
            )
        }
    }
}
