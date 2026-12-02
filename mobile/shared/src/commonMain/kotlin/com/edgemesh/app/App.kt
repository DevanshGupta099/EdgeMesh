package com.edgemesh.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private val InactiveNavTint = Color(0xFF63636D)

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
                .background(EdgeMeshColors.PureCanvas),
            containerColor = EdgeMeshColors.PureCanvas,
            bottomBar = {
                StudioBottomBar(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTabName = it.name },
                )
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

@Composable
private fun StudioBottomBar(
    selectedTab: EdgeMeshTab,
    onSelectTab: (EdgeMeshTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(EdgeMeshColors.NavBarSurface)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(
            thickness = 0.5.dp,
            color = EdgeMeshColors.NavBarHairline,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EdgeMeshTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val tint = if (selected) EdgeMeshColors.StudioWhite else InactiveNavTint
                val interactionSource = remember { MutableInteractionSource() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(58.dp)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = { onSelectTab(tab) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    when (tab) {
                        EdgeMeshTab.SCANNER -> ScannerNavIcon(tint = tint)
                        EdgeMeshTab.HISTORY -> HistoryNavIcon(tint = tint)
                        EdgeMeshTab.MODELS -> ModelsNavIcon(tint = tint)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = tint,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
