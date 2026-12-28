package com.segmentify.demo

/**
 * The account both demo apps (Android and iOS) run against: the Segmentify
 * Playground web shop, Vela Market. Its catalog is the demo's catalog.
 * These are production endpoints of an account that exists for playground use.
 */
object DemoConfig {
    const val API_KEY = "6ad184bc-1561-432c-9422-fc862a8ee59a"
    const val DOMAIN = "playground.segmentify.com"
    const val EVENT_URL = "https://per2.segmentify.com"
    const val PUSH_URL = "https://psh2.segmentify.com"

    /** The catalog's top categories. The SDK has no call that lists them. */
    val CATEGORIES = listOf("Clothing > Shirts", "Accessories", "Home")
}
