package com.cleancommit.model

sealed class CleanCommitException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {

    class ProtectedBranchError(val branchName: String) :
        CleanCommitException("Cannot force-push to protected branch: $branchName")

    class RebaseConflictError(val conflictingFiles: List<String>) :
        CleanCommitException("Rebase conflict in ${conflictingFiles.size} file(s)")

    class PushRejectedError(reason: String) :
        CleanCommitException("Push rejected: $reason")

    class NoRepositoryError :
        CleanCommitException("No Git repository found in current project")

    class NoBranchError :
        CleanCommitException("HEAD is detached; cannot determine current branch")

    class WorkflowCancelled :
        CleanCommitException("Workflow cancelled by user")

    class FetchFailedError(remote: String, cause: Throwable? = null) :
        CleanCommitException("Failed to fetch from remote: $remote", cause)

    class SquashFailedError(reason: String) :
        CleanCommitException("Squash failed: $reason")
}
