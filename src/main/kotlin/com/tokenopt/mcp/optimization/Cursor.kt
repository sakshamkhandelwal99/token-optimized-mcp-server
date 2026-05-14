package com.tokenopt.mcp.optimization

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Base64

/**
 * Opaque continuation cursor. Encoded so callers (and LLMs) don't try to
 * construct one by hand — they just round-trip whatever opaque blob we
 * returned last time.
 *
 * Keeping cursors opaque lets us change the pagination strategy (offset →
 * keyset, etc.) without breaking the tool surface.
 */
@Serializable
data class Cursor(
    val offset: Int,
    val pageSize: Int,
    val totalKnown: Int? = null,
) {
    fun encode(): String =
        Base64.getUrlEncoder().withoutPadding()
            .encodeToString(Json.encodeToString(this).toByteArray())

    companion object {
        fun decode(token: String): Cursor =
            Json.decodeFromString(String(Base64.getUrlDecoder().decode(token)))
    }
}
