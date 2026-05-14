package com.tokenopt.mcp.github

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Thin wrapper around the GitHub REST API.
 *
 * Stays raw on purpose — returns JsonElement instead of strongly-typed
 * models so the optimization layer (projection, summary mapping) sees the
 * full payload and can decide what to keep. Premature deserialization
 * would discard the very fields we want to make optional.
 */
class GitHubClient(token: String? = System.getenv("GITHUB_TOKEN")) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
    }

    private val http = HttpClient(CIO) {
        install(ContentNegotiation) { json(json) }
        defaultRequest {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header("X-GitHub-Api-Version", "2022-11-28")
            if (!token.isNullOrBlank()) {
                header(HttpHeaders.Authorization, "Bearer $token")
            }
        }
    }

    suspend fun getRepo(owner: String, repo: String): JsonElement =
        fetchJson("https://api.github.com/repos/$owner/$repo")

    suspend fun listIssues(
        owner: String,
        repo: String,
        state: String = "open",
        perPage: Int = 30,
        page: Int = 1,
    ): JsonElement = fetchJson("https://api.github.com/repos/$owner/$repo/issues") {
        parameter("state", state)
        parameter("per_page", perPage)
        parameter("page", page)
    }

    suspend fun getIssue(owner: String, repo: String, number: Int): JsonElement =
        fetchJson("https://api.github.com/repos/$owner/$repo/issues/$number")

    private suspend fun fetchJson(
        url: String,
        configure: io.ktor.client.request.HttpRequestBuilder.() -> Unit = {},
    ): JsonElement {
        val response = http.get(url) { configure() }
        val body = response.bodyAsText()
        if (response.status != HttpStatusCode.OK) {
            throw GitHubException(
                "GitHub API ${response.status.value}: ${body.take(200)}"
            )
        }
        return json.parseToJsonElement(body)
    }

    fun close() = http.close()
}

class GitHubException(message: String) : RuntimeException(message)
