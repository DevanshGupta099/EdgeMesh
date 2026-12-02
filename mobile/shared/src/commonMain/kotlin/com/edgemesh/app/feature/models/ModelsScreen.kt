package com.edgemesh.app.feature.models

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.designsystem.EdgeMetricCard
import com.edgemesh.app.core.designsystem.StatusBadge
import com.edgemesh.app.core.designsystem.formatFileSizeMb
import com.edgemesh.app.core.designsystem.formatFixed
import com.edgemesh.app.core.platform.BenchmarkResult
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ModelManifest
import com.edgemesh.app.domain.model.ThermalState

@Composable
fun ModelsScreen(
    viewModel: ModelsViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(EdgeMeshColors.ObsidianBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column {
            Text(
                text = "Edge Models & Runtime",
                style = MaterialTheme.typography.headlineSmall,
                color = EdgeMeshColors.TextPrimary,
            )
            Text(
                text = "SHA-256 verified OTA packs, delegate priority & thermal policy",
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextSecondary,
            )
        }

        SectionHeading("ACTIVE DOMAIN PACKS")
        state.models.forEach { manifest ->
            ModelPackCard(
                manifest = manifest,
                isActive = manifest.domainPack == state.activeModel?.domainPack,
                onSelect = { viewModel.selectPack(manifest.domainPack) },
            )
        }

        SectionHeading("PREFERRED HARDWARE DELEGATE")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HardwareDelegate.entries.forEach { delegate ->
                val selected = delegate == state.preferredDelegate
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) {
                                EdgeMeshColors.CoolCyan.copy(alpha = 0.16f)
                            } else {
                                EdgeMeshColors.GraphiteSurface
                            },
                        )
                        .border(
                            1.dp,
                            if (selected) {
                                EdgeMeshColors.CoolCyan.copy(alpha = 0.75f)
                            } else {
                                EdgeMeshColors.HairlineBorder
                            },
                            RoundedCornerShape(10.dp),
                        )
                        .clickable { viewModel.selectDelegate(delegate) }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = delegate.name,
                            style = EdgeMeshMonoStyles.HudReadout,
                            color = if (selected) EdgeMeshColors.CoolCyan else EdgeMeshColors.TextPrimary,
                        )
                        Text(
                            text = "Priority ${delegate.priority + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EdgeMeshColors.TextMuted,
                        )
                    }
                }
            }
        }

        SectionHeading("ON-DEVICE LITERT BENCHMARK")
        Button(
            onClick = viewModel::runOnDeviceBenchmark,
            enabled = !state.isBenchmarkRunning,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = EdgeMeshColors.ElectricEmerald,
                contentColor = Color(0xFF06130E),
                disabledContainerColor = EdgeMeshColors.ElectricEmerald.copy(alpha = 0.35f),
                disabledContentColor = Color(0xFF06130E),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
        ) {
            Text(
                text = if (state.isBenchmarkRunning) {
                    "RUNNING 20 ITERATIONS (5 WARMUP)..."
                } else {
                    "RUN ON-DEVICE BENCHMARK"
                },
                style = EdgeMeshMonoStyles.HudReadout.copy(fontWeight = FontWeight.Bold),
            )
        }

        state.benchmarkError?.let { errorMsg ->
            EdgeMetricCard(
                modifier = Modifier.fillMaxWidth(),
                borderColor = EdgeMeshColors.SignalCrimson,
            ) {
                Text(
                    text = "BENCHMARK ERROR",
                    style = EdgeMeshMonoStyles.HudReadout,
                    color = EdgeMeshColors.SignalCrimson,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = errorMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = EdgeMeshColors.TextPrimary,
                )
            }
        }

        state.liveBenchmarkResult?.let { result ->
            LiveBenchmarkResultCard(result = result)
        }

        SectionHeading("THERMAL GOVERNOR POLICY TABLE")
        EdgeMetricCard(modifier = Modifier.fillMaxWidth()) {
            state.thermalPolicies.forEachIndexed { index, row ->
                val stateColor = when (row.state) {
                    ThermalState.NOMINAL -> EdgeMeshColors.ElectricEmerald
                    ThermalState.MODERATE -> EdgeMeshColors.CoolCyan
                    ThermalState.SEVERE -> EdgeMeshColors.PrecisionAmber
                    ThermalState.CRITICAL -> EdgeMeshColors.SignalCrimson
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(label = row.state.name, color = stateColor)
                    Text(
                        text = "${row.policy.targetAnalyzerFps} FPS",
                        style = EdgeMeshMonoStyles.HudReadout,
                        color = EdgeMeshColors.TextPrimary,
                    )
                    Text(
                        text = row.policy.preferredDelegateFallback.joinToString(" -> ") { it.name },
                        style = EdgeMeshMonoStyles.HashOrKey,
                        color = EdgeMeshColors.TextSecondary,
                    )
                }
                if (index < state.thermalPolicies.lastIndex) {
                    HorizontalDivider(color = EdgeMeshColors.HairlineBorder)
                }
            }
        }

        SectionHeading("QUANTIZATION BENCHMARK REFERENCE")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.benchmarks.forEach { bench ->
                val isActiveRef = bench.precision == "INT8"
                EdgeMetricCard(
                    modifier = Modifier.weight(1f),
                    borderColor = if (isActiveRef) {
                        EdgeMeshColors.ElectricEmerald.copy(alpha = 0.6f)
                    } else {
                        EdgeMeshColors.HairlineBorder
                    },
                ) {
                    Text(
                        text = bench.precision,
                        style = EdgeMeshMonoStyles.HudReadout,
                        color = if (isActiveRef) EdgeMeshColors.ElectricEmerald else EdgeMeshColors.CoolCyan,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = bench.avgLatencyMs,
                        style = EdgeMeshMonoStyles.LargeMetric,
                        color = EdgeMeshColors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = bench.modelSize,
                        style = EdgeMeshMonoStyles.HashOrKey,
                        color = EdgeMeshColors.TextSecondary,
                    )
                    Text(
                        text = bench.mapScore,
                        style = EdgeMeshMonoStyles.HashOrKey,
                        color = EdgeMeshColors.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = bench.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = EdgeMeshColors.TextMuted,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun LiveBenchmarkResultCard(result: BenchmarkResult) {
    val borderAccent = if (result.fallbackOccurred) {
        EdgeMeshColors.PrecisionAmber.copy(alpha = 0.7f)
    } else {
        EdgeMeshColors.ElectricEmerald.copy(alpha = 0.8f)
    }

    EdgeMetricCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = borderAccent,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusBadge(
                label = "RESOLVED: ${result.resolvedDelegate.name}",
                color = EdgeMeshColors.ElectricEmerald,
            )
            if (result.fallbackOccurred) {
                StatusBadge(
                    label = "FALLBACK FROM ${result.requestedDelegate.name}",
                    color = EdgeMeshColors.PrecisionAmber,
                )
            } else {
                StatusBadge(
                    label = "DIRECT MATCH",
                    color = EdgeMeshColors.CoolCyan,
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BenchmarkMetricColumn(
                label = "p50 LATENCY",
                value = "${formatFixed(result.p50Ms, 1)} ms",
            )
            BenchmarkMetricColumn(
                label = "p95 LATENCY",
                value = "${formatFixed(result.p95Ms, 1)} ms",
            )
            BenchmarkMetricColumn(
                label = "THROUGHPUT",
                value = "${formatFixed(result.avgFps, 1)} FPS",
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "${result.iterations} measured • ${result.warmupIterations} warmup • ${formatFileSizeMb(result.modelSizeBytes)} INT8",
            style = EdgeMeshMonoStyles.HashOrKey,
            color = EdgeMeshColors.TextSecondary,
        )
    }
}

@Composable
private fun BenchmarkMetricColumn(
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
private fun SectionHeading(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = EdgeMeshColors.TextSecondary,
    )
}

@Composable
private fun ModelPackCard(
    manifest: ModelManifest,
    isActive: Boolean,
    onSelect: (DomainPack) -> Unit,
) {
    val borderColor = if (isActive) {
        EdgeMeshColors.ElectricEmerald.copy(alpha = 0.8f)
    } else {
        EdgeMeshColors.HairlineBorder
    }

    EdgeMetricCard(
        onClick = { onSelect(manifest.domainPack) },
        borderColor = borderColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = manifest.domainPack.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = EdgeMeshColors.TextPrimary,
                )
                Text(
                    text = manifest.domainPack.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = EdgeMeshColors.TextSecondary,
                )
            }
            if (isActive) {
                StatusBadge(label = "ACTIVE", color = EdgeMeshColors.ElectricEmerald)
            } else {
                StatusBadge(label = "STANDBY", color = EdgeMeshColors.TextMuted)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${manifest.semver} • ${manifest.quantizationType} • ${formatFileSizeMb(manifest.fileSizeBytes)}",
                style = EdgeMeshMonoStyles.HudReadout,
                color = EdgeMeshColors.CoolCyan,
            )
            Text(
                text = "Canary ${manifest.canaryCohortPercent}%",
                style = EdgeMeshMonoStyles.HudReadout,
                color = EdgeMeshColors.TextSecondary,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "SHA-256: ${manifest.sha256Hash.take(16)}…${manifest.sha256Hash.takeLast(8)}",
                style = EdgeMeshMonoStyles.HashOrKey,
                color = EdgeMeshColors.TextMuted,
            )
            StatusBadge(label = "SHA VERIFIED", color = EdgeMeshColors.ElectricEmerald)
        }
    }
}
