package com.edgemesh.app.feature.scanner

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.designsystem.HudGlassPill
import com.edgemesh.app.core.designsystem.StatusBadge
import com.edgemesh.app.core.designsystem.formatFixed
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.ThermalState
import kotlin.math.roundToInt

@Composable
fun ScannerScreen(
    viewModel: ScannerViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()
    val visionEngine = viewModel.visionEngine

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EdgeMeshColors.ObsidianBg),
    ) {
        if (state.mode == ScannerMode.LIVE && visionEngine != null) {
            CameraPreviewSurface(
                visionEngine = visionEngine,
                targetFps = state.throttlePolicy.targetAnalyzerFps,
                onFrameAnalyzed = viewModel::onLiveFrameAnalyzed,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Normalized detections + ROI crop + framing reticles overlay
        ViewfinderCanvasOverlay(
            state = state,
            showGridBackground = state.mode == ScannerMode.SIM || visionEngine == null,
            modifier = Modifier.fillMaxSize(),
        )

        // Top translucent glass Telemetry HUD
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TelemetryHudBar(
                state = state,
                liveSupported = visionEngine != null,
                onSelectMode = viewModel::setScannerMode,
            )

            if (state.throttlePolicy.emitThrottleWarning) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = EdgeMeshColors.SignalCrimson.copy(alpha = 0.18f),
                    border = BorderStroke(1.dp, EdgeMeshColors.SignalCrimson.copy(alpha = 0.65f)),
                ) {
                    Text(
                        text = "THERMAL CRITICAL • CPU FALLBACK • CAPPED AT ${state.throttlePolicy.targetAnalyzerFps} FPS",
                        style = EdgeMeshMonoStyles.HudReadout,
                        color = EdgeMeshColors.SignalCrimson,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            AnimatedVisibility(
                visible = state.captureBanner != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                state.captureBanner?.let { banner ->
                    CaptureBannerCard(
                        banner = banner,
                        onDismiss = viewModel::dismissBanner,
                    )
                }
            }
        }

        // Bottom glass control dock
        ScannerControlDock(
            state = state,
            onSelectPack = viewModel::selectDomainPack,
            onSelectScenario = viewModel::selectScenario,
            onCycleThermal = viewModel::cycleThermalState,
            onToggleOffline = viewModel::toggleOfflineMode,
            onToggleForceEscalate = viewModel::toggleForceEscalate,
            onCapture = viewModel::captureInspection,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun ViewfinderCanvasOverlay(
    state: ScannerUiState,
    showGridBackground: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    BoxWithConstraints(modifier = modifier) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            if (showGridBackground) {
                val gridColor = Color(0xFF141A24)
                val cols = 6
                val rows = 10
                for (i in 1 until cols) {
                    val x = w * i / cols
                    drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
                }
                for (j in 1 until rows) {
                    val y = h * j / rows
                    drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
                }
            }

            // Center tactical crosshair
            val cx = w / 2f
            val cy = h * 0.42f
            val arm = 14.dp.toPx()
            val reticleColor = EdgeMeshColors.HairlineBorder.copy(alpha = 0.9f)
            drawLine(reticleColor, Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = 1.2.dp.toPx())
            drawLine(reticleColor, Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = 1.2.dp.toPx())

            // Viewfinder framing reticles
            val margin = 20.dp.toPx()
            val topY = h * 0.14f
            val bottomY = h * 0.64f
            val cornerLen = 18.dp.toPx()
            val reticleStroke = 1.5.dp.toPx()
            drawLine(EdgeMeshColors.TextMuted, Offset(margin, topY), Offset(margin + cornerLen, topY), reticleStroke)
            drawLine(EdgeMeshColors.TextMuted, Offset(margin, topY), Offset(margin, topY + cornerLen), reticleStroke)
            drawLine(EdgeMeshColors.TextMuted, Offset(w - margin, topY), Offset(w - margin - cornerLen, topY), reticleStroke)
            drawLine(EdgeMeshColors.TextMuted, Offset(w - margin, topY), Offset(w - margin, topY + cornerLen), reticleStroke)
            drawLine(EdgeMeshColors.TextMuted, Offset(margin, bottomY), Offset(margin + cornerLen, bottomY), reticleStroke)
            drawLine(EdgeMeshColors.TextMuted, Offset(margin, bottomY), Offset(margin, bottomY - cornerLen), reticleStroke)
            drawLine(EdgeMeshColors.TextMuted, Offset(w - margin, bottomY), Offset(w - margin - cornerLen, bottomY), reticleStroke)
            drawLine(EdgeMeshColors.TextMuted, Offset(w - margin, bottomY), Offset(w - margin, bottomY - cornerLen), reticleStroke)

            // Detection boxes
            state.detections.forEach { box ->
                val color = when {
                    box.confidence >= 0.75f -> EdgeMeshColors.ElectricEmerald
                    box.confidence >= 0.35f -> EdgeMeshColors.PrecisionAmber
                    else -> EdgeMeshColors.TextMuted
                }
                val left = box.left * w
                val top = box.top * h
                val boxW = (box.right - box.left) * w
                val boxH = (box.bottom - box.top) * h

                drawRect(
                    color = color.copy(alpha = if (box.confidence >= 0.35f) 0.11f else 0.05f),
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                )
                drawRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(boxW, boxH),
                    style = Stroke(width = if (box.confidence >= 0.35f) 2.dp.toPx() else 1.dp.toPx()),
                )
            }

            // Padded ROI Crop Box when CLOUD_ESCALATED
            val crop = state.routingResult.targetCropRegion
            if (state.routingResult.decision == RoutingDecision.CLOUD_ESCALATED && crop != null) {
                val left = crop.left * w
                val top = crop.top * h
                val cropW = (crop.right - crop.left) * w
                val cropH = (crop.bottom - crop.top) * h
                drawRect(
                    color = EdgeMeshColors.PrecisionAmber,
                    topLeft = Offset(left, top),
                    size = Size(cropW, cropH),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f),
                    ),
                )
            }
        }

        // Detection labels
        state.detections.forEach { box ->
            val color = when {
                box.confidence >= 0.75f -> EdgeMeshColors.ElectricEmerald
                box.confidence >= 0.35f -> EdgeMeshColors.PrecisionAmber
                else -> EdgeMeshColors.TextMuted
            }
            val xPx = (box.left * widthPx).roundToInt().coerceAtLeast(8)
            val yPx = ((box.top * heightPx) - with(density) { 22.dp.toPx() }).roundToInt().coerceAtLeast(8)

            Box(
                modifier = Modifier
                    .offset { IntOffset(xPx, yPx) }
                    .clip(RoundedCornerShape(4.dp))
                    .background(EdgeMeshColors.HudGlassSurface)
                    .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "${box.label} ${formatFixed(box.confidence, 2)}",
                    style = EdgeMeshMonoStyles.HudReadout,
                    color = color,
                    maxLines = 1,
                )
            }
        }

        // Padded ROI Crop label
        val crop = state.routingResult.targetCropRegion
        if (state.routingResult.decision == RoutingDecision.CLOUD_ESCALATED && crop != null) {
            val cropXPx = (crop.left * widthPx).roundToInt().coerceAtLeast(8)
            val cropYPx = ((crop.bottom * heightPx) + with(density) { 4.dp.toPx() }).roundToInt()
                .coerceAtMost((heightPx * 0.68f).roundToInt())
            Box(
                modifier = Modifier
                    .offset { IntOffset(cropXPx, cropYPx) }
                    .clip(RoundedCornerShape(4.dp))
                    .background(EdgeMeshColors.PrecisionAmber.copy(alpha = 0.20f))
                    .border(1.dp, EdgeMeshColors.PrecisionAmber, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "PADDED ROI CROP • ESCALATE",
                    style = EdgeMeshMonoStyles.HudReadout,
                    color = EdgeMeshColors.PrecisionAmber,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TelemetryHudBar(
    state: ScannerUiState,
    liveSupported: Boolean,
    onSelectMode: (ScannerMode) -> Unit,
) {
    val thermalColor = when (state.thermalState) {
        ThermalState.NOMINAL -> EdgeMeshColors.ElectricEmerald
        ThermalState.MODERATE -> EdgeMeshColors.CoolCyan
        ThermalState.SEVERE -> EdgeMeshColors.PrecisionAmber
        ThermalState.CRITICAL -> EdgeMeshColors.SignalCrimson
    }

    val routingColor = when (state.routingResult.decision) {
        RoutingDecision.LOCAL_RESOLVED -> EdgeMeshColors.ElectricEmerald
        RoutingDecision.CLOUD_ESCALATED -> EdgeMeshColors.PrecisionAmber
        RoutingDecision.DISCARDED -> EdgeMeshColors.TextMuted
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HudGlassPill(
            modifier = Modifier.fillMaxWidth(),
            borderColor = EdgeMeshColors.HairlineBorder,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${formatFixed(state.telemetry.inferenceLatencyMs, 1)}ms",
                    style = EdgeMeshMonoStyles.HudReadout,
                    color = EdgeMeshColors.TextPrimary,
                )
                HudSeparator()
                Text(
                    text = state.activeDelegate.name,
                    style = EdgeMeshMonoStyles.HudReadout,
                    color = EdgeMeshColors.CoolCyan,
                )
                HudSeparator()
                Text(
                    text = "${formatFixed(state.telemetry.fps, 0)} FPS",
                    style = EdgeMeshMonoStyles.HudReadout,
                    color = EdgeMeshColors.TextPrimary,
                )
                HudSeparator()
                Text(
                    text = state.thermalState.name,
                    style = EdgeMeshMonoStyles.HudReadout,
                    color = thermalColor,
                )
                StatusBadge(
                    label = if (state.isOfflineMode) "OFFLINE" else "ONLINE",
                    color = if (state.isOfflineMode) EdgeMeshColors.PrecisionAmber else EdgeMeshColors.ElectricEmerald,
                )
            }
        }

        // Live routing preview strip + LIVE / SIM mode pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusBadge(
                label = "${state.routingResult.decision.name} • ${formatFixed(state.routingResult.topConfidence, 2)}",
                color = routingColor,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "${state.activePack.displayName.uppercase()} ${state.activeModelVersion}",
                    style = EdgeMeshMonoStyles.HudReadout,
                    color = EdgeMeshColors.TextSecondary,
                )
                if (liveSupported) {
                    ModeTogglePill(
                        selectedMode = state.mode,
                        onSelectMode = onSelectMode,
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeTogglePill(
    selectedMode: ScannerMode,
    onSelectMode: (ScannerMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(EdgeMeshColors.HudGlassSurface)
            .border(1.dp, EdgeMeshColors.HairlineBorder, RoundedCornerShape(8.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        ScannerMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            val accent = if (mode == ScannerMode.LIVE) {
                EdgeMeshColors.ElectricEmerald
            } else {
                EdgeMeshColors.CoolCyan
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (selected) accent.copy(alpha = 0.22f) else Color.Transparent)
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = mode.label,
                    style = EdgeMeshMonoStyles.HudReadout.copy(
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    ),
                    color = if (selected) accent else EdgeMeshColors.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun HudSeparator() {
    Text(
        text = "|",
        style = EdgeMeshMonoStyles.HudReadout,
        color = EdgeMeshColors.HairlineBorder,
    )
}

@Composable
private fun CaptureBannerCard(
    banner: CaptureBanner,
    onDismiss: () -> Unit,
) {
    val accent = when (banner.decision) {
        RoutingDecision.LOCAL_RESOLVED -> EdgeMeshColors.ElectricEmerald
        RoutingDecision.CLOUD_ESCALATED -> EdgeMeshColors.PrecisionAmber
        RoutingDecision.DISCARDED -> EdgeMeshColors.TextSecondary
    }

    Surface(
        onClick = onDismiss,
        shape = RoundedCornerShape(10.dp),
        color = EdgeMeshColors.HudGlassSurface,
        border = BorderStroke(1.dp, accent),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = banner.title,
                style = EdgeMeshMonoStyles.HudReadout,
                color = accent,
            )
            Text(
                text = banner.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextPrimary,
            )
            Text(
                text = "UUIDv7: ${banner.idempotencyKey}",
                style = EdgeMeshMonoStyles.HashOrKey,
                color = EdgeMeshColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ScannerControlDock(
    state: ScannerUiState,
    onSelectPack: (DomainPack) -> Unit,
    onSelectScenario: (SimulatedScenario) -> Unit,
    onCycleThermal: () -> Unit,
    onToggleOffline: () -> Unit,
    onToggleForceEscalate: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = EdgeMeshColors.HudGlassSurface,
        border = BorderStroke(1.dp, EdgeMeshColors.HairlineBorder),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Domain Pack selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                DomainPack.entries.forEach { pack ->
                    val selected = pack == state.activePack
                    DockChip(
                        label = pack.displayName,
                        selected = selected,
                        accentColor = EdgeMeshColors.ElectricEmerald,
                        onClick = { onSelectPack(pack) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (state.mode == ScannerMode.SIM) {
                // Simulated scenario + Thermal cycle pills
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SimulatedScenario.entries.forEach { scenario ->
                        DockChip(
                            label = scenario.shortLabel,
                            selected = scenario == state.scenario,
                            accentColor = EdgeMeshColors.CoolCyan,
                            onClick = { onSelectScenario(scenario) },
                        )
                    }

                    val thermalColor = when (state.thermalState) {
                        ThermalState.NOMINAL -> EdgeMeshColors.ElectricEmerald
                        ThermalState.MODERATE -> EdgeMeshColors.CoolCyan
                        ThermalState.SEVERE -> EdgeMeshColors.PrecisionAmber
                        ThermalState.CRITICAL -> EdgeMeshColors.SignalCrimson
                    }
                    DockChip(
                        label = "Thermal: ${state.thermalState.name}",
                        selected = true,
                        accentColor = thermalColor,
                        onClick = onCycleThermal,
                    )
                }
            } else {
                // Live LiteRT + System Telemetry readout strip
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(EdgeMeshColors.GraphiteSurface)
                        .border(1.dp, EdgeMeshColors.HairlineBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    val modelStatus = if (state.isLiveModelReady) {
                        "LITERT INT8 (${state.activeDelegate.name})"
                    } else {
                        "LOADING LITERT..."
                    }
                    Text(
                        text = "$modelStatus • CAP ${state.throttlePolicy.targetAnalyzerFps} FPS • MEM ${state.telemetry.memoryUsageMb}MB • BAT ${state.telemetry.batteryPercent}%",
                        style = EdgeMeshMonoStyles.HudReadout,
                        color = if (state.isLiveModelReady) EdgeMeshColors.CoolCyan else EdgeMeshColors.PrecisionAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Force Escalate + Offline + Tactile CAPTURE Shutter
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DockChip(
                    label = if (state.forceEscalate) "Force Escalate: ON" else "Force Escalate",
                    selected = state.forceEscalate,
                    accentColor = EdgeMeshColors.PrecisionAmber,
                    onClick = onToggleForceEscalate,
                    modifier = Modifier.weight(1f),
                )

                DockChip(
                    label = if (state.isOfflineMode) "Offline: ON" else "Offline",
                    selected = state.isOfflineMode,
                    accentColor = EdgeMeshColors.PrecisionAmber,
                    onClick = onToggleOffline,
                )

                val captureAccent = if (state.routingResult.decision == RoutingDecision.CLOUD_ESCALATED) {
                    EdgeMeshColors.PrecisionAmber
                } else {
                    EdgeMeshColors.ElectricEmerald
                }

                Button(
                    onClick = onCapture,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = captureAccent,
                        contentColor = Color(0xFF06130E),
                    ),
                    modifier = Modifier.height(42.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF06130E)),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "CAPTURE",
                        style = EdgeMeshMonoStyles.HudReadout.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}

@Composable
private fun DockChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) accentColor.copy(alpha = 0.16f) else EdgeMeshColors.GraphiteSurface
    val border = if (selected) accentColor.copy(alpha = 0.7f) else EdgeMeshColors.HairlineBorder
    val textColor = if (selected) accentColor else EdgeMeshColors.TextSecondary

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = EdgeMeshMonoStyles.HudReadout,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
