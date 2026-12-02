package com.lntano.customland.core.log

/**
 * Redacts API keys, Bearer tokens, and inline base64 payloads across all logs before
 * database persistence, UI display, clipboard copy, or SAF file export.
 */
object LogSanitizer {

    private val BEARER_REGEX = Regex("""(Bearer\s+)([A-Za-z0-9._\-+/=]{8,})""", RegexOption.IGNORE_CASE)
    private val JSON_API_KEY_REGEX = Regex(
        """("(?:api_key|apiKey|authorization|x-api-key|token|secret)"\s*:\s*")([^"]{6,})(")""",
        RegexOption.IGNORE_CASE
    )
    private val SK_KEY_REGEX = Regex("""\b(sk-[A-Za-z0-9_\-]{8,})\b""")
    private val GOOGLE_KEY_REGEX = Regex("""\b(AIza[0-9A-Za-z\-_]{16,})\b""")
    private val DATA_URI_BASE64_REGEX = Regex("""data:image/[a-zA-Z0-9+.-]+;base64,[A-Za-z0-9+/=]+""")

    fun maskSecret(secret: String): String {
        val trimmed = secret.trim()
        if (trimmed.length <= 10) return "****"
        return "${trimmed.take(4)}****${trimmed.takeLast(4)}"
    }

    fun sanitize(raw: String, knownApiKey: String = ""): String {
        if (raw.isEmpty()) return raw
        var out = raw

        val key = knownApiKey.trim()
        if (key.length >= 6) {
            out = out.replace(key, maskSecret(key))
        }

        out = BEARER_REGEX.replace(out) { match ->
            "${match.groupValues[1]}${maskSecret(match.groupValues[2])}"
        }
        out = JSON_API_KEY_REGEX.replace(out) { match ->
            "${match.groupValues[1]}${maskSecret(match.groupValues[2])}${match.groupValues[3]}"
        }
        out = SK_KEY_REGEX.replace(out) { match ->
            maskSecret(match.groupValues[1])
        }
        out = GOOGLE_KEY_REGEX.replace(out) { match ->
            maskSecret(match.groupValues[1])
        }
        out = DATA_URI_BASE64_REGEX.replace(out, "[IMAGE_BASE64_OMITTED]")

        return out
    }

    fun sanitizeNullable(raw: String?, knownApiKey: String = ""): String? {
        if (raw.isNullOrBlank()) return raw
        return sanitize(raw, knownApiKey)
    }
}
