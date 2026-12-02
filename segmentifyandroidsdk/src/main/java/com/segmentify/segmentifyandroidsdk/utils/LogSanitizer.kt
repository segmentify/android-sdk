package com.segmentify.segmentifyandroidsdk.utils

/**
 * Masks credentials and user/device identifiers in log messages: JSON bodies
 * (`"userId":"..."` and numeric `"phone":123`), map/query strings (`userId=...`)
 * and OkHttp body lines.
 *
 * - Secrets (apiKey, authHeader, tokens, password) are replaced with `<redacted>`.
 * - Identifiers (userId, ucAccountId, subscriptionId, email, ...) keep only their
 *   last 4 characters, so a log line can still be matched to a request.
 *
 * Ids used to follow a push through the reports (instanceId, correlationId,
 * notificationId, mccCampaignId) are not personal data and are left as is.
 *
 * Limitation: in the `key=value` form a value ends at whitespace, `,`, `}`, `&` or `;`,
 * because Map.toString and query strings have no quoting. A value with spaces is only
 * masked up to its first space (`userName=John Doe` becomes `userName=**** Doe`).
 * JSON string values are masked whole.
 */
object LogSanitizer {

    const val REDACTED = "<redacted>"
    private const val MASK = "****"
    private const val VISIBLE_SUFFIX = 4

    private val SECRET_KEYS = listOf(
        "apiKey", "authHeader", "Authorization", "deviceToken", "fcmToken",
        "token", "registrationToken", "password"
    )
    private val IDENTIFIER_KEYS = listOf(
        "userId", "ucAccountId", "subscriptionId", "sessionId", "email", "userName", "phone"
    )

    private class Rule(val json: Regex, val jsonNumber: Regex, val keyValue: Regex, val secret: Boolean)

    private val RULES: List<Rule> = SECRET_KEYS.map { rule(it, secret = true) } +
            IDENTIFIER_KEYS.map { rule(it, secret = false) }

    private fun rule(key: String, secret: Boolean): Rule {
        val k = Regex.escape(key)
        return Rule(
            // "key":"value" (JSON)
            json = Regex("(\"$k\"\\s*:\\s*\")([^\"]*)(\")", RegexOption.IGNORE_CASE),
            // "key":123 (JSON number, e.g. a phone number sent as a number)
            jsonNumber = Regex("(\"$k\"\\s*:\\s*)(-?\\d[\\d.eE+-]*)", RegexOption.IGNORE_CASE),
            // key=value (Map.toString, query strings); the key must start a token,
            // so "token" does not match inside "deviceToken"
            keyValue = Regex("((?:^|[\\s{,?&;])$k=)([^,}&\\s;]*)", RegexOption.IGNORE_CASE),
            secret = secret
        )
    }

    @JvmStatic
    fun sanitize(message: String?): String {
        if (message.isNullOrEmpty()) return message ?: ""
        var result: String = message
        for (rule in RULES) {
            result = rule.json.replace(result) { m ->
                m.groupValues[1] + hide(m.groupValues[2], rule.secret) + m.groupValues[3]
            }
            result = rule.jsonNumber.replace(result) { m ->
                // a masked number is no longer a number: quote it so the line stays valid JSON
                m.groupValues[1] + "\"" + hide(m.groupValues[2], rule.secret) + "\""
            }
            result = rule.keyValue.replace(result) { m ->
                m.groupValues[1] + hide(m.groupValues[2], rule.secret)
            }
        }
        return result
    }

    /** Keeps the last 4 characters of an identifier; short values are fully masked. */
    @JvmStatic
    fun mask(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        return if (value.length <= VISIBLE_SUFFIX * 2) MASK else MASK + value.takeLast(VISIBLE_SUFFIX)
    }

    private fun hide(value: String, secret: Boolean): String {
        if (value.isEmpty()) return value
        return if (secret) REDACTED else mask(value)
    }
}
