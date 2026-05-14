package com.tokenopt.mcp.optimization

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FieldProjectorTest {

    private val sample = Json.parseToJsonElement(
        """
        {
          "id": 42,
          "title": "Bug",
          "user": {"login": "octocat", "id": 1, "type": "User"},
          "labels": [
            {"name": "bug", "color": "red"},
            {"name": "p1",  "color": "orange"}
          ],
          "body": "Long description..."
        }
        """.trimIndent()
    ) as JsonObject

    @Test
    fun `top-level projection keeps only requested keys`() {
        val projected = FieldProjector.project(sample, listOf("id", "title")) as JsonObject
        assertEquals(setOf("id", "title"), projected.keys)
    }

    @Test
    fun `nested path projection drills down`() {
        val projected = FieldProjector.project(sample, listOf("user.login")) as JsonObject
        val user = projected["user"] as JsonObject
        assertEquals(setOf("user"), projected.keys)
        assertEquals(setOf("login"), user.keys)
        assertEquals("octocat", user["login"]?.jsonPrimitive?.content)
    }

    @Test
    fun `wildcard projects across array elements`() {
        val projected = FieldProjector.project(sample, listOf("labels.*.name")) as JsonObject
        val labels = projected["labels"]!!.jsonArray
        assertEquals(2, labels.size)
        for (label in labels) {
            assertEquals(setOf("name"), (label as JsonObject).keys)
        }
    }

    @Test
    fun `empty field list returns input unchanged`() {
        val projected = FieldProjector.project(sample, emptyList())
        assertEquals(sample, projected)
    }

    @Test
    fun `unknown fields are silently dropped`() {
        val projected = FieldProjector.project(sample, listOf("nonexistent")) as JsonObject
        assertTrue(projected.isEmpty())
    }

    @Test
    fun `multiple paths combine without duplication`() {
        val projected = FieldProjector.project(
            sample,
            listOf("user.login", "user.id", "title")
        ) as JsonObject
        assertEquals(setOf("user", "title"), projected.keys)
        val user = projected["user"] as JsonObject
        assertEquals(setOf("login", "id"), user.keys)
    }
}
