package com.edgemesh.app.feature.models

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edgemesh.app.core.designsystem.CheckmarkIcon
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.designsystem.InlineStatusDot
import com.edgemesh.app.core.designsystem.StudioSegmentedControl
import com.edgemesh.app.core.designsystem.StudioSurfaceCard
import com.edgemesh.app.core.designsystem.formatFileSizeMb
import com.edgemesh.app.core.designsystem.formatFixed
import com.edgemesh.app.core.platform.BenchmarkResult
import com.edgemesh.app.data.ota.OtaState
import com.edgemesh.app.data.ota.OtaStatusSnapshot
import com.edgemesh.app.data.remote.GatewayConfig
import com.edgemesh.app.data.remote.TransportMode
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ModelManifest
import com.edgemesh.app.domain.model.ThermalState
import com.edgemesh.app.feature.auth.AuthViewModel

@Composable
fun ModelsScreen(
    viewModel: ModelsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(EdgeMeshColors.PureCanvas)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Editorial header
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Models & Runtime",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = EdgeMeshColors.TextPrimary,
            )
            Text(
                text = "OTA packs, delegates & thermal governor",
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextSecondary,
            )
        }

        // 1. Active Domain Pack Control (Segmented Control + ONE refined Active Pack Card)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Active model pack")
            val packs = DomainPack.entries
            val selectedPack = state.activeModel?.domainPack ?: DomainPack.LOGISTICS
            val selectedPackIdx = packs.indexOf(selectedPack).coerceAtLeast(0)
            StudioSegmentedControl(
                options = packs.map { it.displayName },
                selectedIndex = selectedPackIdx,
                onSelect = { idx -> viewModel.selectPack(packs[idx]) },
            )

            val activeManifest = state.activeModel ?: state.models.firstOrNull { it.domainPack == selectedPack }
            activeManifest?.let { manifest ->
                ActivePackCard(manifest = manifest)
            }
        }

        // 2. Hardware Delegate & Live Benchmark Card + 20-Sample Latency Sparkline Bar Chart
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Hardware delegate & benchmark")
            val delegates = HardwareDelegate.entries
            val delegateIdx = delegates.indexOf(state.preferredDelegate).coerceAtLeast(0)
            StudioSegmentedControl(
                options = delegates.map { it.name },
                selectedIndex = delegateIdx,
                onSelect = { idx -> viewModel.selectDelegate(delegates[idx]) },
            )

            Button(
                onClick = viewModel::runOnDeviceBenchmark,
                enabled = !state.isBenchmarkRunning,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EdgeMeshColors.StudioWhite,
                    contentColor = EdgeMeshColors.PureCanvas,
                    disabledContainerColor = EdgeMeshColors.ElevatedControl,
                    disabledContentColor = EdgeMeshColors.TextMuted,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(
                    text = if (state.isBenchmarkRunning) {
                        "Running 20 iterations…"
                    } else {
                        "Run on-device benchmark"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
            }

            state.benchmarkError?.let { errorMsg ->
                StudioSurfaceCard(
                    borderColor = EdgeMeshColors.StatusCritical.copy(alpha = 0.5f),
                    contentPadding = 14.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    InlineStatusDot(
                        label = "Benchmark error",
                        color = EdgeMeshColors.StatusCritical,
                        textColor = EdgeMeshColors.StatusCritical,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = errorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = EdgeMeshColors.TextSecondary,
                    )
                }
            }

            state.liveBenchmarkResult?.let { result ->
                LiveBenchmarkChartCard(result = result)
            }
        }

        // 3. Grouped Section: Gateway & OTA updates
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Gateway & OTA updates")
            GroupedGatewayOtaCard(
                gatewayConfig = state.gatewayConfig,
                otaStatus = state.otaStatus,
                isOtaBusy = state.isOtaBusy,
                canRollback = !state.activeModel?.previousLocalFilePath.isNullOrBlank(),
                onSelectMode = viewModel::setTransportMode,
                onGatewayUrlChange = viewModel::setGatewayUrl,
                onCheckOta = viewModel::checkOtaUpdate,
                onRollback = viewModel::rollbackActiveModel,
            )
        }

        // 4. Grouped Section: Thermal governor + Quantization reference
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Thermal governor")
            StudioSurfaceCard(
                contentPadding = 0.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                state.thermalPolicies.forEachIndexed { index, row ->
                    val stateColor = when (row.state) {
                        ThermalState.NOMINAL -> EdgeMeshColors.StatusHealthy
                        ThermalState.MODERATE -> EdgeMeshColors.TextSecondary
                        ThermalState.SEVERE -> EdgeMeshColors.StatusAmber
                        ThermalState.CRITICAL -> EdgeMeshColors.StatusCritical
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InlineStatusDot(
                            label = row.state.name.lowercase().replaceFirstChar { it.uppercase() },
                            color = stateColor,
                            textColor = EdgeMeshColors.TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${row.policy.targetAnalyzerFps} fps",
                            style = EdgeMeshMonoStyles.HudReadout,
                            color = EdgeMeshColors.TextPrimary,
                            modifier = Modifier.width(68.dp),
                        )
                        Text(
                            text = row.policy.preferredDelegateFallback.joinToString(" → ") { it.name },
                            style = EdgeMeshMonoStyles.HashOrKey,
                            color = EdgeMeshColors.TextSecondary,
                        )
                    }
                    if (index < state.thermalPolicies.lastIndex) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = EdgeMeshColors.InnerDivider,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }

            // Compact 3-column quantization baseline strip
            StudioSurfaceCard(
                contentPadding = 0.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(vertical = 14.dp),
                ) {
                    state.benchmarks.forEachIndexed { index, bench ->
                        val isInt8 = bench.precision == "INT8"
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = if (isInt8) "${bench.precision} · Active" else bench.precision,
                                style = EdgeMeshMonoStyles.MicroMono,
                                color = if (isInt8) EdgeMeshColors.StudioWhite else EdgeMeshColors.TextMuted,
                            )
                            Text(
                                text = bench.avgLatencyMs,
                                style = EdgeMeshMonoStyles.MediumMetric,
                                color = EdgeMeshColors.TextPrimary,
                            )
                            Text(
                                text = "${bench.modelSize} · ${bench.mapScore}",
                                style = EdgeMeshMonoStyles.MicroMono,
                                color = EdgeMeshColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (index < state.benchmarks.lastIndex) {
                            VerticalDivider(thickness = 0.5.dp, color = EdgeMeshColors.InnerDivider)
                        }
                    }
                }
            }
        }

        // 5. Grouped Section: Workspace & device
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle("Workspace & device")
            GroupedWorkspaceCard(
                email = state.session.userEmail ?: "Offline field operator",
                roleName = state.session.userRole.displayName,
                orgId = state.session.orgId,
                deviceId = state.session.deviceId,
                isOfflineSession = state.session.authToken.isNullOrBlank() ||
                    state.session.authToken.startsWith(AuthViewModel.SANDBOX_SESSION_PREFIX),
                onSignOut = viewModel::signOut,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun ActivePackCard(manifest: ModelManifest) {
    val cohortFraction = (manifest.canaryCohortPercent.coerceIn(0, 100) / 100f)
    StudioSurfaceCard(
        contentPadding = 16.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = manifest.domainPack.displayName,
                style = MaterialTheme.typography.titleLarge,
                color = EdgeMeshColors.TextPrimary,
            )
            InlineStatusDot(
                label = "Active",
                color = EdgeMeshColors.StatusHealthy,
                textColor = EdgeMeshColors.TextPrimary,
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = manifest.domainPack.description,
            style = MaterialTheme.typography.bodySmall,
            color = EdgeMeshColors.TextSecondary,
        )

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val sizeLabel = if (manifest.fileSizeBytes > 0L) {
                formatFileSizeMb(manifest.fileSizeBytes)
            } else {
                "OTA pending"
            }
            Text(
                text = "${manifest.semver} · ${manifest.quantizationType} · $sizeLabel",
                style = EdgeMeshMonoStyles.HudReadout,
                color = EdgeMeshColors.TextPrimary,
            )
            Text(
                text = "Canary ${manifest.canaryCohortPercent}%",
                style = EdgeMeshMonoStyles.HudReadout,
                color = EdgeMeshColors.TextSecondary,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(EdgeMeshColors.ElevatedControl),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(cohortFraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(EdgeMeshColors.StudioWhite),
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(thickness = 0.5.dp, color = EdgeMeshColors.InnerDivider)
        Spacer(modifier = Modifier.height(10.dp))

        val isArtifactVerified = manifest.sha256Hash.isNotBlank() && !manifest.localFilePath.isNullOrBlank()
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (manifest.sha256Hash.isNotBlank()) {
                    "SHA-256 ${manifest.sha256Hash.take(14)}…${manifest.sha256Hash.takeLast(8)}"
                } else {
                    "No domain weights downloaded · using fallback runtime"
                },
                style = EdgeMeshMonoStyles.HashOrKey,
                color = EdgeMeshColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            if (isArtifactVerified) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CheckmarkIcon(tint = EdgeMeshColors.StatusHealthy)
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "Verified",
                        style = MaterialTheme.typography.labelMedium,
                        color = EdgeMeshColors.TextSecondary,
                    )
                }
            } else {
                InlineStatusDot(
                    label = "OTA pending",
                    color = EdgeMeshColors.StatusAmber,
                    textColor = EdgeMeshColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun LiveBenchmarkChartCard(result: BenchmarkResult) {
    StudioSurfaceCard(
        contentPadding = 16.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InlineStatusDot(
                label = if (result.fallbackOccurred) {
                    "${result.resolvedDelegate.name} (fallback from ${result.requestedDelegate.name})"
                } else {
                    "${result.resolvedDelegate.name} delegate"
                },
                color = if (result.fallbackOccurred) EdgeMeshColors.StatusAmber else EdgeMeshColors.StatusHealthy,
                textColor = EdgeMeshColors.TextPrimary,
            )
            Text(
                text = "${result.iterations} samples",
                style = EdgeMeshMonoStyles.MicroMono,
                color = EdgeMeshColors.TextMuted,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BenchmarkStatCol(label = "p50", value = "${formatFixed(result.p50Ms, 1)} ms")
            BenchmarkStatCol(label = "p95", value = "${formatFixed(result.p95Ms, 1)} ms")
            BenchmarkStatCol(label = "Throughput", value = "${formatFixed(result.avgFps, 1)} fps")
        }

        val samples = result.sampleDurationsMs
        if (samples.isNotEmpty()) {
            Spacer(modifier = Modifier.height(16.dp))
            LatencyDistributionChart(
                samplesMs = samples,
                p50Ms = result.p50Ms,
                p95Ms = result.p95Ms,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Sample 1..${samples.size} (${result.warmupIterations} warmup)",
                    style = EdgeMeshMonoStyles.MicroMono,
                    color = EdgeMeshColors.TextMuted,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(EdgeMeshColors.TextSecondary),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "p50",
                            style = EdgeMeshMonoStyles.MicroMono,
                            color = EdgeMeshColors.TextMuted,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(EdgeMeshColors.StudioWhite),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "p95",
                            style = EdgeMeshMonoStyles.MicroMono,
                            color = EdgeMeshColors.TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LatencyDistributionChart(
    samplesMs: List<Double>,
    p50Ms: Double,
    p95Ms: Double,
) {
    val maxVal = maxOf(samplesMs.maxOrNull() ?: 1.0, p95Ms * 1.15, 1.0)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(EdgeMeshColors.RecessedSurface)
            .border(0.5.dp, EdgeMeshColors.InnerDivider, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val count = samplesMs.size
            if (count == 0) return@Canvas

            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            val p50Y = (h - (p50Ms / maxVal).toFloat() * h).coerceIn(0f, h)
            val p95Y = (h - (p95Ms / maxVal).toFloat() * h).coerceIn(0f, h)

            // Reference dashed lines for p50 & p95
            drawLine(
                color = EdgeMeshColors.TextMuted.copy(alpha = 0.65f),
                start = Offset(0f, p50Y),
                end = Offset(w, p50Y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dashEffect,
            )
            drawLine(
                color = EdgeMeshColors.StudioWhite.copy(alpha = 0.55f),
                start = Offset(0f, p95Y),
                end = Offset(w, p95Y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dashEffect,
            )

            // Monochrome titanium bars
            val slotW = w / count.toFloat()
            val barW = (slotW * 0.56f).coerceAtLeast(3.dp.toPx())
            val radiusPx = 2.dp.toPx()

            samplesMs.forEachIndexed { idx, value ->
                val ratio = (value / maxVal).toFloat().coerceIn(0.06f, 1f)
                val barH = ratio * h
                val x = idx * slotW + (slotW - barW) / 2f
                val y = h - barH
                val barColor = when {
                    value >= p95Ms -> EdgeMeshColors.StudioWhite
                    value >= p50Ms -> EdgeMeshColors.TextSecondary
                    else -> EdgeMeshColors.TextMuted.copy(alpha = 0.78f)
                }
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                )
            }
        }
    }
}

@Composable
private fun BenchmarkStatCol(
    label: String,
    value: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = EdgeMeshColors.TextMuted,
        )
        Text(
            text = value,
            style = EdgeMeshMonoStyles.LargeMetric,
            color = EdgeMeshColors.TextPrimary,
        )
    }
}

@Composable
private fun GroupedGatewayOtaCard(
    gatewayConfig: GatewayConfig,
    otaStatus: OtaStatusSnapshot,
    isOtaBusy: Boolean,
    canRollback: Boolean,
    onSelectMode: (TransportMode) -> Unit,
    onGatewayUrlChange: (String) -> Unit,
    onCheckOta: () -> Unit,
    onRollback: () -> Unit,
) {
    val otaDotColor = when (otaStatus.state) {
        OtaState.ACTIVATED, OtaState.UP_TO_DATE -> EdgeMeshColors.StatusHealthy
        OtaState.CHECKING, OtaState.DOWNLOADING, OtaState.VERIFYING_SHA256, OtaState.DRY_RUN_SMOKE_TEST ->
            EdgeMeshColors.StudioWhite
        OtaState.ROLLED_BACK -> EdgeMeshColors.StatusAmber
        OtaState.REJECTED_TAMPERED, OtaState.REJECTED_CORRUPT, OtaState.ERROR -> EdgeMeshColors.StatusCritical
        OtaState.IDLE -> EdgeMeshColors.TextMuted
    }

    StudioSurfaceCard(
        contentPadding = 16.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Transport mode",
                    style = MaterialTheme.typography.titleSmall,
                    color = EdgeMeshColors.TextPrimary,
                )
                InlineStatusDot(
                    label = if (gatewayConfig.mode == TransportMode.SANDBOX_LOOPBACK) "Sandbox" else "Live gateway",
                    color = if (gatewayConfig.mode == TransportMode.SANDBOX_LOOPBACK) {
                        EdgeMeshColors.TextSecondary
                    } else {
                        EdgeMeshColors.StatusHealthy
                    },
                )
            }

            StudioSegmentedControl(
                options = listOf("Sandbox", "Live"),
                selectedIndex = if (gatewayConfig.mode == TransportMode.SANDBOX_LOOPBACK) 0 else 1,
                onSelect = { idx ->
                    onSelectMode(if (idx == 0) TransportMode.SANDBOX_LOOPBACK else TransportMode.LIVE_GATEWAY)
                },
            )

            if (gatewayConfig.mode == TransportMode.LIVE_GATEWAY) {
                OutlinedTextField(
                    value = gatewayConfig.baseUrl,
                    onValueChange = onGatewayUrlChange,
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "ConnectRPC gateway URL",
                            style = MaterialTheme.typography.bodySmall,
                            color = EdgeMeshColors.TextMuted,
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                    textStyle = EdgeMeshMonoStyles.HashOrKey.copy(color = EdgeMeshColors.TextPrimary),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EdgeMeshColors.StudioWhite,
                        unfocusedBorderColor = EdgeMeshColors.HairlineStroke,
                        focusedContainerColor = EdgeMeshColors.RecessedSurface,
                        unfocusedContainerColor = EdgeMeshColors.RecessedSurface,
                        cursorColor = EdgeMeshColors.StudioWhite,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = EdgeMeshColors.InnerDivider)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "OTA status",
                    style = MaterialTheme.typography.titleSmall,
                    color = EdgeMeshColors.TextPrimary,
                )
                InlineStatusDot(
                    label = formatOtaState(otaStatus.state),
                    color = otaDotColor,
                )
            }

            Text(
                text = otaStatus.message,
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onCheckOta,
                    enabled = !isOtaBusy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(0.75.dp, EdgeMeshColors.HairlineStroke),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = EdgeMeshColors.SecondaryButtonBg,
                        contentColor = EdgeMeshColors.StudioWhite,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                ) {
                    Text(
                        text = if (isOtaBusy) "Verifying…" else "Check OTA update",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                if (canRollback) {
                    OutlinedButton(
                        onClick = onRollback,
                        enabled = !isOtaBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(0.75.dp, EdgeMeshColors.StatusAmber.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = EdgeMeshColors.StatusAmber,
                        ),
                        modifier = Modifier.height(42.dp),
                    ) {
                        Text(
                            text = "Rollback",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupedWorkspaceCard(
    email: String,
    roleName: String,
    orgId: String,
    deviceId: String,
    isOfflineSession: Boolean,
    onSignOut: () -> Unit,
) {
    StudioSurfaceCard(
        contentPadding = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = email,
                        style = MaterialTheme.typography.titleSmall,
                        color = EdgeMeshColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    InlineStatusDot(
                        label = if (isOfflineSession) "Offline mode" else "Workspace",
                        color = if (isOfflineSession) EdgeMeshColors.StatusAmber else EdgeMeshColors.StatusHealthy,
                    )
                }
                Text(
                    text = "$roleName · $orgId",
                    style = MaterialTheme.typography.bodySmall,
                    color = EdgeMeshColors.TextSecondary,
                )
                Text(
                    text = "Device · $deviceId",
                    style = EdgeMeshMonoStyles.HashOrKey,
                    color = EdgeMeshColors.TextMuted,
                )
            }

            HorizontalDivider(thickness = 0.5.dp, color = EdgeMeshColors.InnerDivider)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onSignOut)
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Sign out",
                    style = MaterialTheme.typography.labelLarge,
                    color = EdgeMeshColors.StatusCritical,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = EdgeMeshColors.TextSecondary,
    )
}

private fun formatOtaState(state: OtaState): String = when (state) {
    OtaState.IDLE -> "Idle"
    OtaState.CHECKING -> "Checking"
    OtaState.DOWNLOADING -> "Downloading"
    OtaState.VERIFYING_SHA256 -> "Verifying SHA-256"
    OtaState.DRY_RUN_SMOKE_TEST -> "Smoke test"
    OtaState.ACTIVATED -> "Activated"
    OtaState.UP_TO_DATE -> "Up to date"
    OtaState.ROLLED_BACK -> "Rolled back"
    OtaState.REJECTED_TAMPERED -> "Rejected (tampered)"
    OtaState.REJECTED_CORRUPT -> "Rejected (corrupt)"
    OtaState.ERROR -> "Error"
}
