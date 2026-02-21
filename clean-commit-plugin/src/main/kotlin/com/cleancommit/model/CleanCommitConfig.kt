package com.cleancommit.model

data class CleanCommitConfig(
    val targetBranch: String = "develop",
    val squashCommits: Boolean = true,
    val includeUncommitted: Boolean = true,
    val includeUnstaged: Boolean = false,
    val commitMessage: String = "",
    val squashMessage: String = "",
)
