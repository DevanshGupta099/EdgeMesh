package com.edgemesh.app.feature.scanner

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.designsystem.FlipLensIcon
import com.edgemesh.app.core.designsystem.HudGlassPill
import com.edgemesh.app.core.designsystem.InlineStatusDot
import com.edgemesh.app.core.designsystem.LabSlidersIcon
import com.edgemesh.app.core.designsystem.PhotoGalleryIcon
import com.edgemesh.app.core.designsystem.StudioSegmentedControl
import com.edgemesh.app.core.designsystem.TorchIcon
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
            .background(EdgeMeshColors.PureCanvas),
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

        // Aspect-ratio-accurate architectural corner-bracket overlay
        ViewfinderCanvasOverlay(
            state = state,
            showSubtleGuide = !state.isInspectingPhoto && (state.mode == ScannerMode.SIM || visionEngine == null),
            modifier = Modifier.fillMaxSize(),
        )

        // Top minimal frosted telemetry bar + Lab trigger + Dynamic-Island capture toast
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TopStudioHudRow(
                state = state,
                onOpenLab = viewModel::openLabSheet,
                onExitPhoto = viewModel::exitPhotoInspect,
            )

            if (state.throttlePolicy.emitThrottleWarning) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = EdgeMeshColors.FrostedHud,
                    border = BorderStroke(0.5.dp, EdgeMeshColors.StatusCritical.copy(alpha = 0.6f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(EdgeMeshColors.StatusCritical),
                        )
                        Text(
                            text = "Thermal critical · CPU ${state.throttlePolicy.targetAnalyzerFps} fps",
                            style = EdgeMeshMonoStyles.HudReadout,
                            color = EdgeMeshColors.StatusCritical,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = state.captureBanner != null,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                state.captureBanner?.let { banner ->
                    DynamicIslandCaptureToast(
                        banner = banner,
                        onDismiss = viewModel::dismissBanner,
                    )
                }
            }
        }

        // Pro camera bottom dock over smooth dark gradient scrim
        ProCameraBottomDock(
            state = state,
            canInspectPhoto = visionEngine != null,
            onSelectPack = viewModel::selectDomainPack,
            onToggleTorch = viewModel::toggleTorch,
            onFlipLens = viewModel::toggleCameraLens,
            onInspectPhoto = launchPhotoPicker,
            onCapture = viewModel::captureInspection,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        )
    }

    if (state.isLabSheetOpen) {
        ModalBottomSheet(
            onDismissRequest = viewModel::closeLabSheet,
            containerColor = EdgeMeshColors.RecessedSurface,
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
    showSubtleGuide: Boolean,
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

            if (showSubtleGuide) {
                val guideColor = Color(0xFF121215)
                val cols = 4
                val rows = 6
                for (i in 1 until cols) {
                    val x = w * i / cols
                    drawLine(guideColor, Offset(x, 0f), Offset(x, h), strokeWidth = 0.75.dp.toPx())
                }
                for (j in 1 until rows) {
                    val y = h * j / rows
                    drawLine(guideColor, Offset(0f, y), Offset(w, y), strokeWidth = 0.75.dp.toPx())
                }
            }

            // Minimal center crosshair reticle
            val cx = w / 2f
            val cy = h * 0.44f
            val arm = 10.dp.toPx()
            val crosshairColor = EdgeMeshColors.StudioWhite.copy(alpha = 0.22f)
            drawLine(crosshairColor, Offset(cx - arm, cy), Offset(cx + arm, cy), strokeWidth = 1.dp.toPx())
            drawLine(crosshairColor, Offset(cx, cy - arm), Offset(cx, cy + arm), strokeWidth = 1.dp.toPx())

            // Architectural corner-bracket reticles for detections
            state.detections.forEach { box ->
                val color = when {
                    box.confidence >= 0.75f -> EdgeMeshColors.StudioWhite
                    box.confidence >= 0.35f -> EdgeMeshColors.StatusAmber
                    else -> EdgeMeshColors.TextSecondary.copy(alpha = 0.45f)
                }
                val projected = projectRect(box.left, box.top, box.right, box.bottom, w, h)
                val boxW = projected.widthPx
                val boxH = projected.heightPx
                if (boxW > 4f && boxH > 4f) {
                    drawRect(
                        color = color.copy(alpha = 0.04f),
                        topLeft = Offset(projected.leftPx, projected.topPx),
                        size = Size(boxW, boxH),
                    )
                    val bracketLen = minOf(16.dp.toPx(), boxW * 0.28f, boxH * 0.28f)
                    val strokePx = if (box.confidence >= 0.35f) 1.5.dp.toPx() else 1.dp.toPx()
                    val l = projected.leftPx
                    val t = projected.topPx
                    val r = projected.rightPx
                    val b = projected.bottomPx

                    // Top-left L
                    drawLine(color, Offset(l, t), Offset(l + bracketLen, t), strokePx, StrokeCap.Round)
                    drawLine(color, Offset(l, t), Offset(l, t + bracketLen), strokePx, StrokeCap.Round)
                    // Top-right L
                    drawLine(color, Offset(r - bracketLen, t), Offset(r, t), strokePx, StrokeCap.Round)
                    drawLine(color, Offset(r, t), Offset(r, t + bracketLen), strokePx, StrokeCap.Round)
                    // Bottom-left L
                    drawLine(color, Offset(l, b - bracketLen), Offset(l, b), strokePx, StrokeCap.Round)
                    drawLine(color, Offset(l, b), Offset(l + bracketLen, b), strokePx, StrokeCap.Round)
                    // Bottom-right L
                    drawLine(color, Offset(r - bracketLen, b), Offset(r, b), strokePx, StrokeCap.Round)
                    drawLine(color, Offset(r, b - bracketLen), Offset(r, b), strokePx, StrokeCap.Round)
                }
            }

            // Thin dashed amber ROI crop frame when CLOUD_ESCALATED
            val crop = state.routingResult.targetCropRegion
            if (state.routingResult.decision == RoutingDecision.CLOUD_ESCALATED && crop != null) {
                val projectedCrop = projectRect(crop.left, crop.top, crop.right, crop.bottom, w, h)
                drawRect(
                    color = EdgeMeshColors.StatusAmber.copy(alpha = 0.85f),
                    topLeft = Offset(projectedCrop.leftPx, projectedCrop.topPx),
                    size = Size(projectedCrop.widthPx, projectedCrop.heightPx),
                    style = Stroke(
                        width = 1.25.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f),
                    ),
                )
            }
        }

        // Minimal frosted detection label tags flush at top-left
        state.detections.forEach { box ->
            val tagTextColor = when {
                box.confidence >= 0.75f -> EdgeMeshColors.StudioWhite
                box.confidence >= 0.35f -> EdgeMeshColors.StatusAmber
                else -> EdgeMeshColors.TextSecondary
            }
            val projected = projectRect(box.left, box.top, box.right, box.bottom, widthPx, heightPx)
            val xPx = projected.leftPx.roundToInt().coerceIn(8, (widthPx - 160f).roundToInt().coerceAtLeast(8))
            val yPx = (projected.topPx - with(density) { 21.dp.toPx() }).roundToInt()
                .coerceIn(8, (heightPx - 80f).roundToInt().coerceAtLeast(8))
            val pct = (box.confidence * 100f).roundToInt().coerceIn(0, 100)

            Box(
                modifier = Modifier
                    .offset { IntOffset(xPx, yPx) }
                    .clip(RoundedCornerShape(5.dp))
                    .background(EdgeMeshColors.FrostedHud)
                    .border(0.5.dp, EdgeMeshColors.FrostedHudBorder, RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "${box.label} · $pct%",
                    style = EdgeMeshMonoStyles.MicroMono,
                    color = tagTextColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TopStudioHudRow(
    state: ScannerUiState,
    onOpenLab: () -> Unit,
    onExitPhoto: () -> Unit,
) {
    val statusDotColor = when {
        state.thermalState == ThermalState.CRITICAL -> EdgeMeshColors.StatusCritical
        state.isOfflineMode || state.thermalState == ThermalState.SEVERE -> EdgeMeshColors.StatusAmber
        else -> EdgeMeshColors.StatusHealthy
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        HudGlassPill(
            modifier = Modifier.weight(1f, fill = false),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(statusDotColor),
            )
            val fpsPart = if (state.isInspectingPhoto) {
                "Photo"
            } else {
                "${formatFixed(state.telemetry.fps, 0)} fps"
            }
            Text(
                text = "${formatFixed(state.telemetry.inferenceLatencyMs, 1)} ms · ${state.activeDelegate.name} · $fpsPart",
                style = EdgeMeshMonoStyles.HudReadout,
                color = EdgeMeshColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.isInspectingPhoto) {
                Surface(
                    onClick = onExitPhoto,
                    shape = RoundedCornerShape(999.dp),
                    color = EdgeMeshColors.StudioWhite,
                    contentColor = EdgeMeshColors.PureCanvas,
                ) {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            val labHighlighted = state.mode == ScannerMode.SIM || state.forceEscalate || state.isOfflineMode
            Surface(
                onClick = onOpenLab,
                shape = CircleShape,
                color = EdgeMeshColors.FrostedHud,
                border = BorderStroke(
                    0.5.dp,
                    if (labHighlighted) EdgeMeshColors.StatusAmber.copy(alpha = 0.7f) else EdgeMeshColors.FrostedHudBorder,
                ),
                modifier = Modifier
                    .size(38.dp)
                    .semantics { contentDescription = "Lab controls" },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    LabSlidersIcon(
                        tint = if (labHighlighted) EdgeMeshColors.StatusAmber else EdgeMeshColors.StudioWhite,
                    )
                }
            }
        }
    }
}

@Composable
private fun DynamicIslandCaptureToast(
    banner: CaptureBanner,
    onDismiss: () -> Unit,
) {
    val dotColor = when (banner.decision) {
        RoutingDecision.LOCAL_RESOLVED -> EdgeMeshColors.StatusHealthy
        RoutingDecision.CLOUD_ESCALATED -> EdgeMeshColors.StatusAmber
        RoutingDecision.DISCARDED -> EdgeMeshColors.TextMuted
    }
    val compactMessage = when (banner.decision) {
        RoutingDecision.LOCAL_RESOLVED -> "Resolved locally · ₹0"
        RoutingDecision.CLOUD_ESCALATED -> banner.title.ifBlank { "Queued · WebP ROI" }
        RoutingDecision.DISCARDED -> "Below threshold · Discarded"
    }

    Surface(
        onClick = onDismiss,
        shape = RoundedCornerShape(999.dp),
        color = EdgeMeshColors.FrostedHud,
        border = BorderStroke(0.5.dp, EdgeMeshColors.FrostedHudBorder),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = compactMessage,
                style = MaterialTheme.typography.labelMedium,
                color = EdgeMeshColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ProCameraBottomDock(
    state: ScannerUiState,
    canInspectPhoto: Boolean,
    onSelectPack: (DomainPack) -> Unit,
    onToggleTorch: () -> Unit,
    onFlipLens: () -> Unit,
    onInspectPhoto: () -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gradientScrim = Brush.verticalGradient(
        colors = listOf(
            Color.Transparent,
            EdgeMeshColors.PureCanvas.copy(alpha = 0.72f),
            EdgeMeshColors.PureCanvas,
        ),
    )

    Column(
        modifier = modifier
            .background(gradientScrim)
            .padding(top = 24.dp, bottom = 14.dp, start = 18.dp, end = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Horizontal text-only Domain Pack selector strip
        Row(
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DomainPack.entries.forEach { pack ->
                val selected = pack == state.activePack
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelectPack(pack) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = pack.displayName,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) EdgeMeshColors.StudioWhite else EdgeMeshColors.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(if (selected) EdgeMeshColors.StudioWhite else Color.Transparent),
                    )
                }
            }
        }

        // Authentic 3-column camera bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left: Photo Gallery + Torch frosted circles
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularFrostedControl(
                    enabled = canInspectPhoto && !state.isAnalyzingPhoto,
                    active = state.isInspectingPhoto,
                    contentDesc = "Inspect gallery photo",
                    onClick = onInspectPhoto,
                ) { tint ->
                    PhotoGalleryIcon(tint = tint)
                }

                val torchAvailable = !state.isInspectingPhoto &&
                    state.mode == ScannerMode.LIVE &&
                    !state.useFrontCamera &&
                    state.hasFlashUnit
                CircularFrostedControl(
                    enabled = torchAvailable,
                    active = state.torchEnabled,
                    activeTint = EdgeMeshColors.StatusAmber,
                    contentDesc = "Toggle torch",
                    onClick = onToggleTorch,
                ) { tint ->
                    TorchIcon(tint = tint, active = state.torchEnabled)
                }
            }

            // Center: Hardware Shutter Button
            HardwareShutterButton(
                isEscalateBand = state.routingResult.decision == RoutingDecision.CLOUD_ESCALATED,
                onClick = onCapture,
            )

            // Right: Flip Lens + compact live routing status
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val (routingLabel, routingDot) = when (state.routingResult.decision) {
                    RoutingDecision.LOCAL_RESOLVED -> {
                        val pct = (state.routingResult.topConfidence * 100f).roundToInt()
                        "Local $pct%" to EdgeMeshColors.StatusHealthy
                    }
                    RoutingDecision.CLOUD_ESCALATED -> {
                        val pct = (state.routingResult.topConfidence * 100f).roundToInt()
                        "Escalate $pct%" to EdgeMeshColors.StatusAmber
                    }
                    RoutingDecision.DISCARDED -> "Idle" to EdgeMeshColors.TextMuted
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(end = 10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(routingDot),
                    )
                    Text(
                        text = routingLabel,
                        style = EdgeMeshMonoStyles.MicroMono,
                        color = EdgeMeshColors.TextSecondary,
                        maxLines = 1,
                    )
                }

                val flipAvailable = !state.isInspectingPhoto &&
                    state.mode == ScannerMode.LIVE &&
                    state.hasFrontCamera
                CircularFrostedControl(
                    enabled = flipAvailable,
                    active = state.useFrontCamera,
                    contentDesc = "Flip camera lens",
                    onClick = onFlipLens,
                ) { tint ->
                    FlipLensIcon(tint = tint)
                }
            }
        }
    }
}

@Composable
private fun CircularFrostedControl(
    enabled: Boolean,
    active: Boolean,
    contentDesc: String,
    onClick: () -> Unit,
    activeTint: Color = EdgeMeshColors.StudioWhite,
    icon: @Composable (Color) -> Unit,
) {
    val bgColor = when {
        !enabled -> EdgeMeshColors.FrostedHud.copy(alpha = 0.45f)
        active -> EdgeMeshColors.ElevatedControl
        else -> EdgeMeshColors.FrostedHud
    }
    val tint = when {
        !enabled -> EdgeMeshColors.TextMuted.copy(alpha = 0.45f)
        active -> activeTint
        else -> EdgeMeshColors.StudioWhite
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(0.5.dp, EdgeMeshColors.FrostedHudBorder),
        modifier = Modifier
            .size(44.dp)
            .semantics { contentDescription = contentDesc },
    ) {
        Box(contentAlignment = Alignment.Center) {
            icon(tint)
        }
    }
}

@Composable
private fun HardwareShutterButton(
    isEscalateBand: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "shutterScale",
    )

    val ringColor = if (isEscalateBand) EdgeMeshColors.StatusAmber else EdgeMeshColors.StudioWhite

    Box(
        modifier = Modifier
            .size(70.dp)
            .scale(scale)
            .clip(CircleShape)
            .border(2.5.dp, ringColor, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = "Capture inspection" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(EdgeMeshColors.StudioWhite),
        )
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
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Simulation & Field Lab",
                style = MaterialTheme.typography.titleLarge,
                color = EdgeMeshColors.TextPrimary,
            )
            InlineStatusDot(
                label = "${state.activePack.displayName} ${state.activeModelVersion}",
                color = EdgeMeshColors.StatusHealthy,
            )
        }

        if (liveSupported) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Input source",
                    style = MaterialTheme.typography.labelMedium,
                    color = EdgeMeshColors.TextSecondary,
                )
                StudioSegmentedControl(
                    options = listOf("Live Camera", "Simulator"),
                    selectedIndex = if (state.mode == ScannerMode.LIVE) 0 else 1,
                    onSelect = { idx ->
                        onSelectMode(if (idx == 0) ScannerMode.LIVE else ScannerMode.SIM)
                    },
                )
            }
        }

        if (state.mode == ScannerMode.SIM) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Simulated scenario",
                    style = MaterialTheme.typography.labelMedium,
                    color = EdgeMeshColors.TextSecondary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SimulatedScenario.entries.forEach { scenario ->
                        val selected = scenario == state.scenario
                        Surface(
                            onClick = { onSelectScenario(scenario) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) EdgeMeshColors.StudioWhite else EdgeMeshColors.CardSurface,
                            border = BorderStroke(0.75.dp, EdgeMeshColors.HairlineStroke),
                        ) {
                            Text(
                                text = scenario.shortLabel,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = if (selected) EdgeMeshColors.PureCanvas else EdgeMeshColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
            }

            val thermalColor = when (state.thermalState) {
                ThermalState.NOMINAL -> EdgeMeshColors.StatusHealthy
                ThermalState.MODERATE -> EdgeMeshColors.TextSecondary
                ThermalState.SEVERE -> EdgeMeshColors.StatusAmber
                ThermalState.CRITICAL -> EdgeMeshColors.StatusCritical
            }
            Surface(
                onClick = onCycleThermal,
                shape = RoundedCornerShape(12.dp),
                color = EdgeMeshColors.CardSurface,
                border = BorderStroke(0.75.dp, EdgeMeshColors.HairlineStroke),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InlineStatusDot(
                        label = "Thermal state: ${state.thermalState.name.lowercase().replaceFirstChar { it.uppercase() }}",
                        color = thermalColor,
                        textColor = EdgeMeshColors.TextPrimary,
                    )
                    Text(
                        text = "${state.throttlePolicy.targetAnalyzerFps} fps",
                        style = EdgeMeshMonoStyles.HudReadout,
                        color = EdgeMeshColors.TextSecondary,
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = EdgeMeshColors.InnerDivider)

        // Clean grouped Switch rows for routing & network overrides
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = EdgeMeshColors.CardSurface,
            border = BorderStroke(0.75.dp, EdgeMeshColors.HairlineStroke),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                LabSwitchRow(
                    title = "Force escalate",
                    subtitle = "Route next capture to cloud VLM review",
                    checked = state.forceEscalate,
                    onCheckedChange = { onToggleForceEscalate() },
                )
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = EdgeMeshColors.InnerDivider,
                    modifier = Modifier.padding(horizontal = 14.dp),
                )
                LabSwitchRow(
                    title = "Offline mode",
                    subtitle = "Hold outbox sync queue until network returns",
                    checked = state.isOfflineMode,
                    onCheckedChange = { onToggleOffline() },
                )
            }
        }

        Button(
            onClick = onClose,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = EdgeMeshColors.StudioWhite,
                contentColor = EdgeMeshColors.PureCanvas,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(
                text = "Done",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
private fun LabSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = EdgeMeshColors.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextMuted,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = EdgeMeshColors.PureCanvas,
                checkedTrackColor = EdgeMeshColors.StudioWhite,
                uncheckedThumbColor = EdgeMeshColors.TextSecondary,
                uncheckedTrackColor = EdgeMeshColors.ElevatedControl,
                uncheckedBorderColor = EdgeMeshColors.HairlineStroke,
            ),
        )
    }
}
