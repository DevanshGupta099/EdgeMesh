package com.edgemesh.app.feature.history

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.designsystem.EdgeMetricCard
import com.edgemesh.app.core.designsystem.StatusBadge
import com.edgemesh.app.core.designsystem.formatFileSizeKb
import com.edgemesh.app.core.designsystem.formatFixed
import com.edgemesh.app.core.designsystem.formatUtcTimestamp
import com.edgemesh.app.domain.model.InspectionRecord
import com.edgemesh.app.domain.model.RoutingDecision
import com.edgemesh.app.domain.model.SyncStatus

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
            .background(EdgeMeshColors.ObsidianBg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Inspection Ledger",
                    style = MaterialTheme.typography.headlineSmall,
                    color = EdgeMeshColors.TextPrimary,
                )
                Text(
                    text = "Offline-first audit log & cloud escalation feed",
                    style = MaterialTheme.typography.bodySmall,
                    color = EdgeMeshColors.TextSecondary,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (state.failedCount > 0 && !state.isSyncing) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(EdgeMeshColors.SignalCrimson.copy(alpha = 0.16f))
                            .border(
                                1.dp,
                                EdgeMeshColors.SignalCrimson.copy(alpha = 0.75f),
                                RoundedCornerShape(999.dp),
                            )
                            .clickable { viewModel.retryFailed() }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "RETRY FAILED (${state.failedCount})",
                            style = EdgeMeshMonoStyles.HudReadout,
                            color = EdgeMeshColors.SignalCrimson,
                        )
                    }
                }

                val pendingTotal = maxOf(state.summary.pendingCount, state.pendingOutboxCount)
                if (pendingTotal > 0 || state.isSyncing) {
                    val pillColor = if (state.isSyncing) {
                        EdgeMeshColors.CoolCyan
                    } else {
                        EdgeMeshColors.PrecisionAmber
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillColor.copy(alpha = 0.16f))
                            .border(1.dp, pillColor.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                            .clickable(enabled = !state.isSyncing) { viewModel.syncNow() }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = if (state.isSyncing) "SYNCING..." else "SYNC NOW ($pendingTotal)",
                            style = EdgeMeshMonoStyles.HudReadout,
                            color = pillColor,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))

        EdgeEfficiencySummaryCard(summary = state.summary)
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HistoryFilter.entries.forEach { filter ->
                val selected = filter == state.selectedFilter
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) {
                                EdgeMeshColors.ElectricEmerald.copy(alpha = 0.16f)
                            } else {
                                EdgeMeshColors.GraphiteSurface
                            },
                        )
                        .border(
                            1.dp,
                            if (selected) {
                                EdgeMeshColors.ElectricEmerald.copy(alpha = 0.7f)
                            } else {
                                EdgeMeshColors.HairlineBorder
                            },
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { viewModel.selectFilter(filter) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = filter.label,
                        style = EdgeMeshMonoStyles.HudReadout,
                        color = if (selected) EdgeMeshColors.ElectricEmerald else EdgeMeshColors.TextSecondary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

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
                contentPadding = PaddingValues(bottom = 16.dp),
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
            containerColor = EdgeMeshColors.GraphiteSurface,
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
private fun EdgeEfficiencySummaryCard(summary: EdgeEfficiencySummary) {
    EdgeMetricCard(
        borderColor = EdgeMeshColors.HairlineBorder,
        backgroundColor = EdgeMeshColors.GraphiteSurface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "EDGE EFFICIENCY SUMMARY",
            style = MaterialTheme.typography.labelSmall,
            color = EdgeMeshColors.TextSecondary,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SummaryStat(
                label = "TOTAL SCANS",
                value = summary.totalScans.toString(),
                valueColor = EdgeMeshColors.TextPrimary,
            )
            SummaryStat(
                label = "LOCAL %",
                value = "${summary.localPercent}%",
                valueColor = EdgeMeshColors.ElectricEmerald,
            )
            SummaryStat(
                label = "PENDING",
                value = summary.pendingCount.toString(),
                valueColor = EdgeMeshColors.PrecisionAmber,
            )
            SummaryStat(
                label = "CLOUD SAVED",
                value = summary.cloudCallsSaved.toString(),
                valueColor = EdgeMeshColors.CoolCyan,
            )
        }
    }
}

@Composable
private fun SummaryStat(
    label: String,
    value: String,
    valueColor: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = value,
            style = EdgeMeshMonoStyles.LargeMetric,
            color = valueColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = EdgeMeshColors.TextMuted,
        )
    }
}

@Composable
private fun InspectionFeedCard(
    record: InspectionRecord,
    loadCropPreview: suspend (String?) -> CropPreview?,
    onClick: () -> Unit,
) {
    val (routingLabel, routingColor) = when (record.routingDecision) {
        RoutingDecision.LOCAL_RESOLVED -> "LOCAL" to EdgeMeshColors.ElectricEmerald
        RoutingDecision.CLOUD_ESCALATED -> "ESCALATED" to EdgeMeshColors.PrecisionAmber
        RoutingDecision.DISCARDED -> "DISCARDED" to EdgeMeshColors.TextMuted
    }
    val (syncLabel, syncColor) = syncStatusBadge(record.syncStatus)

    val cropPreview by produceState<CropPreview?>(
        initialValue = null,
        key1 = record.cropLocalPath,
    ) {
        value = loadCropPreview(record.cropLocalPath)
    }

    EdgeMetricCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${record.domainPack.displayName.uppercase()} • #${record.deviceSequenceNum}",
                style = EdgeMeshMonoStyles.HudReadout,
                color = EdgeMeshColors.CoolCyan,
            )
            Text(
                text = formatUtcTimestamp(record.capturedAtEpochMs),
                style = EdgeMeshMonoStyles.HudReadout,
                color = EdgeMeshColors.TextMuted,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (record.routingDecision == RoutingDecision.CLOUD_ESCALATED || !record.cropLocalPath.isNullOrBlank()) {
                val bmp = cropPreview?.bitmap
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(EdgeMeshColors.ObsidianBg)
                        .border(1.dp, EdgeMeshColors.HairlineBorder, RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Cropped WebP ROI thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = if (record.cropLocalPath?.endsWith(".webp") == true) "WEBP" else "ROI",
                            style = EdgeMeshMonoStyles.HudReadout,
                            color = EdgeMeshColors.TextMuted,
                        )
                    }
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                val primaryLabel = record.detections.firstOrNull()?.label ?: "no_detections"
                Text(
                    text = primaryLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = EdgeMeshColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Top Conf ${formatFixed(record.topConfidence, 2)} • ${record.detections.size} box(es)",
                    style = EdgeMeshMonoStyles.HashOrKey,
                    color = EdgeMeshColors.TextSecondary,
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusBadge(label = routingLabel, color = routingColor)
                StatusBadge(label = syncLabel, color = syncColor)
            }
        }

        if (!record.cloudRootCause.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${record.domainPack.displayName} Inspection #${record.deviceSequenceNum}",
                style = MaterialTheme.typography.headlineSmall,
                color = EdgeMeshColors.TextPrimary,
                modifier = Modifier.weight(1f),
            )
            StatusBadge(
                label = record.routingDecision.name,
                color = when (record.routingDecision) {
                    RoutingDecision.LOCAL_RESOLVED -> EdgeMeshColors.ElectricEmerald
                    RoutingDecision.CLOUD_ESCALATED -> EdgeMeshColors.PrecisionAmber
                    RoutingDecision.DISCARDED -> EdgeMeshColors.TextMuted
                },
            )
        }

        if (!record.cropLocalPath.isNullOrBlank()) {
            val preview = cropPreview
            val bmp = preview?.bitmap
            if (bmp != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "ESCALATED WEBP ROI CROP",
                            style = MaterialTheme.typography.labelSmall,
                            color = EdgeMeshColors.PrecisionAmber,
                        )
                        StatusBadge(
                            label = "${formatFileSizeKb(preview.fileSizeBytes)} • >85% BW SAVED",
                            color = EdgeMeshColors.CoolCyan,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 220.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(EdgeMeshColors.ObsidianBg)
                            .border(1.dp, EdgeMeshColors.PrecisionAmber.copy(alpha = 0.6f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "Full saved WebP ROI crop",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                DetailRow(
                    label = "CROP ARTIFACT",
                    value = if (preview != null) {
                        "${record.cropLocalPath} (${formatFileSizeKb(preview.fileSizeBytes)} simulated stub)"
                    } else {
                        "${record.cropLocalPath} (not present locally)"
                    },
                    valueColor = EdgeMeshColors.TextSecondary,
                )
            }
        }

        DetailRow(label = "CLIENT IDEMPOTENCY KEY (UUIDv7)", value = record.clientIdempotencyKey)
        DetailRow(
            label = "DEVICE SEQUENCE / MODEL",
            value = "Seq #${record.deviceSequenceNum} • ${record.modelVersion} • ${record.deviceId}",
        )
        DetailRow(
            label = "CAPTURED / SYNC STATUS",
            value = "${formatUtcTimestamp(record.capturedAtEpochMs)} • ${record.syncStatus.name}",
        )

        HorizontalDivider(color = EdgeMeshColors.HairlineBorder)

        Text(
            text = "DETECTED BOUNDING BOXES (${record.detections.size})",
            style = MaterialTheme.typography.labelSmall,
            color = EdgeMeshColors.TextSecondary,
        )
        if (record.detections.isEmpty()) {
            Text(
                text = "No detections recorded on frame.",
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextMuted,
            )
        } else {
            record.detections.forEach { box ->
                Text(
                    text = "${box.label} (${formatFixed(box.confidence, 2)}) -> " +
                        "[${formatFixed(box.left, 2)}, ${formatFixed(box.top, 2)}, " +
                        "${formatFixed(box.right, 2)}, ${formatFixed(box.bottom, 2)}]",
                    style = EdgeMeshMonoStyles.HashOrKey,
                    color = EdgeMeshColors.TextPrimary,
                )
            }
        }

        record.cropRegion?.let { crop ->
            HorizontalDivider(color = EdgeMeshColors.HairlineBorder)
            DetailRow(
                label = "PADDED ROI CROP COORDINATES",
                value = "[${formatFixed(crop.left, 3)}, ${formatFixed(crop.top, 3)}, " +
                    "${formatFixed(crop.right, 3)}, ${formatFixed(crop.bottom, 3)}]",
                valueColor = EdgeMeshColors.PrecisionAmber,
            )
        }

        HorizontalDivider(color = EdgeMeshColors.HairlineBorder)
        Text(
            text = "CLOUD AI ROOT-CAUSE & SEVERITY",
            style = MaterialTheme.typography.labelSmall,
            color = EdgeMeshColors.TextSecondary,
        )
        if (record.cloudRootCause != null) {
            val severityText = record.cloudSeverityScore?.let { formatFixed(it, 2) } ?: "N/A"
            val severityColor = if ((record.cloudSeverityScore ?: 0f) >= 0.75f) {
                EdgeMeshColors.SignalCrimson
            } else {
                EdgeMeshColors.PrecisionAmber
            }
            StatusBadge(label = "SEVERITY $severityText", color = severityColor)
            Text(
                text = record.cloudRootCause,
                style = MaterialTheme.typography.bodyMedium,
                color = EdgeMeshColors.TextPrimary,
            )
        } else {
            Text(
                text = when (record.routingDecision) {
                    RoutingDecision.LOCAL_RESOLVED -> "Resolved on-device with zero cloud escalation cost."
                    RoutingDecision.CLOUD_ESCALATED -> "Queued for cloud multimodal VLM root-cause analysis."
                    RoutingDecision.DISCARDED -> "Below confidence threshold; discarded without cloud upload."
                },
                style = MaterialTheme.typography.bodySmall,
                color = EdgeMeshColors.TextSecondary,
            )
        }

        HorizontalDivider(color = EdgeMeshColors.HairlineBorder)
        OutlinedButton(
            onClick = onDelete,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                contentColor = EdgeMeshColors.SignalCrimson,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp),
        ) {
            Text(
                text = "DELETE INSPECTION",
                style = EdgeMeshMonoStyles.HudReadout.copy(fontWeight = FontWeight.Bold),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    valueColor: Color = EdgeMeshColors.TextPrimary,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = EdgeMeshColors.TextMuted,
        )
        Text(
            text = value,
            style = EdgeMeshMonoStyles.HashOrKey,
            color = valueColor,
        )
    }
}

private fun syncStatusBadge(status: SyncStatus): Pair<String, Color> = when (status) {
    SyncStatus.SYNCED -> "SYNCED" to EdgeMeshColors.ElectricEmerald
    SyncStatus.PENDING_LOCAL -> "OFFLINE" to EdgeMeshColors.CoolCyan
    SyncStatus.PENDING_ESCALATION -> "PENDING" to EdgeMeshColors.PrecisionAmber
    SyncStatus.UPLOADING_CROP -> "UPLOADING" to EdgeMeshColors.CoolCyan
    SyncStatus.FAILED -> "FAILED" to EdgeMeshColors.SignalCrimson
}
