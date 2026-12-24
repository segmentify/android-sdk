package com.segmentify.demo.playground

import com.segmentify.demo.shop.Product
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A banner of the playground. The demo shop shows none of its own, so these stand in for a home page slider. */
data class Banner(val group: String, val title: String, val order: Int, val image: String, val url: String)

/**
 * What the event playground tells Segmentify: the events no screen of the
 * shop sends. The app's implementation calls the SDK; tests use one that
 * writes the calls down.
 */
interface PlaygroundEvents {
    /** A custom event of the account's own [type]. */
    fun custom(type: String)

    /** A group of banners came into view. */
    fun bannerGroupViewed(group: String, banners: List<Banner>)

    fun bannerImpression(banner: Banner)

    fun bannerClicked(banner: Banner)

    /** A banner's content changed. */
    fun bannerUpdated(banner: Banner)

    fun wishlistAdded(productId: String)

    fun wishlistRemoved(productId: String)

    /** A favourite's own page was opened from the favourites. */
    fun wishlistProductOpened(productId: String)

    /** The list of favourites was opened. */
    fun favouritesViewed(productIds: List<String>)
}

/**
 * The event playground (screen 13 of the shared screen list): custom events,
 * banner events and the wishlist. Kept in memory.
 *
 * [products] gives the products the shop has loaded: the SDK has no call that
 * lists a catalog, so only those can become favourites.
 */
class Playground(private val events: PlaygroundEvents, private val products: () -> List<Product>) {
    val banners = listOf(
        Banner(GROUP, "New season linen", 1, "$SITE/catalog/ecommerce/linen-shirt-white.webp", "$SITE/en/category/clothing"),
        Banner(GROUP, "Bags for every day", 2, "$SITE/catalog/ecommerce/canvas-tote.webp", "$SITE/en/category/accessories")
    )

    private val favouriteState = MutableStateFlow<List<Product>>(emptyList())
    val favourites: StateFlow<List<Product>> = favouriteState.asStateFlow()

    private val noteState = MutableStateFlow<String?>(null)

    /** What the last action did, or why it did nothing. */
    val note: StateFlow<String?> = noteState.asStateFlow()

    /** The products that can be made favourites: the first few the shop has loaded. */
    fun candidates(): List<Product> = products().take(MAX_CANDIDATES)

    fun sendCustom(type: String) {
        val name = type.trim()
        if (name.isEmpty()) {
            noteState.value = "Give the custom event a type: the SDK sends none without it."
            return
        }
        events.custom(name)
        noteState.value = "Sent the custom event $name."
    }

    /** The banners came into view: the group's view, then an impression for each banner. */
    fun showBanners() {
        events.bannerGroupViewed(GROUP, banners)
        banners.forEach { events.bannerImpression(it) }
        noteState.value = "Sent the group's view and ${banners.size} impressions."
    }

    fun tapBanner(banner: Banner) {
        events.bannerClicked(banner)
        noteState.value = "Sent the click of \"${banner.title}\"."
    }

    fun updateBanner(banner: Banner) {
        events.bannerUpdated(banner)
        noteState.value = "Sent the update of \"${banner.title}\"."
    }

    fun addFavourite(product: Product) {
        if (favouriteState.value.any { it.id == product.id }) {
            noteState.value = "${product.name} is a favourite already."
            return
        }
        favouriteState.value = favouriteState.value + product
        events.wishlistAdded(product.id)
        noteState.value = "Added ${product.name} to the favourites."
    }

    fun removeFavourite(product: Product) {
        if (favouriteState.value.none { it.id == product.id }) {
            return
        }
        favouriteState.value = favouriteState.value.filterNot { it.id == product.id }
        events.wishlistRemoved(product.id)
        noteState.value = "Removed ${product.name} from the favourites."
    }

    fun openFavourite(product: Product) {
        if (favouriteState.value.none { it.id == product.id }) {
            return
        }
        events.wishlistProductOpened(product.id)
        noteState.value = "Sent that ${product.name} was opened from the favourites."
    }

    fun viewFavourites() {
        val ids = favouriteState.value.map { it.id }
        events.favouritesViewed(ids)
        noteState.value = "Sent the list of ${ids.size} favourite(s)."
    }

    /** A new user starts with no favourites. */
    fun clear() {
        favouriteState.value = emptyList()
        noteState.value = null
    }

    companion object {
        const val GROUP = "Home Page Slider"
        const val MAX_CANDIDATES = 6
        private const val SITE = "https://ecommerce.playground.segmentify.com"
    }
}
