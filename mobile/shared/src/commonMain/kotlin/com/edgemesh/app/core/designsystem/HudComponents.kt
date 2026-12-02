package com.edgemesh.app.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun HudGlassPill(
    modifier: Modifier = Modifier,
    borderColor: Color = EdgeMeshColors.HairlineBorder,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = EdgeMeshColors.HudGlassSurface,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
fun StatusBadge(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = EdgeMeshMonoStyles.HudReadout,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
fun EdgeMetricCard(
    modifier: Modifier = Modifier,
    borderColor: Color = EdgeMeshColors.HairlineBorder,
    backgroundColor: Color = EdgeMeshColors.GraphiteSurface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(12.dp),
            color = backgroundColor,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                content = content,
            )
        }
    } else {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(12.dp),
            color = backgroundColor,
            border = BorderStroke(1.dp, borderColor),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                content = content,
            )
        }
    }
}

@Composable
fun ScannerNavIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        val len = size.width * 0.28f
        val max = size.width
        // Top-left reticle
        drawLine(tint, Offset(0f, len), Offset(0f, 0f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(0f, 0f), Offset(len, 0f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        // Top-right reticle
        drawLine(tint, Offset(max - len, 0f), Offset(max, 0f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(max, 0f), Offset(max, len), strokeWidth = stroke.width, cap = StrokeCap.Round)
        // Bottom-left reticle
        drawLine(tint, Offset(0f, max - len), Offset(0f, max), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(0f, max), Offset(len, max), strokeWidth = stroke.width, cap = StrokeCap.Round)
        // Bottom-right reticle
        drawLine(tint, Offset(max - len, max), Offset(max, max), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(tint, Offset(max, max - len), Offset(max, max), strokeWidth = stroke.width, cap = StrokeCap.Round)
        // Center target box
        val inset = size.width * 0.28f
        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2f, size.height - inset * 2f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = stroke,
        )
    }
}

@Composable
fun HistoryNavIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val strokeWidth = 1.8.dp.toPx()
        // 3 stacked telemetry rows
        drawCircle(tint, radius = 1.8.dp.toPx(), center = Offset(w * 0.16f, h * 0.25f))
        drawLine(tint, Offset(w * 0.34f, h * 0.25f), Offset(w * 0.90f, h * 0.25f), strokeWidth, StrokeCap.Round)

        drawCircle(tint, radius = 1.8.dp.toPx(), center = Offset(w * 0.16f, h * 0.50f))
        drawLine(tint, Offset(w * 0.34f, h * 0.50f), Offset(w * 0.90f, h * 0.50f), strokeWidth, StrokeCap.Round)

        drawCircle(tint, radius = 1.8.dp.toPx(), center = Offset(w * 0.16f, h * 0.75f))
        drawLine(tint, Offset(w * 0.34f, h * 0.75f), Offset(w * 0.75f, h * 0.75f), strokeWidth, StrokeCap.Round)
    }
}

@Composable
fun ModelsNavIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        val inset = size.width * 0.22f
        val innerSize = size.width - inset * 2f
        // Chip body
        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, inset),
            size = Size(innerSize, innerSize),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = stroke,
        )
        // Pins on 4 sides
        val p1 = size.width * 0.38f
        val p2 = size.width * 0.62f
        drawLine(tint, Offset(p1, 0f), Offset(p1, inset), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(p2, 0f), Offset(p2, inset), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(p1, size.height - inset), Offset(p1, size.height), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(p2, size.height - inset), Offset(p2, size.height), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(0f, p1), Offset(inset, p1), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(0f, p2), Offset(inset, p2), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(size.width - inset, p1), Offset(size.width, p1), stroke.width, StrokeCap.Round)
        drawLine(tint, Offset(size.width - inset, p2), Offset(size.width, p2), stroke.width, StrokeCap.Round)
    }
}
