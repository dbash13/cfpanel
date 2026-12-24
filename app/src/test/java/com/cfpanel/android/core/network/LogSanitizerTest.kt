package com.cfpanel.android.core.network

import org.junit.Assert.assertEquals
import org.junit.Test

class LogSanitizerTest {

    @Test
    fun `strips control chars and collapses whitespace`() {
        val dirty = "Mozilla/5.0\r\nInjected\tHeader\u0007Value"
        assertEquals("Mozilla/5.0 Injected HeaderValue", LogSanitizer.sanitize(dirty))
    }

    @Test
    fun `truncates long strings to maxLength`() {
        val longInput = "a".repeat(300)
        assertEquals(32, LogSanitizer.sanitize(longInput, maxLength = 32).length)
    }

    @Test
    fun `handles null and blank inputs cleanly`() {
        assertEquals("", LogSanitizer.sanitize(null))
        assertEquals("", LogSanitizer.sanitize("   \n\t  "))
    }
}
