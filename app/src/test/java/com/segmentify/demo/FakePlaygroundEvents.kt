package com.segmentify.demo

import com.segmentify.demo.playground.Banner
import com.segmentify.demo.playground.PlaygroundEvents

/** Writes down what the playground would send. */
class FakePlaygroundEvents : PlaygroundEvents {
    val sent = mutableListOf<String>()

    override fun custom(type: String) {
        sent += "CUSTOM_EVENT $type"
    }

    override fun bannerGroupViewed(group: String, banners: List<Banner>) {
        sent += "BANNER_GROUP_VIEW $group ${banners.map { it.order }}"
    }

    override fun bannerImpression(banner: Banner) {
        sent += "BANNER impression ${banner.order}"
    }

    override fun bannerClicked(banner: Banner) {
        sent += "BANNER click ${banner.order}"
    }

    override fun bannerUpdated(banner: Banner) {
        sent += "BANNER update ${banner.order}"
    }

    override fun wishlistAdded(productId: String) {
        sent += "WISHLIST add $productId"
    }

    override fun wishlistRemoved(productId: String) {
        sent += "WISHLIST remove $productId"
    }

    override fun wishlistProductOpened(productId: String) {
        sent += "WISHLIST detail $productId"
    }

    override fun favouritesViewed(productIds: List<String>) {
        sent += "WISHLIST view-favorites $productIds"
    }
}
