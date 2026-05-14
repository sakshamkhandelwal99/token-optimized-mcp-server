package com.tokenopt.mcp.optimization

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class CursorTest {

    @Test
    fun `cursor round-trips through encode and decode`() {
        val original = Cursor(offset = 60, pageSize = 30, totalKnown = 412)
        val decoded = Cursor.decode(original.encode())
        assertEquals(original, decoded)
    }

    @Test
    fun `encoded cursor is url-safe`() {
        val encoded = Cursor(offset = 999_999, pageSize = 100).encode()
        // Default base64 chars `+` and `/` and `=` should not appear.
        assertEquals(-1, encoded.indexOf('+'))
        assertEquals(-1, encoded.indexOf('/'))
        assertEquals(-1, encoded.indexOf('='))
    }

    @Test
    fun `different cursors encode differently`() {
        assertNotEquals(
            Cursor(0, 30).encode(),
            Cursor(30, 30).encode(),
        )
    }
}
