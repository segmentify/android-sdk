package com.segmentify.demo.ui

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.segmentify.demo.shop.Shop

/** The four tabs of the demo, in the order both platforms show them. */
enum class DemoTab(val title: String, val glyph: String) {
    HOME("Home", "⌂"),
    SEARCH("Search", "⌕"),
    BASKET("Basket", "▢"),
    ACCOUNT("Account", "☺")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DemoScreen(shop: Shop? = null) {
    var tab by rememberSaveable { mutableStateOf(DemoTab.HOME) }
    var drawerOpen by rememberSaveable { mutableStateOf(false) }

    MaterialTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Vela Market") },
                    actions = { TextButton(onClick = { drawerOpen = true }) { Text("Developer") } }
                )
            },
            bottomBar = {
                NavigationBar {
                    for (item in DemoTab.values()) {
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Text(item.glyph) },
                            label = { Text(item.title) }
                        )
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    DemoTab.HOME -> HomeScreen()
                    DemoTab.SEARCH -> ComingScreen("Search", "Search box and faceted results arrive in step 3.")
                    DemoTab.BASKET -> ComingScreen("Basket", "Basket and checkout arrive in step 2.")
                    DemoTab.ACCOUNT -> ComingScreen("Account", "Sign in, consent and push arrive in step 4.")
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

/** A tab whose screens are built in a later step of SFY-28799. */
@Composable
private fun ComingScreen(title: String, what: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text("$title\n\n$what")
    }
}
