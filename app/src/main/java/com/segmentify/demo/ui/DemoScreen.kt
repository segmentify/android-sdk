package com.segmentify.demo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.segmentify.demo.Sdk
import com.segmentify.demo.account.Account
import com.segmentify.demo.coupon.Coupons
import com.segmentify.demo.push.LinkTarget
import com.segmentify.demo.playground.Playground
import com.segmentify.demo.push.Push
import com.segmentify.demo.shop.Product
import com.segmentify.demo.shop.ProductRow
import com.segmentify.demo.search.Search
import com.segmentify.demo.shop.Shop

/** The four tabs of the demo, in the order both platforms show them. */
enum class DemoTab(val title: String, val glyph: String) {
    HOME("Home", "⌂"),
    SEARCH("Search", "⌕"),
    BASKET("Basket", "▢"),
    ACCOUNT("Account", "☺")
}

/** A screen opened on top of a tab. */
private sealed interface Pushed {
    val title: String

    data class Category(val name: String) : Pushed {
        override val title get() = name
    }

    data class ProductDetail(val product: Product, val from: ProductRow?) : Pushed {
        override val title get() = product.name
    }

    data class SearchResults(val query: String) : Pushed {
        override val title get() = "Search"
    }

    data object Consent : Pushed {
        override val title get() = "Consent"
    }

    data object PushNotifications : Pushed {
        override val title get() = "Push"
    }

    data object CouponCampaigns : Pushed {
        override val title get() = "Coupons"
    }

    data object Engagement : Pushed {
        override val title get() = "Engagement"
    }

    data object EventPlayground : Pushed {
        override val title get() = "Playground"
    }

    data object Checkout : Pushed {
        override val title get() = "Checkout"
    }

    data class OrderPlaced(val orderNo: String) : Pushed {
        override val title get() = "Order placed"
    }
}

/**
 * The app: four tabs, and the screens a tab opens on top of itself. The tab
 * bar stays visible; choosing a tab closes what was opened.
 *
 * [shop], [search], [account], [coupons], [push] and [playground] are the SDK-backed ones unless a test brings its own.
 * [onAskPermission] asks the system to let the app show notifications; only an activity can.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DemoScreen(
    shop: Shop = Sdk.shop,
    search: Search = Sdk.search,
    account: Account = Sdk.account,
    coupons: Coupons = Sdk.coupons,
    push: Push = Sdk.push,
    playground: Playground = Sdk.playground,
    onAskPermission: () -> Unit = {}
) {
    var tab by rememberSaveable { mutableStateOf(DemoTab.HOME) }
    var drawerOpen by rememberSaveable { mutableStateOf(false) }
    // Not saved across a configuration change: the screens hold products, which came from the network.
    var pushed by remember { mutableStateOf(listOf<Pushed>()) }
    var orderRows by remember { mutableStateOf(listOf<ProductRow>()) }
    val basketLines by shop.basket.lines.collectAsState()

    val top = pushed.lastOrNull()
    val openProduct: (Product, ProductRow?) -> Unit = { product, from -> pushed = pushed + Pushed.ProductDetail(product, from) }
    BackHandler(enabled = top != null) { pushed = pushed.dropLast(1) }

    // A tapped notification's link: open its screen on top of whatever is shown.
    val linked by push.open.collectAsState()
    LaunchedEffect(linked) {
        when (val target = linked) {
            is LinkTarget.Category -> pushed = pushed + Pushed.Category(target.name)
            is LinkTarget.Product -> shop.loadedProduct(target.id)?.let { pushed = pushed + Pushed.ProductDetail(it, null) }
            null -> return@LaunchedEffect
        }
        push.opened()
    }

    MaterialTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(top?.title ?: "Vela Market", maxLines = 1) },
                    navigationIcon = {
                        if (top != null) {
                            TextButton(onClick = { pushed = pushed.dropLast(1) }) { Text("Back") }
                        }
                    },
                    actions = { TextButton(onClick = { drawerOpen = true }) { Text("Developer") } }
                )
            },
            bottomBar = {
                NavigationBar {
                    for (item in DemoTab.values()) {
                        val count = basketLines.sumOf { it.quantity }
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = {
                                tab = item
                                pushed = emptyList()
                            },
                            icon = { Text(item.glyph) },
                            label = { Text(if (item == DemoTab.BASKET && count > 0) "${item.title} ($count)" else item.title) },
                            modifier = Modifier.testTag("tab-${item.title}")
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (top) {
                    is Pushed.Category -> CategoryScreen(shop, top.name, openProduct)
                    is Pushed.ProductDetail -> ProductScreen(shop, top.product, top.from, openProduct)
                    is Pushed.SearchResults -> SearchResultsScreen(search, top.query) { openProduct(it, null) }
                    Pushed.Consent -> ConsentScreen(account)
                    Pushed.CouponCampaigns -> CouponsScreen(coupons)
                    Pushed.PushNotifications -> PushScreen(push, onAskPermission)
                    Pushed.Engagement -> EngagementScreen()
                    Pushed.EventPlayground -> PlaygroundScreen(playground)
                    Pushed.Checkout -> CheckoutScreen(
                        shop,
                        onPlaced = { pushed = listOf(Pushed.OrderPlaced(it)) },
                        onOrderRows = { orderRows = it }
                    )
                    is Pushed.OrderPlaced -> OrderPlacedScreen(shop, top.orderNo, orderRows, openProduct) {
                        tab = DemoTab.HOME
                        pushed = emptyList()
                    }
                    null -> when (tab) {
                        DemoTab.HOME -> HomeScreen(shop, onCategory = { pushed = pushed + Pushed.Category(it) }, onProduct = openProduct)
                        DemoTab.SEARCH -> SearchScreen(
                            search,
                            onProduct = { openProduct(it, null) },
                            onSubmit = { pushed = pushed + Pushed.SearchResults(it) }
                        )
                        DemoTab.BASKET -> BasketScreen(
                            shop,
                            onCheckout = {
                                orderRows = emptyList()
                                pushed = pushed + Pushed.Checkout
                            },
                            onProduct = openProduct
                        )
                        DemoTab.ACCOUNT -> AccountScreen(
                            account,
                            onConsent = { pushed = pushed + Pushed.Consent },
                            onCoupons = { pushed = pushed + Pushed.CouponCampaigns },
                            onPush = { pushed = pushed + Pushed.PushNotifications },
                            onEngagement = { pushed = pushed + Pushed.Engagement },
                            onPlayground = { pushed = pushed + Pushed.EventPlayground }
                        )
                    }
                }
            }
        }
        if (drawerOpen) {
            ModalBottomSheet(onDismissRequest = { drawerOpen = false }) {
                DeveloperDrawer()
            }
        }
    }
}
