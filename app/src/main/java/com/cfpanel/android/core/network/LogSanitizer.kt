package com.cfpanel.android.core.network

object LogSanitizer {
    fun sanitize(input: String?, maxLength: Int = 256): String {
        if (input.isNullOrBlank()) return ""
        val cleaned = buildString(input.length.coerceAtMost(maxLength)) {
            for (ch in input) {
                if (length >= maxLength) break
                if (ch >= ' ' && ch != '\u007F') {
                    append(ch)
                } else if (ch == '\n' || ch == '\r' || ch == '\t') {
                    append(' ')
                }
            }
        }
        return cleaned.trim().replace(Regex("\\s{2,}"), " ")
    }
}
