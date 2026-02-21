package com.cleancommit.model

data class BranchInfo(
    val name: String,
    val remoteName: String? = null,
    val isRemote: Boolean = false,
    val isDefault: Boolean = false,
    val trackingBranch: String? = null,
    val commitsBehind: Int = 0,
    val commitsAhead: Int = 0,
) {
    val fullRemoteName: String
        get() = if (remoteName != null) "$remoteName/$name" else name
}
