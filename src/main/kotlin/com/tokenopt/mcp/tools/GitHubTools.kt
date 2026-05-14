package com.tokenopt.mcp.tools

import com.tokenopt.mcp.github.GitHubClient
import com.tokenopt.mcp.github.PaginatedResponse
import com.tokenopt.mcp.github.SummaryMapper
import com.tokenopt.mcp.optimization.Cursor
import com.tokenopt.mcp.optimization.FieldProjector
import com.tokenopt.mcp.optimization.TokenEstimator
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement

/**
 * Tool surface for the MCP server.
 *
 * Each tool offers two knobs:
 *
 *  - `mode`: "summary" (default — curated lean fields) or "full" (raw)
 *  - `fields`: optional projection paths (dot notation, "*" wildcards)
 *
 * Plus a token budget that, when exceeded, truncates and returns a
 * continuation cursor. The combination of summary mode + projection +
 * truncation typically reduces issue-list responses by 80-95% vs. the
 * raw GitHub payload.
 */
class GitHubTools(private val client: GitHubClient) {

    private val json = Json { prettyPrint = false; encodeDefaults = true }

    suspend fun listIssues(
        owner: String,
        repo: String,
        state: String = "open",
        mode: String = "summary",
        fields: List<String>? = null,
        cursor: String? = null,
        pageSize: Int = 30,
        tokenBudget: Int = DEFAULT_TOKEN_BUDGET,
    ): String {
        val resolvedCursor = cursor?.let { Cursor.decode(it) }
            ?: Cursor(offset = 0, pageSize = pageSize)
        val page = resolvedCursor.offset / resolvedCursor.pageSize + 1

        val raw = client.listIssues(owner, repo, state, resolvedCursor.pageSize, page)
        val items = (raw as? JsonArray) ?: JsonArray(emptyList())

        val processed: List<JsonElement> = items.map { item ->
            val obj = item as JsonObject
            when (mode) {
                "summary" -> json.encodeToJsonElement(SummaryMapper.toIssueSummary(obj))
                "full" -> if (fields != null) FieldProjector.project(obj, fields) else obj
                else -> throw IllegalArgumentException("mode must be 'summary' or 'full'")
            }
        }

        val truncated = applyTokenBudget(processed, tokenBudget)
        val nextCursor = when {
            truncated.size < processed.size ->
                Cursor(resolvedCursor.offset + truncated.size, resolvedCursor.pageSize).encode()
            items.size == resolvedCursor.pageSize ->
                Cursor(resolvedCursor.offset + resolvedCursor.pageSize, resolvedCursor.pageSize).encode()
            else -> null
        }

        val responseBody = JsonArray(truncated)
        val responseText = json.encodeToString(responseBody)

        return json.encodeToString(
            PaginatedResponse(
                items = truncated,
                nextCursor = nextCursor,
                truncated = truncated.size < processed.size,
                estimatedTokens = TokenEstimator.estimate(responseText),
            )
        )
    }

    suspend fun getRepo(
        owner: String,
        repo: String,
        mode: String = "summary",
        fields: List<String>? = null,
    ): String {
        val raw = client.getRepo(owner, repo) as JsonObject
        val result: JsonElement = when (mode) {
            "summary" -> json.encodeToJsonElement(SummaryMapper.toRepoSummary(raw))
            "full" -> if (fields != null) FieldProjector.project(raw, fields) else raw
            else -> throw IllegalArgumentException("mode must be 'summary' or 'full'")
        }
        return json.encodeToString(result)
    }

    suspend fun getIssue(
        owner: String,
        repo: String,
        number: Int,
        mode: String = "summary",
        fields: List<String>? = null,
    ): String {
        val raw = client.getIssue(owner, repo, number) as JsonObject
        val result: JsonElement = when (mode) {
            "summary" -> json.encodeToJsonElement(SummaryMapper.toIssueSummary(raw))
            "full" -> if (fields != null) FieldProjector.project(raw, fields) else raw
            else -> throw IllegalArgumentException("mode must be 'summary' or 'full'")
        }
        return json.encodeToString(result)
    }

    /**
     * Iteratively drops the tail of the response until it fits the budget.
     * This is intentionally coarse — fine-grained truncation (e.g. trimming
     * individual issue bodies) would be more efficient but increases the
     * surface area for surprising behaviour. Dropping whole items keeps
     * responses internally consistent.
     */
    private fun applyTokenBudget(
        items: List<JsonElement>,
        budget: Int,
    ): List<JsonElement> {
        if (items.isEmpty()) return items
        var kept = items
        while (kept.isNotEmpty()) {
            val encoded = json.encodeToString(JsonArray(kept))
            if (TokenEstimator.withinBudget(encoded, budget)) return kept
            kept = kept.dropLast(1)
        }
        return kept
    }

    companion object {
        private const val DEFAULT_TOKEN_BUDGET = 4_000
    }
}
