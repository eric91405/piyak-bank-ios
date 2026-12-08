package com.minseo.piyakbank.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.minseo.piyakbank.platform.PiyakViewModel
import com.minseo.piyakbank.platform.UiState

private enum class AppTab(val title: String, val icon: ImageVector) {
    // The same four tabs as on iPhone: 삐약이, 꾸미기, 기록, 설정.
    // iOS house, sparkles, calendar and slider.horizontal.3: outlined where Material has the outline.
    HOME("삐약이", Icons.Outlined.Home), SHOP("꾸미기", Icons.Rounded.AutoAwesome),
    HISTORY("기록", Icons.Outlined.CalendarMonth), SETTINGS("설정", Icons.Rounded.Tune),
}

@Composable
fun PiyakApp(
    viewModel: PiyakViewModel, onExport: (String) -> Unit, onRequestNotifications: () -> Unit, onRequestProgress: () -> Unit = {},
    /** Opens the room with the chosen wage; the activity also offers the running-shift notification here. */
    onOnboard: (Int) -> Unit = { viewModel.onboard(it) },
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var homeControlsHeight by remember { mutableStateOf(0.dp) }
    // The height of the feedback banner while one is up, zero otherwise.
    var feedbackHeight by remember { mutableStateOf(0.dp) }
    val density = LocalDensity.current
    val tabState = rememberSaveableStateHolder()
    val snackbar = remember { SnackbarHostState() }
    val celebrations: CelebrationCenter = viewModel()
    LaunchedEffect(ui.settings.onboarded) { if (!ui.settings.onboarded) selected = 0 }
    LaunchedEffect(ui.message) {
        ui.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }
    AchievementWatcher(ui, celebrations, viewModel::badgesSeen)
    PiyakTheme {
        CompositionLocalProvider(LocalCelebrations provides celebrations) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (ui.data == null) {
                Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    if (ui.error == null) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(20.dp))
                        Text("삐약이의 방을 여는 중", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Icon(Icons.Rounded.CloudOff, null, Modifier.size(52.dp))
                        Spacer(Modifier.height(20.dp))
                        Text("기록을 안전하게 확인하고 있어요", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(12.dp))
                        Text(ui.error!!)
                        Spacer(Modifier.height(20.dp))
                        GameButton(onClick = viewModel::refresh, enabled = !ui.busy) { Text("다시 확인") }
                    }
                }
            } else if (!ui.settings.onboarded) {
                Onboarding(ui, onOnboard)
            } else {
                BackHandler(selected != 0) { selected = 0 }
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    // A short landscape window needs its height for content and timer controls.
                    val wide = maxWidth >= 840.dp || (maxWidth >= 600.dp && maxHeight < 480.dp)
                    val short = maxHeight < 480.dp
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        // The Home controls sit inside the scaffold content. Lift feedback above
                        // their measured height so a quick pause/finish tap never hits the snackbar.
                        // Lifted, it lands on the room's own buttons on a short phone, so Home also
                        // ends its scrolling area where the banner begins (`feedbackHeight`).
                        snackbarHost = {
                            SnackbarHost(snackbar, Modifier.padding(bottom = if (selected == 0) homeControlsHeight else 0.dp)
                                .onSizeChanged { feedbackHeight = with(density) { it.height.toDp() } })
                        },
                        bottomBar = {
                            // The bar's hard shadow falls to the right and below, so it keeps a little more room there.
                            if (!wide) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                StickerTabBar(AppTab.entries.map { it.title to it.icon }, selected, { selected = it },
                                    Modifier.navigationBarsPadding().widthIn(max = 640.dp).padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp))
                            }
                        },
                    ) { insets ->
                        val direction = LocalLayoutDirection.current
                        // On a phone every tab runs up under the status bar, as on iPhone: the place on Home, and the
                        // other pages as they scroll (EdgeTitleBar). Home keeps its stickers below it.
                        val bleed = !wide
                        val top = insets.calculateTopPadding()
                        Row(Modifier.fillMaxSize().padding(start = insets.calculateStartPadding(direction), top = if (bleed) 0.dp else top,
                            end = insets.calculateEndPadding(direction), bottom = insets.calculateBottomPadding())) {
                            // The scaffold's padding already keeps this row clear of the system bars; a second
                            // inset here pushed the last tab out of a short window.
                            if (wide) NavigationRail(modifier = Modifier.verticalScroll(rememberScrollState()), containerColor = MaterialTheme.colorScheme.background, windowInsets = WindowInsets(0, 0, 0, 0)) {
                                if (short) Spacer(Modifier.height(4.dp)) else {
                                    Spacer(Modifier.height(28.dp))
                                    Icon(Icons.Rounded.EggAlt, "삐약뱅크", Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.height(34.dp))
                                }
                                AppTab.entries.forEachIndexed { index, tab ->
                                    NavigationRailItem(selected == index, { selected = index }, { Icon(tab.icon, null) }, label = { Text(tab.title) },
                                        colors = NavigationRailItemDefaults.colors(indicatorColor = Sunflower, selectedIconColor = WarmInk))
                                    Spacer(Modifier.height(if (short) 2.dp else 14.dp))
                                }
                            }
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                CompositionLocalProvider(LocalPageTop provides if (bleed) top else 0.dp) {
                                tabState.SaveableStateProvider(selected) {
                                    when (selected) {
                                        0 -> HomeScreen(ui, viewModel, onShop = { selected = 1 }, onHistory = { selected = 2 }, onControlsHeightChanged = { homeControlsHeight = it }, feedbackHeight = feedbackHeight, topInset = if (bleed) top else 0.dp)
                                        1 -> ShopScreen(ui, viewModel)
                                        2 -> HistoryScreen(ui, viewModel)
                                        else -> SettingsScreen(ui, viewModel, onExport, onRequestNotifications, onRequestProgress)
                                    }
                                }
                                }
                            }
                        }
                    }
                }
            }
            if (ui.error != null && ui.data != null) {
                IosAlert(viewModel.errorTitle, ui.error!!.ifBlank { "다시 시도해 주세요." }, listOf(IosAction("확인", bold = true) {}), onDismiss = viewModel::clearError)
            }
            // Above every tab, below dialogs: a dialog holds the line until it closes.
            if (ui.data != null && ui.settings.onboarded) CelebrationHost(celebrations, lively = ui.settings.animationEnabled)
        }
        }
    }
}
