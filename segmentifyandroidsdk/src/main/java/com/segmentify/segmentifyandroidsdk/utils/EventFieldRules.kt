package com.segmentify.segmentifyandroidsdk.utils

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Values the backend only accepts in one form (docs/contract.md). A value in
 * any other form makes it reject the whole call, so every event in that call
 * is lost (SFY-29151).
 */
internal object EventFieldRules {

    /** commons BasketOperationsStepValue. */
    private val basketSteps = setOf("add", "remove", "clear")

    private const val BACKEND_DATE = "dd.MM.yyyy"
    private const val ISO_DATE = "yyyy-MM-dd"
    private val backendDateShape = Regex("""\d{2}\.\d{2}\.\d{4}""")
    private val isoDateShape = Regex("""\d{4}-\d{2}-\d{2}""")

    /** The basket step as the backend knows it, or null when it is not one. */
    fun basketStep(raw: String?): String? {
        val step = raw?.trim()?.lowercase(Locale.ROOT)
        return if (step in basketSteps) step else null
    }

    /**
     * A yes/no value that the SDK carries as text, as "true" or "false": the
     * only texts the backend reads as a Boolean. Null when it is neither.
     */
    fun booleanText(raw: String?): String? {
        val text = raw?.trim()?.lowercase(Locale.ROOT)
        return if (text == "true" || text == "false") text else null
    }

    /**
     * The birth date as dd.MM.yyyy, or null when it is not a date the SDK can
     * read. ISO dates (yyyy-MM-dd) are converted, because they cannot be
     * mistaken for another date.
     */
    fun birthDate(raw: String?): String? {
        val value = raw?.trim() ?: return null
        return when {
            backendDateShape.matches(value) -> value.takeIf { isRealDate(it, BACKEND_DATE) }
            isoDateShape.matches(value) -> convert(value, from = ISO_DATE, to = BACKEND_DATE)
            else -> null
        }
    }

    private fun isRealDate(value: String, pattern: String): Boolean = convert(value, pattern, pattern) != null

    /** Null for a day that does not exist, such as 31 February. */
    private fun convert(value: String, from: String, to: String): String? {
        // A new formatter per call: SimpleDateFormat is not safe to share between threads.
        val reader = formatter(from)
        val position = ParsePosition(0)
        val date = reader.parse(value, position) ?: return null
        if (position.index != value.length) {
            return null
        }
        return formatter(to).format(date)
    }

    /**
     * Strict, and in UTC: in the device's own time zone a day whose midnight
     * is skipped by a clock change would be refused as not existing.
     */
    private fun formatter(pattern: String) = SimpleDateFormat(pattern, Locale.ROOT).apply {
        isLenient = false
        timeZone = TimeZone.getTimeZone("UTC")
    }
}
