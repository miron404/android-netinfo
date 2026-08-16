package dev.ipv6info.netinfo.ui

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.ipv6info.netinfo.data.Report
import dev.ipv6info.netinfo.ui.components.SimFilterRow
import dev.ipv6info.netinfo.ui.screens.AboutScreen
import dev.ipv6info.netinfo.ui.screens.AddressDetailScreen
import dev.ipv6info.netinfo.ui.screens.DhcpScreen
import dev.ipv6info.netinfo.ui.screens.InterfacesScreen
import dev.ipv6info.netinfo.ui.screens.NetworksScreen
import dev.ipv6info.netinfo.ui.screens.OverviewScreen
import dev.ipv6info.netinfo.ui.screens.ToolsScreen
import java.net.URLEncoder

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    OVERVIEW("overview", "Overview", Icons.Filled.Home),
    INTERFACES("interfaces", "Interfaces", Icons.AutoMirrored.Filled.List),
    NETWORKS("networks", "Networks", Icons.Filled.Share),
    DHCP("dhcp", "Config", Icons.Filled.Settings),
    TOOLS("tools", "Tools", Icons.Filled.Build),
}

private const val ROUTE_ADDRESS = "address/{id}"
private const val ROUTE_ABOUT = "about"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(viewModel: AppViewModel = viewModel()) {
    val navController = rememberNavController()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val tools by viewModel.tools.collectAsStateWithLifecycle()
    val simFilter by viewModel.simFilter.collectAsStateWithLifecycle()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titleFor(route)) },
                navigationIcon = {
                    if (route == ROUTE_ADDRESS || route == ROUTE_ABOUT) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        snapshot?.let { snap ->
                            val text = Report.render(snap)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "ipv6-info snapshot")
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share snapshot"))
                        }
                    }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share report")
                    }
                    IconButton(onClick = { navController.navigate(ROUTE_ABOUT) }) {
                        Icon(Icons.Filled.Info, contentDescription = "About")
                    }
                    IconButton(onClick = viewModel::refresh, enabled = !refreshing) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                for (tab in Tab.entries) {
                    NavigationBarItem(
                        selected = route == tab.route,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(Tab.OVERVIEW.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        val full = snapshot
        if (full == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        // Filtering rebuilds the autoconf findings, so do it once per snapshot, not per frame.
        val snap = remember(full, simFilter) { full.filterBySubscription(simFilter) }
        val simBar: @Composable () -> Unit = {
            SimFilterRow(full.sims, simFilter, viewModel::setSimFilter)
        }
        // Everything is plain text worth copying, so make the whole tree selectable.
        SelectionContainer {
            NavHost(
                navController = navController,
                startDestination = Tab.OVERVIEW.route,
                modifier = Modifier.fillMaxSize(),
            ) {
                composable(Tab.OVERVIEW.route) {
                    OverviewScreen(snap, padding, simBar) { id -> navController.navigateToAddress(id) }
                }
                composable(Tab.INTERFACES.route) {
                    InterfacesScreen(snap, padding, simBar) { id -> navController.navigateToAddress(id) }
                }
                composable(Tab.NETWORKS.route) { NetworksScreen(snap, padding, simBar) }
                composable(Tab.DHCP.route) { DhcpScreen(snap, padding, simBar) }
                composable(Tab.TOOLS.route) {
                    ToolsScreen(
                        state = tools,
                        contentPadding = padding,
                        onHostChange = viewModel::setHost,
                        onAllowExternal = viewModel::setAllowExternal,
                        onRun = viewModel::runProbe,
                    )
                }
                composable(ROUTE_ABOUT) { AboutScreen(padding) }
                composable(ROUTE_ADDRESS) { entry ->
                    // Navigation already percent-decodes path arguments, so the raw value is the id.
                    // Look in the unfiltered snapshot: an address opened before the SIM filter
                    // changed should still render rather than vanish.
                    val id = entry.arguments?.getString("id")
                    val address = full.allAddresses.firstOrNull { it.id == id }
                    if (address == null) {
                        MissingAddress(padding)
                    } else {
                        AddressDetailScreen(address, padding)
                    }
                }
            }
        }
    }
}

@Composable
private fun MissingAddress(padding: PaddingValues) {
    Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
        Text(
            "That address is gone — the network changed since you opened it.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(24.dp),
        )
    }
}

private fun NavHostController.navigateToAddress(id: String) {
    navigate("address/${URLEncoder.encode(id, "UTF-8")}")
}

private fun titleFor(route: String?): String = when (route) {
    Tab.INTERFACES.route -> "Interfaces"
    Tab.NETWORKS.route -> "Networks"
    Tab.DHCP.route -> "Address configuration"
    Tab.TOOLS.route -> "Tools"
    ROUTE_ABOUT -> "About"
    ROUTE_ADDRESS -> "Address"
    else -> "ipv6-info"
}
