package com.edgemesh.app.feature.scanner

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.layout.ContentScale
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
import com.edgemesh.app.core.platform.rememberPhotoPicker
import com.edgemesh.app.domain.model.DomainPack
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.ThermalState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(
    viewModel: ScannerViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()
    val visionEngine = viewModel.visionEngine
    val launchPhotoPicker = rememberPhotoPicker(onPhotoSelected = viewModel::inspectPhoto)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EdgeMeshColors.ObsidianBg),
    ) {
        val inspectedBitmap = state.inspectedPhotoBitmap
        if (inspectedBitmap != null) {
            Image(
                bitmap = inspectedBitmap,
                contentDescription = "Inspected gallery photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (state.mode == ScannerMode.LIVE && visionEngine != null) {
            CameraPreviewSurface(
                visionEngine = visionEngine,
                targetFps = state.throttlePolicy.targetAnalyzerFps,
                useFrontCamera = state.useFrontCamera,
                torchEnabled = state.torchEnabled,
                onTorchAvailabilityChanged = viewModel::onTorchAvailabilityChanged,
                onFrontCameraAvailabilityChanged = viewModel::onFrontCameraAvailabilityChanged,
                onFrameAnalyzed = viewModel::onLiveFrameAnalyzed,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Aspect-ratio-accurate detections + ROI crop + framing reticles overlay
        ViewfinderCanvasOverlay(
            state = state,
            showGridBackground = !state.isInspectingPhoto && (state.mode == ScannerMode.SIM || visionEngine == null),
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
                onOpenLab = viewModel::openLabSheet,
                onExitPhoto = viewModel::exitPhotoInspect,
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

        // Clean bottom glass field-control dock
        ScannerControlDock(
            state = state,
            canInspectPhoto = visionEngine != null,
            onSelectPack = viewModel::selectDomainPack,
            onToggleTorch = viewModel::toggleTorch,
            onFlipLens = viewModel::toggleCameraLens,
            onInspectPhoto = launchPhotoPicker,
            onCapture = viewModel::captureInspection,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
        )
    }

    if (state.isLabSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = viewModel::closeLabSheet,
            containerColor = EdgeMeshColors.GraphiteSurface,
            contentColor = EdgeMeshColors.TextPrimary,
        ) {
            LabControlsSheetContent(
                state = state,
                liveSupported = visionEngine != null,
                onSelectMode = viewModel::setScannerMode,
                onSelectScenario = viewModel::selectScenario,
                onCycleThermal = viewModel::cycleThermalState,
                onToggleOffline = viewModel::toggleOfflineMode,
                onToggleForceEscalate = viewModel::toggleForceEscalate,
                onClose = viewModel::closeLabSheet,
            )
        }
    }
}

@Composable
private fun ViewfinderCanvasOverlay(
    state: ScannerUiState,
    showGridBackground: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    fun projectRect(
        normLeft: Float,
        normTop: Float,
        normRight: Float,
        normBottom: Float,
        canvasW: Float,
        canvasH: Float,
    ): ProjectedRect = when {
        state.isInspectingPhoto -> CoordinateMapper.projectContentFit(
            normLeft = normLeft,
            normTop = normTop,
            normRight = normRight,
            normBottom = normBottom,
            sourceWidth = state.frameWidth,
            sourceHeight = state.frameHeight,
            canvasWidth = canvasW,
            canvasHeight = canvasH,
        )
        state.mode == ScannerMode.LIVE && state.frameWidth > 0 && state.frameHeight > 0 ->
            CoordinateMapper.projectFillCenter(
                normLeft = normLeft,
                normTop = normTop,
                normRight = normRight,
                normBottom = normBottom,
                sourceWidth = state.frameWidth,
                sourceHeight = state.frameHeight,
                canvasWidth = canvasW,
                canvasHeight = canvasH,
            )
        else -> ProjectedRect(
            leftPx = normLeft * canvasW,
            topPx = normTop * canvasH,
            rightPx = normRight * canvasW,
            bottomPx = normBottom * canvasH,
        )
    }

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
            val bottomY = h * 0.68f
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

            // Detection boxes (projected cleanly for FILL_CENTER or ContentScale.Fit)
            state.detections.forEach { box ->
                val color = when {
                    box.confidence >= 0.75f -> EdgeMeshColors.ElectricEmerald
                    box.confidence >= 0.35f -> EdgeMeshColors.PrecisionAmber
                    else -> EdgeMeshColors.TextMuted
                }
                val projected = projectRect(box.left, box.top, box.right, box.bottom, w, h)
                drawRect(
                    color = color.copy(alpha = if (box.confidence >= 0.35f) 0.11f else 0.05f),
                    topLeft = Offset(projected.leftPx, projected.topPx),
                    size = Size(projected.widthPx, projected.heightPx),
                )
                drawRect(
                    color = color,
                    topLeft = Offset(projected.leftPx, projected.topPx),
                    size = Size(projected.widthPx, projected.heightPx),
                    style = Stroke(width = if (box.confidence >= 0.35f) 2.dp.toPx() else 1.dp.toPx()),
                )
            }

            // Padded ROI Crop Box when CLOUD_ESCALATED
            val crop = state.routingResult.targetCropRegion
            if (state.routingResult.decision == RoutingDecision.CLOUD_ESCALATED && crop != null) {
                val projectedCrop = projectRect(crop.left, crop.top, crop.right, crop.bottom, w, h)
                drawRect(
                    color = EdgeMeshColors.PrecisionAmber,
                    topLeft = Offset(projectedCrop.leftPx, projectedCrop.topPx),
                    size = Size(projectedCrop.widthPx, projectedCrop.heightPx),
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
            val projected = projectRect(box.left, box.top, box.right, box.bottom, widthPx, heightPx)
            val xPx = projected.leftPx.roundToInt().coerceIn(8, (widthPx - 140f).roundToInt().coerceAtLeast(8))
            val yPx = (projected.topPx - with(density) { 22.dp.toPx() }).roundToInt()
                .coerceIn(8, (heightPx - 80f).roundToInt().coerceAtLeast(8))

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
            val projectedCrop = projectRect(crop.left, crop.top, crop.right, crop.bottom, widthPx, heightPx)
            val cropXPx = projectedCrop.leftPx.roundToInt().coerceAtLeast(8)
            val cropYPx = (projectedCrop.bottomPx + with(density) { 4.dp.toPx() }).roundToInt()
                .coerceIn(8, (heightPx * 0.72f).roundToInt())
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
    onOpenLab: () -> Unit,
    onExitPhoto: () -> Unit,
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
                    text = if (state.isInspectingPhoto) "PHOTO" else "${formatFixed(state.telemetry.fps, 0)} FPS",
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

        // Live routing preview strip + Photo Exit / LAB pill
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (state.isInspectingPhoto) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(EdgeMeshColors.SignalCrimson.copy(alpha = 0.20f))
                            .border(1.dp, EdgeMeshColors.SignalCrimson.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                            .clickable(onClick = onExitPhoto)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "EXIT PHOTO",
                            style = EdgeMeshMonoStyles.HudReadout,
                            color = EdgeMeshColors.SignalCrimson,
                        )
                    }
                }

                val labActive = state.mode == ScannerMode.SIM || state.forceEscalate || state.isOfflineMode
                val labColor = if (labActive) EdgeMeshColors.PrecisionAmber else EdgeMeshColors.CoolCyan
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(EdgeMeshColors.HudGlassSurface)
                        .border(1.dp, labColor.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenLab)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (state.mode == ScannerMode.SIM) "LAB (SIM)" else "LAB",
                        style = EdgeMeshMonoStyles.HudReadout.copy(fontWeight = FontWeight.Bold),
                        color = labColor,
                    )
                }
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
    canInspectPhoto: Boolean,
    onSelectPack: (DomainPack) -> Unit,
    onToggleTorch: () -> Unit,
    onFlipLens: () -> Unit,
    onInspectPhoto: () -> Unit,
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

            // Clean Field Action Row: Torch + Flip Lens + Inspect Photo + CAPTURE
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val torchAvailable = !state.isInspectingPhoto &&
                    state.mode == ScannerMode.LIVE &&
                    !state.useFrontCamera &&
                    state.hasFlashUnit
                DockChip(
                    label = if (state.torchEnabled) "Torch ON" else "Torch",
                    selected = state.torchEnabled,
                    enabled = torchAvailable,
                    accentColor = EdgeMeshColors.PrecisionAmber,
                    onClick = onToggleTorch,
                )

                val flipAvailable = !state.isInspectingPhoto &&
                    state.mode == ScannerMode.LIVE &&
                    state.hasFrontCamera
                DockChip(
                    label = if (state.useFrontCamera) "Front" else "Rear",
                    selected = state.useFrontCamera,
                    enabled = flipAvailable,
                    accentColor = EdgeMeshColors.CoolCyan,
                    onClick = onFlipLens,
                )

                DockChip(
                    label = if (state.isAnalyzingPhoto) "Loading..." else "Photo",
                    selected = state.isInspectingPhoto,
                    enabled = canInspectPhoto && !state.isAnalyzingPhoto,
                    accentColor = EdgeMeshColors.CoolCyan,
                    onClick = onInspectPhoto,
                    modifier = Modifier.weight(1f),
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
private fun LabControlsSheetContent(
    state: ScannerUiState,
    liveSupported: Boolean,
    onSelectMode: (ScannerMode) -> Unit,
    onSelectScenario: (SimulatedScenario) -> Unit,
    onCycleThermal: () -> Unit,
    onToggleOffline: () -> Unit,
    onToggleForceEscalate: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Simulation & Field Lab",
                style = MaterialTheme.typography.titleMedium,
                color = EdgeMeshColors.TextPrimary,
            )
            StatusBadge(
                label = "${state.activePack.displayName.uppercase()} ${state.activeModelVersion}",
                color = EdgeMeshColors.CoolCyan,
            )
        }

        if (liveSupported) {
            Text(
                text = "INPUT SOURCE",
                style = MaterialTheme.typography.labelSmall,
                color = EdgeMeshColors.TextSecondary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScannerMode.entries.forEach { mode ->
                    DockChip(
                        label = if (mode == ScannerMode.LIVE) "LIVE CAMERA" else "SIMULATOR",
                        selected = mode == state.mode,
                        accentColor = if (mode == ScannerMode.LIVE) {
                            EdgeMeshColors.ElectricEmerald
                        } else {
                            EdgeMeshColors.CoolCyan
                        },
                        onClick = { onSelectMode(mode) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (state.mode == ScannerMode.SIM) {
            Text(
                text = "SIMULATED SCENARIO",
                style = MaterialTheme.typography.labelSmall,
                color = EdgeMeshColors.TextSecondary,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SimulatedScenario.entries.forEach { scenario ->
                    DockChip(
                        label = scenario.shortLabel,
                        selected = scenario == state.scenario,
                        accentColor = EdgeMeshColors.CoolCyan,
                        onClick = { onSelectScenario(scenario) },
                    )
                }
            }

            val thermalColor = when (state.thermalState) {
                ThermalState.NOMINAL -> EdgeMeshColors.ElectricEmerald
                ThermalState.MODERATE -> EdgeMeshColors.CoolCyan
                ThermalState.SEVERE -> EdgeMeshColors.PrecisionAmber
                ThermalState.CRITICAL -> EdgeMeshColors.SignalCrimson
            }
            DockChip(
                label = "Cycle Thermal State: ${state.thermalState.name} (${state.throttlePolicy.targetAnalyzerFps} FPS)",
                selected = true,
                accentColor = thermalColor,
                onClick = onCycleThermal,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HorizontalDivider(color = EdgeMeshColors.HairlineBorder)

        Text(
            text = "ROUTING & NETWORK OVERRIDES",
            style = MaterialTheme.typography.labelSmall,
            color = EdgeMeshColors.TextSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DockChip(
                label = if (state.forceEscalate) "Force Escalate: ON" else "Force Escalate: OFF",
                selected = state.forceEscalate,
                accentColor = EdgeMeshColors.PrecisionAmber,
                onClick = onToggleForceEscalate,
                modifier = Modifier.weight(1f),
            )
            DockChip(
                label = if (state.isOfflineMode) "Offline Mode: ON" else "Offline Mode: OFF",
                selected = state.isOfflineMode,
                accentColor = EdgeMeshColors.PrecisionAmber,
                onClick = onToggleOffline,
                modifier = Modifier.weight(1f),
            )
        }

        Button(
            onClick = onClose,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = EdgeMeshColors.ElectricEmerald,
                contentColor = Color(0xFF06130E),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
        ) {
            Text(
                text = "DONE",
                style = EdgeMeshMonoStyles.HudReadout.copy(fontWeight = FontWeight.Bold),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun DockChip(
    label: String,
    selected: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val bg = when {
        !enabled -> EdgeMeshColors.GraphiteSurface.copy(alpha = 0.45f)
        selected -> accentColor.copy(alpha = 0.16f)
        else -> EdgeMeshColors.GraphiteSurface
    }
    val border = when {
        !enabled -> EdgeMeshColors.HairlineBorder.copy(alpha = 0.45f)
        selected -> accentColor.copy(alpha = 0.7f)
        else -> EdgeMeshColors.HairlineBorder
    }
    val textColor = when {
        !enabled -> EdgeMeshColors.TextMuted.copy(alpha = 0.55f)
        selected -> accentColor
        else -> EdgeMeshColors.TextSecondary
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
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
