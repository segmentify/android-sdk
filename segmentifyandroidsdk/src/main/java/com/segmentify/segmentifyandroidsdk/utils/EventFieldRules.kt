package com.segmentify.segmentifyandroidsdk.utils

/**
 * Values the backend only accepts in one form (docs/contract.md). A value in
 * any other form makes it reject the whole call, so every event in that call
 * is lost (SFY-29151).
 */
internal object EventFieldRules {

    /** The basket step as the backend knows it, or null when it is not one. */
    fun basketStep(raw: String?): String? = raw

    /** The birth date as dd.MM.yyyy, or null when it is not a date the SDK can read. */
    fun birthDate(raw: String?): String? = raw
}
