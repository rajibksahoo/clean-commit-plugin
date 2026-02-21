package com.cleancommit.ui.dialogs

import com.cleancommit.git.rebase.RebaseService
import com.cleancommit.git.repository.BranchDetectionService
import com.intellij.notification.NotificationAction
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project

/**
 * Shows balloon notifications for rebase conflicts with
 * actionable links to open the merge tool or abort the rebase.
 */
class ConflictResolutionNotifier(private val project: Project) {

    fun notifyConflict(conflictingFiles: List<String>) {
        val fileList = conflictingFiles.take(5).joinToString(", ")
        val suffix = if (conflictingFiles.size > 5) {
            " and ${conflictingFiles.size - 5} more"
        } else ""

        val notification = NotificationGroupManager.getInstance()
            .getNotificationGroup("Clean Commit")
            .createNotification(
                "Rebase Conflict",
                "Conflicts detected in: $fileList$suffix\nResolve conflicts and re-run Clean Commit.",
                NotificationType.WARNING,
            )

        notification.addAction(
            NotificationAction.createSimpleExpiring("Abort Rebase") {
                val repo = project.service<BranchDetectionService>().getRepository()
                if (repo != null) {
                    project.service<RebaseService>().abortRebase(repo)
                }
            }
        )

        notification.notify(project)
    }
}
