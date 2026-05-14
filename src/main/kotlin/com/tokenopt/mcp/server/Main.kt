package com.tokenopt.mcp.server

import com.tokenopt.mcp.github.GitHubClient
import com.tokenopt.mcp.tools.GitHubTools
import io.modelcontextprotocol.kotlin.sdk.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.Implementation
import io.modelcontextprotocol.kotlin.sdk.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.TextContent
import io.modelcontextprotocol.kotlin.sdk.Tool
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * MCP server that exposes token-optimized GitHub tools over stdio.
 *
 * Stdio is the transport that MCP clients (Claude Desktop, IDE plugins)
 * expect by default. The Server's stderr stays free for logging because
 * the protocol runs on stdin/stdout.
 */
fun main() = runBlocking {
    val gitHubClient = GitHubClient()
    val tools = GitHubTools(gitHubClient)

    val server = Server(
        serverInfo = Implementation(
            name = "token-optimized-mcp-server",
            version = "0.1.0",
        ),
        options = ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools(listChanged = null),
            ),
        ),
    )

    server.addTool(
        name = "github_list_issues",
        description = """
            List issues in a repository. Returns lean summaries by default
            (~8 fields vs GitHub's 100+). Set mode="full" for the raw payload.
            Use `fields` (dot notation, "*" wildcards) to project a subset.
            Pagination uses opaque cursors; pass nextCursor back as `cursor`.
        """.trimIndent(),
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                put("owner", schema("string", "Repository owner / organization"))
                put("repo", schema("string", "Repository name"))
                put("state", schema("string", "open | closed | all (default open)"))
                put("mode", schema("string", "summary (default) | full"))
                put("fields", schemaArray("string", "Field projection paths (full mode only)"))
                put("cursor", schema("string", "Opaque continuation cursor"))
                put("pageSize", schema("integer", "Items per page (default 30, max 100)"))
                put("tokenBudget", schema("integer", "Soft cap on response tokens"))
            },
            required = listOf("owner", "repo"),
        ),
    ) { request ->
        val args = request.arguments
        val result = tools.listIssues(
            owner = args.str("owner") ?: error("owner required"),
            repo = args.str("repo") ?: error("repo required"),
            state = args.str("state") ?: "open",
            mode = args.str("mode") ?: "summary",
            fields = args.stringList("fields"),
            cursor = args.str("cursor"),
            pageSize = args.int("pageSize") ?: 30,
            tokenBudget = args.int("tokenBudget") ?: 4_000,
        )
        CallToolResult(content = listOf(TextContent(result)))
    }

    server.addTool(
        name = "github_get_repo",
        description = "Fetch repo metadata. Summary mode by default; full mode supports `fields` projection.",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                put("owner", schema("string", "Owner"))
                put("repo", schema("string", "Repo"))
                put("mode", schema("string", "summary (default) | full"))
                put("fields", schemaArray("string", "Field projection paths"))
            },
            required = listOf("owner", "repo"),
        ),
    ) { request ->
        val args = request.arguments
        val result = tools.getRepo(
            owner = args.str("owner") ?: error("owner required"),
            repo = args.str("repo") ?: error("repo required"),
            mode = args.str("mode") ?: "summary",
            fields = args.stringList("fields"),
        )
        CallToolResult(content = listOf(TextContent(result)))
    }

    server.addTool(
        name = "github_get_issue",
        description = "Fetch a single issue. Summary mode by default.",
        inputSchema = Tool.Input(
            properties = buildJsonObject {
                put("owner", schema("string", "Owner"))
                put("repo", schema("string", "Repo"))
                put("number", schema("integer", "Issue number"))
                put("mode", schema("string", "summary (default) | full"))
                put("fields", schemaArray("string", "Field projection paths"))
            },
            required = listOf("owner", "repo", "number"),
        ),
    ) { request ->
        val args = request.arguments
        val result = tools.getIssue(
            owner = args.str("owner") ?: error("owner required"),
            repo = args.str("repo") ?: error("repo required"),
            number = args.int("number") ?: error("number required"),
            mode = args.str("mode") ?: "summary",
            fields = args.stringList("fields"),
        )
        CallToolResult(content = listOf(TextContent(result)))
    }

    val transport = StdioServerTransport(
        inputStream = System.`in`.asSource().buffered(),
        outputStream = System.out.asSink().buffered(),
    )
    server.connect(transport)

    // Keep the process alive until the transport is closed by the client.
    val done = Job()
    server.onClose { done.complete() }
    done.join()

    gitHubClient.close()
}

// Schema helpers — kept inline because the SDK takes raw JsonObjects.

private fun schema(type: String, description: String) = buildJsonObject {
    put("type", JsonPrimitive(type))
    put("description", JsonPrimitive(description))
}

private fun schemaArray(itemType: String, description: String) = buildJsonObject {
    put("type", JsonPrimitive("array"))
    put("description", JsonPrimitive(description))
    put("items", buildJsonObject { put("type", JsonPrimitive(itemType)) })
}

private fun JsonObject?.str(key: String): String? =
    this?.get(key)?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }

private fun JsonObject?.int(key: String): Int? =
    this?.get(key)?.let { runCatching { it.jsonPrimitive.content.toIntOrNull() }.getOrNull() }

private fun JsonObject?.stringList(key: String): List<String>? =
    this?.get(key)?.let {
        runCatching {
            it.jsonArray.map { v -> v.jsonPrimitive.content }
        }.getOrNull()
    }
