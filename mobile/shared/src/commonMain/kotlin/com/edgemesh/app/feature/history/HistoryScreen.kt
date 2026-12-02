package com.edgemesh.app.feature.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.designsystem.InlineStatusDot
import com.edgemesh.app.core.designsystem.PhotoGalleryIcon
import com.edgemesh.app.core.designsystem.ScannerNavIcon
import com.edgemesh.app.core.designsystem.StudioSurfaceCard
import com.edgemesh.app.core.designsystem.TrashIcon
import com.edgemesh.app.core.designsystem.formatFileSizeKb
import com.edgemesh.app.core.designsystem.formatFixed
import com.edgemesh.app.core.designsystem.formatUtcHhMm
import com.edgemesh.app.core.designsystem.formatUtcTimestamp
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(EdgeMeshColors.PureCanvas)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Large editorial header + compact action pills
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Inspections",
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = EdgeMeshColors.TextPrimary,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.failedCount > 0 && !state.isSyncing) {
                    Surface(
                        onClick = { viewModel.retryFailed() },
                        shape = RoundedCornerShape(999.dp),
                        color = EdgeMeshColors.StatusCritical.copy(alpha = 0.14f),
                        border = BorderStroke(0.75.dp, EdgeMeshColors.StatusCritical.copy(alpha = 0.6f)),
                    ) {
                        Text(
                            text = "Retry (${state.failedCount})",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = EdgeMeshColors.StatusCritical,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        )
                    }
                }

                val pendingTotal = maxOf(state.summary.pendingCount, state.pendingOutboxCount)
                if (pendingTotal > 0 || state.isSyncing) {
                    Surface(
                        onClick = { if (!state.isSyncing) viewModel.syncNow() },
                        shape = RoundedCornerShape(999.dp),
                        color = if (state.isSyncing) EdgeMeshColors.ElevatedControl else EdgeMeshColors.StudioWhite,
                    ) {
                        Text(
                            text = if (state.isSyncing) "Syncing…" else "Sync ($pendingTotal)",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (state.isSyncing) EdgeMeshColors.TextSecondary else EdgeMeshColors.PureCanvas,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Sleek monochrome 4-column Telemetry Strip
        TelemetrySummaryStrip(summary = state.summary)

        Spacer(modifier = Modifier.height(14.dp))

        // Clean horizontal filter bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HistoryFilter.entries.forEach { filter ->
                val selected = filter == state.selectedFilter
                Surface(
                    onClick = { viewModel.selectFilter(filter) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) EdgeMeshColors.StudioWhite else EdgeMeshColors.CardSurface,
                    border = if (selected) null else BorderStroke(0.75.dp, EdgeMeshColors.HairlineStroke),
                ) {
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = if (selected) EdgeMeshColors.PureCanvas else EdgeMeshColors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (state.records.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No inspections match '${state.selectedFilter.label}'.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = EdgeMeshColors.TextMuted,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
            ) {
                items(
                    items = state.records,
                    key = { it.clientIdempotencyKey },
                ) { record ->
                    InspectionFeedCard(
                        record = record,
                        loadCropPreview = viewModel::loadCropPreview,
                        onClick = { viewModel.openDetail(record) },
                    )
                }
            }
        }
    }

    val selectedRecord = state.selectedRecord
    if (selectedRecord != null) {
        ModalBottomSheet(
            onDismissRequest = viewModel::closeDetail,
            containerColor = EdgeMeshColors.RecessedSurface,
            contentColor = EdgeMeshColors.TextPrimary,
        ) {
            InspectionDetailSheetContent(
                record = selectedRecord,
                loadCropPreview = viewModel::loadCropPreview,
                onDelete = { viewModel.deleteInspection(selectedRecord) },
            )
        }
    }
}

@Composable
private fun TelemetrySummaryStrip(summary: EdgeEfficiencySummary) {
    StudioSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = 0.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StripStatColumn(
                value = summary.totalScans.toString(),
                label = "Scans",
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(thickness = 0.5.dp, color = EdgeMeshColors.InnerDivider)
            StripStatColumn(
                value = "${summary.localPercent}%",
                label = "Local",
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(thickness = 0.5.dp, color = EdgeMeshColors.InnerDivider)
            StripStatColumn(
                value = summary.pendingCount.toString(),
                label = "Pending",
                modifier = Modifier.weight(1f),
            )
            VerticalDivider(thickness = 0.5.dp, color = EdgeMeshColors.InnerDivider)
            StripStatColumn(
                value = summary.cloudCallsSaved.toString(),
                label = "Saved",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StripStatColumn(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = value,
            style = EdgeMeshMonoStyles.LargeMetric,
            color = EdgeMeshColors.TextPrimary,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = EdgeMeshColors.TextMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun InspectionFeedCard(
    record: InspectionRecord,
    loadCropPreview: suspend (String?) -> CropPreview?,
    onClick: () -> Unit,
) {
    val cropPreview by produceState<CropPreview?>(
        initialValue = null,
        key1 = record.cropLocalPath,
    ) {
        value = loadCropPreview(record.cropLocalPath)
    }

    val (statusLabel, statusColor) = cardInlineStatus(record)
    val rawPrimary = record.detections.firstOrNull()?.label ?: "no_detections"
    val titleText = formatDetectionTitle(rawPrimary)
    val pct = (record.topConfidence * 100f).roundToInt().coerceIn(0, 100)

    StudioSurfaceCard(
        onClick = onClick,
        contentPadding = 14.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Left 58.dp rounded thumbnail or minimal placeholder
            val bmp = cropPreview?.bitmap
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(EdgeMeshColors.RecessedSurface)
                    .border(0.5.dp, EdgeMeshColors.HairlineStroke, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "Cropped WebP ROI thumbnail",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (!record.cropLocalPath.isNullOrBlank()) {
                    PhotoGalleryIcon(tint = EdgeMeshColors.TextMuted)
                } else {
                    ScannerNavIcon(tint = EdgeMeshColors.TextMuted)
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleMedium,
                        color = EdgeMeshColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    InlineStatusDot(
                        label = statusLabel,
                        color = statusColor,
                    )
                }

                Text(
                    text = "${record.domainPack.displayName} · $pct% · ${formatUtcHhMm(record.capturedAtEpochMs)}",
                    style = EdgeMeshMonoStyles.HashOrKey,
                    color = EdgeMeshColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (!record.cloudRootCause.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = record.cloudRootCause,
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun InspectionDetailSheetContent(
    record: InspectionRecord,
    loadCropPreview: suspend (String?) -> CropPreview?,
    onDelete: () -> Unit,
) {
    val cropPreview by produceState<CropPreview?>(
        initialValue = null,
        key1 = record.cropLocalPath,
    ) {
        value = loadCropPreview(record.cropLocalPath)
    }

    val (statusLabel, statusColor) = cardInlineStatus(record)
    val rawPrimary = record.detections.firstOrNull()?.label ?: "no_detections"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${formatDetectionTitle(rawPrimary)} · #${record.deviceSequenceNum}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = EdgeMeshColors.TextPrimary,
                )
                Text(
                    text = "${record.domainPack.displayName} inspection",
                    style = MaterialTheme.typography.bodySmall,
                    color = EdgeMeshColors.TextSecondary,
                )
            }
            InlineStatusDot(
                label = statusLabel,
                color = statusColor,
                textColor = EdgeMeshColors.TextPrimary,
            )
        }

        // Large rounded WebP ROI crop hero preview + clean size pill overlay
        val preview = cropPreview
        val bmp = preview?.bitmap
        if (bmp != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 230.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(EdgeMeshColors.PureCanvas)
                    .border(0.75.dp, EdgeMeshColors.HairlineStroke, RoundedCornerShape(14.dp)),
            ) {
                Image(
                    bitmap = bmp,
                    contentDescription = "Full saved WebP ROI crop",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 230.dp),
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = EdgeMeshColors.FrostedHud,
                    border = BorderStroke(0.5.dp, EdgeMeshColors.FrostedHudBorder),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp),
                ) {
                    Text(
                        text = "${formatFileSizeKb(preview.fileSizeBytes)} WebP",
                        style = EdgeMeshMonoStyles.HudReadout,
                        color = EdgeMeshColors.StudioWhite,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }

        // Tidy 2-column monospace metadata grid
        StudioSurfaceCard(
            contentPadding = 14.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetadataCell(
                        label = "Captured",
                        value = formatUtcTimestamp(record.capturedAtEpochMs),
                        modifier = Modifier.weight(1f),
                    )
                    MetadataCell(
                        label = "Sync status",
                        value = syncStatusTitle(record.syncStatus),
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MetadataCell(
                        label = "Model",
                        value = "${record.modelVersion} · #${record.deviceSequenceNum}",
                        modifier = Modifier.weight(1f),
                    )
                    MetadataCell(
                        label = "Device",
                        value = record.deviceId,
                        modifier = Modifier.weight(1f),
                    )
                }
                MetadataCell(
                    label = "Idempotency key (UUIDv7)",
                    value = record.clientIdempotencyKey,
                )
            }
        }

        // Bounding boxes + crop region
        StudioSurfaceCard(
            contentPadding = 14.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Detections (${record.detections.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = EdgeMeshColors.TextPrimary,
                )
                if (record.detections.isEmpty()) {
                    Text(
                        text = "No detections recorded on frame.",
                        style = MaterialTheme.typography.bodySmall,
                        color = EdgeMeshColors.TextMuted,
                    )
                } else {
                    record.detections.forEach { box ->
                        val confPct = (box.confidence * 100f).roundToInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${box.label} ($confPct%)",
                                style = MaterialTheme.typography.bodySmall,
                                color = EdgeMeshColors.TextPrimary,
                            )
                            Text(
                                text = "[${formatFixed(box.left, 2)}, ${formatFixed(box.top, 2)}, " +
                                    "${formatFixed(box.right, 2)}, ${formatFixed(box.bottom, 2)}]",
                                style = EdgeMeshMonoStyles.MicroMono,
                                color = EdgeMeshColors.TextSecondary,
                            )
                        }
                    }
                }

                record.cropRegion?.let { crop ->
                    HorizontalDivider(thickness = 0.5.dp, color = EdgeMeshColors.InnerDivider)
                    MetadataCell(
                        label = "Padded ROI crop",
                        value = "[${formatFixed(crop.left, 3)}, ${formatFixed(crop.top, 3)}, " +
                            "${formatFixed(crop.right, 3)}, ${formatFixed(crop.bottom, 3)}]",
                    )
                }
            }
        }

        // Clean left-bordered Cloud VLM analysis block
        val accentBarColor = when {
            record.cloudRootCause == null -> EdgeMeshColors.TextMuted
            (record.cloudSeverityScore ?: 0f) >= 0.75f -> EdgeMeshColors.StatusCritical
            else -> EdgeMeshColors.StatusAmber
        }
        StudioSurfaceCard(
            contentPadding = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(accentBarColor),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Cloud VLM analysis",
                            style = MaterialTheme.typography.titleSmall,
                            color = EdgeMeshColors.TextPrimary,
                        )
                        record.cloudSeverityScore?.let { score ->
                            InlineStatusDot(
                                label = "Severity ${formatFixed(score, 2)}",
                                color = accentBarColor,
                            )
                        }
                    }
                    Text(
                        text = record.cloudRootCause ?: when (record.routingDecision) {
                            RoutingDecision.LOCAL_RESOLVED -> "Resolved on-device with zero cloud escalation cost."
                            RoutingDecision.CLOUD_ESCALATED -> "Queued for cloud multimodal VLM root-cause analysis."
                            RoutingDecision.DISCARDED -> "Below confidence threshold; discarded without cloud upload."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = EdgeMeshColors.TextSecondary,
                    )
                }
            }
        }

        // Understated crimson Delete inspection text action
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onDelete)
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrashIcon(tint = EdgeMeshColors.StatusCritical)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Delete inspection",
                style = MaterialTheme.typography.labelLarge,
                color = EdgeMeshColors.StatusCritical,
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun MetadataCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = EdgeMeshColors.TextMuted,
        )
        Text(
            text = value,
            style = EdgeMeshMonoStyles.HashOrKey,
            color = EdgeMeshColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatDetectionTitle(raw: String): String {
    val clean = raw.replace('_', ' ').trim()
    if (clean.isEmpty()) return "No detections"
    return clean.replaceFirstChar { it.uppercase() }
}

private fun cardInlineStatus(record: InspectionRecord): Pair<String, Color> = when {
    record.syncStatus == SyncStatus.FAILED -> "Failed" to EdgeMeshColors.StatusCritical
    record.syncStatus == SyncStatus.PENDING_ESCALATION ||
        record.syncStatus == SyncStatus.UPLOADING_CROP -> "Pending" to EdgeMeshColors.StatusAmber
    record.syncStatus == SyncStatus.PENDING_LOCAL -> "Local" to EdgeMeshColors.StatusHealthy
    record.routingDecision == RoutingDecision.CLOUD_ESCALATED -> "Escalated" to EdgeMeshColors.StatusAmber
    record.routingDecision == RoutingDecision.LOCAL_RESOLVED -> "Synced" to EdgeMeshColors.StatusHealthy
    else -> "Discarded" to EdgeMeshColors.TextMuted
}

private fun syncStatusTitle(status: SyncStatus): String = when (status) {
    SyncStatus.SYNCED -> "Synced"
    SyncStatus.PENDING_LOCAL -> "Pending local"
    SyncStatus.PENDING_ESCALATION -> "Pending upload"
    SyncStatus.UPLOADING_CROP -> "Uploading crop"
    SyncStatus.FAILED -> "Failed"
}
