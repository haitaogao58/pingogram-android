package dev.kyralabs.pingogram.buildlogic

import java.io.StringReader
import java.util.Properties

/**
 * Telegram API credentials from the git-ignored `secrets.properties` in the repository root, exposed to
 * `:app` as `BuildConfig.TELEGRAM_API_ID` / `TELEGRAM_API_HASH` (`docs/ARCHITECTURE.md`, Build & modules).
 *
 * There is no fallback: a missing or malformed file fails the build. Errors name the offending key but
 * never echo a value (CLAUDE.md rule 1).
 *
 * Placeholder credentials (api_id 0, an all-zero hash, or the `secrets.properties.example` pair) still
 * parse, so CI can build a demo-only APK when the GitHub Secrets are not configured, but they are
 * flagged through [isPlaceholder]: the build warns loudly, names the artifact `demo-only` and exposes
 * `BuildConfig.TELEGRAM_API_PLACEHOLDER`. A placeholder build can never sign in to Telegram.
 */
class TelegramSecrets private constructor(
    val apiId: Int,
    val apiHash: String,
    /** True for placeholder credentials (see the class doc): the build is demo-only and cannot sign in. */
    val isPlaceholder: Boolean,
) {
    companion object {
        const val FILE_NAME = "secrets.properties"
        const val API_ID = "TELEGRAM_API_ID"
        const val API_HASH = "TELEGRAM_API_HASH"

        private const val WHERE_TO_GET =
            "with the api_id and api_hash from https://my.telegram.org (see docs/OWNER_SETUP.md)"
        private val NON_NEGATIVE_INT = Regex("[0-9]+")
        private val HEX_32 = Regex("[0-9a-fA-F]{32}")

        /** The `secrets.properties.example` pair: copying the example without filling it in is a placeholder. */
        private const val EXAMPLE_API_ID = 123456
        private const val EXAMPLE_API_HASH = "0123456789abcdef0123456789abcdef"

        /** [contents] is the text of `secrets.properties`, or null if the file does not exist. */
        fun parse(contents: String?): TelegramSecrets {
            checkNotNull(contents) {
                "$FILE_NAME not found in the repository root. Copy secrets.properties.example to $FILE_NAME " +
                    "and fill it in $WHERE_TO_GET."
            }
            val properties = Properties().apply { load(StringReader(contents)) }
            val rawId = properties.getProperty(API_ID)?.trim()?.takeIf(String::isNotEmpty)
            val rawHash = properties.getProperty(API_HASH)?.trim()?.takeIf(String::isNotEmpty)
            val apiId = rawId?.takeIf(NON_NEGATIVE_INT::matches)?.toIntOrNull()
            val apiHash = rawHash?.takeIf(HEX_32::matches)

            check(apiId != null && apiHash != null) {
                val problems =
                    listOfNotNull(
                        problem(API_ID, rawId, apiId, "must be a non-negative integer"),
                        problem(API_HASH, rawHash, apiHash, "must be exactly 32 hexadecimal characters"),
                    )
                "$FILE_NAME is invalid: ${problems.joinToString("; ")}. " +
                    "Use the format of secrets.properties.example $WHERE_TO_GET."
            }
            val isPlaceholder =
                apiId == 0 ||
                    apiHash.all { it == '0' } ||
                    (apiId == EXAMPLE_API_ID && apiHash.equals(EXAMPLE_API_HASH, ignoreCase = true))
            return TelegramSecrets(apiId, apiHash, isPlaceholder)
        }

        private fun problem(
            key: String,
            raw: String?,
            parsed: Any?,
            requirement: String,
        ): String? =
            when {
                raw == null -> "$key is missing or empty"
                parsed == null -> "$key $requirement"
                else -> null
            }
    }
}
