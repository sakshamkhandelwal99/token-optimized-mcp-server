package com.tokenopt.mcp.github

import kotlinx.serialization.Serializable

/**
 * Hand-curated summaries: the smallest field set that supports common
 * agent workflows (triage, search, navigation).
 *
 * Adding fields here is a deliberate tradeoff — every new field is bytes
 * paid on every response. Most agents that need more should switch to
 * `mode: "full"` or use field projection.
 */
@Serializable
data class IssueSummary(
    val number: Int,
    val title: String,
    val state: String,
    val author: String?,
    val labels: List<String>,
    val commentsCount: Int,
    val updatedAt: String,
    val url: String,
)

@Serializable
data class RepoSummary(
    val fullName: String,
    val description: String?,
    val language: String?,
    val stars: Int,
    val openIssues: Int,
    val updatedAt: String,
    val url: String,
)

@Serializable
data class PaginatedResponse<T>(
    val items: List<T>,
    val nextCursor: String? = null,
    val truncated: Boolean = false,
    val estimatedTokens: Int,
)
