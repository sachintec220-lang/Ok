package com.example.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dialpad
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.data.SmsHtmlParser
import com.example.data.TempNumber
import com.example.ui.screens.InboxScreen
import com.example.ui.screens.NumbersScreen
import com.example.ui.screens.SourcesScreen

const val ROUTE_INBOX = "inbox"
const val ROUTE_NUMBERS = "numbers"
const val ROUTE_SOURCES = "sources"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val destinations = listOf(
    NavDestination(
        route = ROUTE_INBOX,
        labelRes = R.string.nav_inbox,
        selectedIcon = Icons.Rounded.Inbox,
        unselectedIcon = Icons.Outlined.Inbox,
        testTag = "nav_inbox"
    ),
    NavDestination(
        route = ROUTE_NUMBERS,
        labelRes = R.string.nav_numbers,
        selectedIcon = Icons.Rounded.Dialpad,
        unselectedIcon = Icons.Outlined.Dialpad,
        testTag = "nav_numbers"
    ),
    NavDestination(
        route = ROUTE_SOURCES,
        labelRes = R.string.nav_sources,
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_sources"
    )
)

@Composable
fun GhostOtpApp(
    viewModel: GhostOtpViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ROUTE_INBOX

    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val colorScheme = MaterialTheme.colorScheme

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onAppResumed()
                Lifecycle.Event.ON_PAUSE -> viewModel.onAppPaused()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val copyToClipboard: (String, String, String) -> Unit = { label, text, confirmation ->
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        viewModel.notifyMessage(confirmation)
    }

    val openSafeBrowserPage: (TempNumber) -> Unit = { number ->
        val safeUrl = SmsHtmlParser.resolveSafeProviderUrl(
            rawHref = number.inboxUrl,
            baseUrl = number.provider.baseUrl,
            provider = number.provider
        )
        if (safeUrl == null) {
            viewModel.notifyMessage("Blocked unsafe page URL")
        } else {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl))
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                viewModel.notifyMessage("No browser available to open page")
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is GhostOtpEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
                GhostOtpEvent.NewOtpArrived -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    snackbarHostState.showSnackbar("New OTP received!")
                }
                GhostOtpEvent.NavigateToInbox -> navigateTo(ROUTE_INBOX)
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = colorScheme.surface,
                        contentColor = colorScheme.onSurface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = colorScheme.primary,
                                    selectedTextColor = colorScheme.primary,
                                    indicatorColor = colorScheme.primaryContainer,
                                    unselectedIconColor = colorScheme.onSurfaceVariant,
                                    unselectedTextColor = colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = colorScheme.surface,
                        contentColor = colorScheme.onSurface
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = colorScheme.primary,
                                    selectedTextColor = colorScheme.primary,
                                    indicatorColor = colorScheme.primaryContainer,
                                    unselectedIconColor = colorScheme.onSurfaceVariant,
                                    unselectedTextColor = colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_INBOX,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(ROUTE_INBOX) {
                        InboxScreen(
                            uiState = uiState,
                            onGenerateNewNumber = viewModel::generateNewNumber,
                            onCopyNumber = { num ->
                                copyToClipboard(
                                    "Phone Number",
                                    num,
                                    context.getString(R.string.action_copied_number, num)
                                )
                            },
                            onCopyOtp = { code ->
                                copyToClipboard(
                                    "OTP Code",
                                    code,
                                    context.getString(R.string.action_copied_otp, code)
                                )
                            },
                            onCopyBody = { body ->
                                copyToClipboard("SMS Message", body, "Message copied")
                            },
                            onTogglePolling = viewModel::togglePolling,
                            onRefreshNow = viewModel::refreshInboxNow,
                            onFilterChange = viewModel::setInboxFilter,
                            onBrowseNumbers = {
                                if (uiState.availableNumbers.isEmpty() && !uiState.isLoadingNumbers) {
                                    viewModel.loadAvailableNumbers()
                                }
                                navigateTo(ROUTE_NUMBERS)
                            },
                            onSwitchSource = viewModel::cycleNextProvider,
                            onOpenPage = openSafeBrowserPage
                        )
                    }

                    composable(ROUTE_NUMBERS) {
                        NumbersScreen(
                            uiState = uiState,
                            onSearchChange = viewModel::updateSearchQuery,
                            onSelectCountry = viewModel::selectCountry,
                            onRefreshNumbers = viewModel::loadAvailableNumbers,
                            onSelectNumber = { num ->
                                viewModel.selectNumber(num, navigateToInbox = true)
                            },
                            onSwitchSource = viewModel::cycleNextProvider
                        )
                    }

                    composable(ROUTE_SOURCES) {
                        SourcesScreen(
                            uiState = uiState,
                            onSelectProvider = viewModel::selectProvider,
                            onSelectInterval = viewModel::setPollInterval,
                            onToggleAutoPoll = viewModel::setAutoPollOnSelect,
                            onToggleHaptics = viewModel::setHapticOnNewOtp
                        )
                    }
                }
            }
        }
    }
}
