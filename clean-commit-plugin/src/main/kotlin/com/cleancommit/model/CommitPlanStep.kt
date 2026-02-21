package com.cleancommit.model

data class CommitInfo(
    val hash: String,
    val fullHash: String,
    val message: String,
    val timestamp: Long,
    val author: String,
)

data class CommitPlanStep(
    val order: Int,
    val description: String,
    val gitCommand: String,
    val status: StepStatus = StepStatus.PENDING,
)

enum class StepStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED,
    SKIPPED,
}
