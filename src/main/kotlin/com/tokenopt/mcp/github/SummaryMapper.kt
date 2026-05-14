package com.tokenopt.mcp.github

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Pulls the fields we care about out of GitHub's verbose JSON. Tolerant
 * of missing fields — GitHub's schemas vary by endpoint (e.g. /issues
 * returns PRs mixed in, which have slightly different shapes).
 */
object SummaryMapper {

    fun toIssueSummary(obj: JsonObject): IssueSummary = IssueSummary(
        number = obj.int("number") ?: 0,
        title = obj.str("title") ?: "",
        state = obj.str("state") ?: "unknown",
        author = (obj["user"] as? JsonObject)?.str("login"),
        labels = (obj["labels"] as? JsonArray).orEmpty().mapNotNull {
            (it as? JsonObject)?.str("name")
        },
        commentsCount = obj.int("comments") ?: 0,
        updatedAt = obj.str("updated_at") ?: "",
        url = obj.str("html_url") ?: "",
    )

    fun toRepoSummary(obj: JsonObject): RepoSummary = RepoSummary(
        fullName = obj.str("full_name") ?: "",
        description = obj.str("description"),
        language = obj.str("language"),
        stars = obj.int("stargazers_count") ?: 0,
        openIssues = obj.int("open_issues_count") ?: 0,
        updatedAt = obj.str("updated_at") ?: "",
        url = obj.str("html_url") ?: "",
    )

    private fun JsonObject.str(key: String): String? =
        this[key]?.takeIf { it !is kotlinx.serialization.json.JsonNull }
            ?.jsonPrimitive?.contentOrNullSafe()

    private fun JsonObject.int(key: String): Int? =
        this[key]?.takeIf { it !is kotlinx.serialization.json.JsonNull }
            ?.jsonPrimitive?.contentOrNullSafe()?.toIntOrNull()

    private fun JsonArray?.orEmpty(): JsonArray = this ?: JsonArray(emptyList())

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
        runCatching { content }.getOrNull()
}
