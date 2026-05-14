package com.tokenopt.mcp.optimization

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * Projects a subset of fields from a JSON structure, recursively.
 *
 * Field paths use dot notation. Wildcards (`*`) match any single segment.
 *
 * Examples:
 *   ["id", "title"]                  -> top-level id and title
 *   ["user.login", "user.id"]        -> nested user.login and user.id
 *   ["labels.*.name"]                -> name of every label in an array
 *
 * Projection is the single largest token-reduction lever for verbose APIs
 * like GitHub: a typical issue payload has 100+ fields, but a triage tool
 * usually only needs ~5.
 */
object FieldProjector {

    fun project(element: JsonElement, fields: List<String>): JsonElement {
        if (fields.isEmpty()) return element
        val paths = fields.map { it.split(".") }
        return projectInternal(element, paths)
    }

    private fun projectInternal(element: JsonElement, paths: List<List<String>>): JsonElement {
        return when (element) {
            is JsonObject -> projectObject(element, paths)
            is JsonArray -> projectArray(element, paths)
            else -> element
        }
    }

    private fun projectObject(obj: JsonObject, paths: List<List<String>>): JsonObject {
        // Group remaining path segments by their first key.
        val byKey = mutableMapOf<String, MutableList<List<String>>>()
        val wildcardRemainders = mutableListOf<List<String>>()
        val terminalKeys = mutableSetOf<String>()

        for (path in paths) {
            if (path.isEmpty()) continue
            val head = path.first()
            val tail = path.drop(1)
            when {
                head == "*" -> {
                    if (tail.isEmpty()) {
                        // "*" alone means take everything at this level.
                        return obj
                    }
                    wildcardRemainders.add(tail)
                }
                tail.isEmpty() -> terminalKeys.add(head)
                else -> byKey.getOrPut(head) { mutableListOf() }.add(tail)
            }
        }

        return buildJsonObject {
            for ((key, value) in obj) {
                val isTerminal = key in terminalKeys
                val nested = byKey[key]
                val matchesWildcard = wildcardRemainders.isNotEmpty()

                if (isTerminal) {
                    put(key, value)
                } else if (nested != null || matchesWildcard) {
                    val combinedPaths = buildList {
                        if (nested != null) addAll(nested)
                        addAll(wildcardRemainders)
                    }
                    put(key, projectInternal(value, combinedPaths))
                }
            }
        }
    }

    private fun projectArray(arr: JsonArray, paths: List<List<String>>): JsonArray {
        return buildJsonArray {
            for (item in arr) {
                add(projectInternal(item, paths))
            }
        }
    }
}
