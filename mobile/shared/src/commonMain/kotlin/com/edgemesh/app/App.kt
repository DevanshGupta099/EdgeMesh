package com.edgemesh.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshTheme
import com.edgemesh.app.core.designsystem.HistoryNavIcon
import com.edgemesh.app.core.designsystem.ModelsNavIcon
import com.edgemesh.app.core.designsystem.ScannerNavIcon
import com.edgemesh.app.data.local.EdgeMeshServices
import com.edgemesh.app.feature.auth.AuthScreen
import com.edgemesh.app.feature.auth.AuthViewModel
import com.edgemesh.app.feature.history.HistoryScreen
import com.edgemesh.app.feature.history.HistoryViewModel
import com.edgemesh.app.feature.models.ModelsScreen
import com.edgemesh.app.feature.models.ModelsViewModel
import com.edgemesh.app.feature.scanner.ScannerScreen
import com.edgemesh.app.feature.scanner.ScannerViewModel

private enum class EdgeMeshTab(val label: String) {
    SCANNER("Scanner"),
    HISTORY("History"),
    MODELS("Models"),
}

@Composable
fun App() {
    EdgeMeshTheme {
        val appPreferences = remember { EdgeMeshServices.appPreferences }
        val gatewayConfigStore = remember { EdgeMeshServices.gatewayConfigStore }
        val prefsState by appPreferences.state.collectAsState()

        if (!prefsState.isAuthenticated) {
            val authViewModel: AuthViewModel = viewModel {
                AuthViewModel(
                    appPreferences = appPreferences,
                    gatewayConfigStore = gatewayConfigStore,
                )
            }
            AuthScreen(viewModel = authViewModel)
            return@EdgeMeshTheme
        }

        val repository = remember { EdgeMeshServices.repository }
        val fileStorage = remember { EdgeMeshServices.fileStorage }
        val outboxSyncEngine = remember { EdgeMeshServices.outboxSyncEngine }
        val syncScheduler = remember { EdgeMeshServices.syncScheduler }
        val visionEngine = remember { EdgeMeshServices.visionEngine }
        val frameCropper = remember { EdgeMeshServices.frameCropper }
        val telemetryProvider = remember { EdgeMeshServices.telemetryProvider }
        val otaModelManager = remember { EdgeMeshServices.otaModelManager }

        LaunchedEffect(syncScheduler) {
            syncScheduler.schedulePeriodicSync(intervalMinutes = 15L)
        }

        val scannerViewModel: ScannerViewModel = viewModel {
            ScannerViewModel(
                repository = repository,
                fileStorage = fileStorage,
                syncScheduler = syncScheduler,
                visionEngine = visionEngine,
                frameCropper = frameCropper,
                telemetryProvider = telemetryProvider,
                appPreferences = appPreferences,
                resolveModelPath = EdgeMeshServices::resolveModelPath,
            )
        }
        val historyViewModel: HistoryViewModel = viewModel {
            HistoryViewModel(
                repository = repository,
                fileStorage = fileStorage,
                outboxSyncEngine = outboxSyncEngine,
                syncScheduler = syncScheduler,
            )
        }
        val modelsViewModel: ModelsViewModel = viewModel {
            ModelsViewModel(
                repository = repository,
                visionEngine = visionEngine,
                gatewayConfigStore = gatewayConfigStore,
                otaModelManager = otaModelManager,
                appPreferences = appPreferences,
                resolveModelPath = EdgeMeshServices::resolveModelPath,
            )
        }

        var selectedTabName by rememberSaveable { mutableStateOf(EdgeMeshTab.SCANNER.name) }
        val selectedTab = EdgeMeshTab.entries.firstOrNull { it.name == selectedTabName }
            ?: EdgeMeshTab.SCANNER

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(EdgeMeshColors.ObsidianBg),
            containerColor = EdgeMeshColors.ObsidianBg,
            bottomBar = {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = EdgeMeshColors.HairlineBorder)
                    NavigationBar(
                        containerColor = EdgeMeshColors.GraphiteSurface,
                        tonalElevation = 0.dp,
                    ) {
                        EdgeMeshTab.entries.forEach { tab ->
                            val selected = tab == selectedTab
                            val iconTint = if (selected) {
                                EdgeMeshColors.ElectricEmerald
                            } else {
                                EdgeMeshColors.TextSecondary
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTabName = tab.name },
                                icon = {
                                    when (tab) {
                                        EdgeMeshTab.SCANNER -> ScannerNavIcon(tint = iconTint)
                                        EdgeMeshTab.HISTORY -> HistoryNavIcon(tint = iconTint)
                                        EdgeMeshTab.MODELS -> ModelsNavIcon(tint = iconTint)
                                    }
                                },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = EdgeMeshColors.ElectricEmerald,
                                    selectedTextColor = EdgeMeshColors.ElectricEmerald,
                                    unselectedIconColor = EdgeMeshColors.TextSecondary,
                                    unselectedTextColor = EdgeMeshColors.TextSecondary,
                                    indicatorColor = EdgeMeshColors.ElectricEmerald.copy(alpha = 0.14f),
                                ),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = innerPadding.calculateBottomPadding()),
            ) {
                when (selectedTab) {
                    EdgeMeshTab.SCANNER -> ScannerScreen(viewModel = scannerViewModel)
                    EdgeMeshTab.HISTORY -> HistoryScreen(viewModel = historyViewModel)
                    EdgeMeshTab.MODELS -> ModelsScreen(viewModel = modelsViewModel)
                }
            }
        }
    }
}
