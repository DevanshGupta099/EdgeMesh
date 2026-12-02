package com.edgemesh.app.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun StudioSurfaceCard(
    modifier: Modifier = Modifier,
    backgroundColor: Color = EdgeMeshColors.CardSurface,
    borderColor: Color? = EdgeMeshColors.HairlineStroke.copy(alpha = 0.65f),
    cornerRadius: Dp = 16.dp,
    contentPadding: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val border = borderColor?.let { BorderStroke(0.75.dp, it) }
    val shape = RoundedCornerShape(cornerRadius)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = backgroundColor,
            border = border,
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = backgroundColor,
            border = border,
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content,
            )
        }
    }
}

@Composable
fun InlineStatusDot(
    label: String,
    color: Color,
    modifier: Modifier = Modifier,
    textColor: Color = EdgeMeshColors.TextSecondary,
) {
    Row(
        modifier = modifier,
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
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun StudioSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(EdgeMeshColors.SegmentedTrack)
            .border(0.75.dp, EdgeMeshColors.HairlineStroke, RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(7.dp))
                    .background(
                        if (selected) EdgeMeshColors.SegmentedActivePill else Color.Transparent,
                    )
                    .clickable { onSelect(index) }
                    .padding(vertical = 8.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (selected) EdgeMeshColors.StudioWhite else EdgeMeshColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun HudGlassPill(
    modifier: Modifier = Modifier,
    borderColor: Color = EdgeMeshColors.FrostedHudBorder,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = EdgeMeshColors.FrostedHud,
        border = BorderStroke(0.5.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
fun EdgeMetricCard(
    modifier: Modifier = Modifier,
    borderColor: Color = EdgeMeshColors.HairlineStroke,
    backgroundColor: Color = EdgeMeshColors.CardSurface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = StudioSurfaceCard(
    modifier = modifier,
    backgroundColor = backgroundColor,
    borderColor = borderColor,
    onClick = onClick,
    content = content,
)

@Composable
fun EdgeMeshLogoMark(
    tint: Color = EdgeMeshColors.StudioWhite,
    mutedTint: Color = EdgeMeshColors.TextMuted,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(36.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.6.dp.toPx()
        val cx = w / 2f
        val cy = h / 2f
        val r = w * 0.42f

        val top = Offset(cx, cy - r)
        val topRight = Offset(cx + r * 0.866f, cy - r * 0.5f)
        val bottomRight = Offset(cx + r * 0.866f, cy + r * 0.5f)
        val bottom = Offset(cx, cy + r)
        val bottomLeft = Offset(cx - r * 0.866f, cy + r * 0.5f)
        val topLeft = Offset(cx - r * 0.866f, cy - r * 0.5f)

        val hex = Path().apply {
            moveTo(top.x, top.y)
            lineTo(topRight.x, topRight.y)
            lineTo(bottomRight.x, bottomRight.y)
            lineTo(bottom.x, bottom.y)
            lineTo(bottomLeft.x, bottomLeft.y)
            lineTo(topLeft.x, topLeft.y)
            close()
        }
        drawPath(hex, color = mutedTint, style = Stroke(width = stroke, join = StrokeJoin.Round))

        // Internal geometric triangle mesh links
        drawLine(mutedTint, topLeft, Offset(cx, cy), strokeWidth = stroke * 0.85f)
        drawLine(mutedTint, topRight, Offset(cx, cy), strokeWidth = stroke * 0.85f)
        drawLine(mutedTint, bottom, Offset(cx, cy), strokeWidth = stroke * 0.85f)

        // Vertex nodes
        val nodeR = 2.4.dp.toPx()
        drawCircle(tint, radius = nodeR, center = top)
        drawCircle(tint, radius = nodeR, center = bottomLeft)
        drawCircle(tint, radius = nodeR, center = bottomRight)
        drawCircle(tint, radius = 3.2.dp.toPx(), center = Offset(cx, cy))
    }
}

@Composable
fun ScannerNavIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val strokeWidth = 1.6.dp.toPx()
        val len = size.width * 0.28f
        val max = size.width
        drawLine(tint, Offset(0f, len), Offset(0f, 0f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(0f, 0f), Offset(len, 0f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(max - len, 0f), Offset(max, 0f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(max, 0f), Offset(max, len), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(0f, max - len), Offset(0f, max), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(0f, max), Offset(len, max), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(max - len, max), Offset(max, max), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(max, max - len), Offset(max, max), strokeWidth, StrokeCap.Round)
        val inset = size.width * 0.30f
        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2f, size.height - inset * 2f),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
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
        val strokeWidth = 1.6.dp.toPx()
        val dotR = 1.4.dp.toPx()
        drawCircle(tint, radius = dotR, center = Offset(w * 0.14f, h * 0.25f))
        drawLine(tint, Offset(w * 0.32f, h * 0.25f), Offset(w * 0.90f, h * 0.25f), strokeWidth, StrokeCap.Round)

        drawCircle(tint, radius = dotR, center = Offset(w * 0.14f, h * 0.50f))
        drawLine(tint, Offset(w * 0.32f, h * 0.50f), Offset(w * 0.90f, h * 0.50f), strokeWidth, StrokeCap.Round)

        drawCircle(tint, radius = dotR, center = Offset(w * 0.14f, h * 0.75f))
        drawLine(tint, Offset(w * 0.32f, h * 0.75f), Offset(w * 0.72f, h * 0.75f), strokeWidth, StrokeCap.Round)
    }
}

@Composable
fun ModelsNavIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val strokeWidth = 1.6.dp.toPx()
        val inset = size.width * 0.22f
        val innerSize = size.width - inset * 2f
        drawRoundRect(
            color = tint,
            topLeft = Offset(inset, inset),
            size = Size(innerSize, innerSize),
            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
        val p1 = size.width * 0.38f
        val p2 = size.width * 0.62f
        drawLine(tint, Offset(p1, 0f), Offset(p1, inset), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(p2, 0f), Offset(p2, inset), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(p1, size.height - inset), Offset(p1, size.height), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(p2, size.height - inset), Offset(p2, size.height), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(0f, p1), Offset(inset, p1), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(0f, p2), Offset(inset, p2), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(size.width - inset, p1), Offset(size.width, p1), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(size.width - inset, p2), Offset(size.width, p2), strokeWidth, StrokeCap.Round)
    }
}

@Composable
fun TorchIcon(
    tint: Color,
    active: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val strokeWidth = 1.6.dp.toPx()
        val bolt = Path().apply {
            moveTo(w * 0.56f, h * 0.08f)
            lineTo(w * 0.22f, h * 0.54f)
            lineTo(w * 0.48f, h * 0.54f)
            lineTo(w * 0.40f, h * 0.92f)
            lineTo(w * 0.78f, h * 0.44f)
            lineTo(w * 0.52f, h * 0.44f)
            close()
        }
        if (active) {
            drawPath(bolt, color = tint)
        } else {
            drawPath(bolt, color = tint, style = Stroke(width = strokeWidth, join = StrokeJoin.Round, cap = StrokeCap.Round))
        }
    }
}

@Composable
fun FlipLensIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val strokeWidth = 1.6.dp.toPx()
        val inset = w * 0.16f
        val arcSize = Size(w - inset * 2f, h - inset * 2f)
        drawArc(
            color = tint,
            startAngle = 205f,
            sweepAngle = 125f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
        drawArc(
            color = tint,
            startAngle = 25f,
            sweepAngle = 125f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
        // Top-right arrowhead
        drawLine(tint, Offset(w * 0.76f, h * 0.22f), Offset(w * 0.84f, h * 0.36f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.68f, h * 0.34f), Offset(w * 0.84f, h * 0.36f), strokeWidth, StrokeCap.Round)
        // Bottom-left arrowhead
        drawLine(tint, Offset(w * 0.24f, h * 0.78f), Offset(w * 0.16f, h * 0.64f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.32f, h * 0.66f), Offset(w * 0.16f, h * 0.64f), strokeWidth, StrokeCap.Round)
    }
}

@Composable
fun PhotoGalleryIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val strokeWidth = 1.6.dp.toPx()
        val pad = w * 0.12f
        drawRoundRect(
            color = tint,
            topLeft = Offset(pad, pad),
            size = Size(w - pad * 2f, h - pad * 2f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            style = Stroke(width = strokeWidth, join = StrokeJoin.Round),
        )
        drawCircle(
            color = tint,
            radius = 1.5.dp.toPx(),
            center = Offset(w * 0.36f, h * 0.36f),
        )
        val mountain = Path().apply {
            moveTo(pad + strokeWidth, h * 0.76f)
            lineTo(w * 0.44f, h * 0.54f)
            lineTo(w * 0.58f, h * 0.66f)
            lineTo(w * 0.72f, h * 0.48f)
            lineTo(w - pad - strokeWidth, h * 0.72f)
        }
        drawPath(
            path = mountain,
            color = tint,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun LabSlidersIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val strokeWidth = 1.6.dp.toPx()
        val knobR = 2.1.dp.toPx()

        val y1 = h * 0.26f
        val y2 = h * 0.50f
        val y3 = h * 0.74f
        val k1 = w * 0.34f
        val k2 = w * 0.66f
        val k3 = w * 0.44f

        drawLine(tint, Offset(w * 0.14f, y1), Offset(k1 - knobR, y1), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(k1 + knobR, y1), Offset(w * 0.86f, y1), strokeWidth, StrokeCap.Round)
        drawCircle(tint, radius = knobR, center = Offset(k1, y1), style = Stroke(width = strokeWidth))

        drawLine(tint, Offset(w * 0.14f, y2), Offset(k2 - knobR, y2), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(k2 + knobR, y2), Offset(w * 0.86f, y2), strokeWidth, StrokeCap.Round)
        drawCircle(tint, radius = knobR, center = Offset(k2, y2), style = Stroke(width = strokeWidth))

        drawLine(tint, Offset(w * 0.14f, y3), Offset(k3 - knobR, y3), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(k3 + knobR, y3), Offset(w * 0.86f, y3), strokeWidth, StrokeCap.Round)
        drawCircle(tint, radius = knobR, center = Offset(k3, y3), style = Stroke(width = strokeWidth))
    }
}

@Composable
fun CheckmarkIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.52f)
            lineTo(w * 0.40f, h * 0.74f)
            lineTo(w * 0.82f, h * 0.26f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
fun TrashIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val strokeWidth = 1.6.dp.toPx()
        // Lid bar + handle
        drawLine(tint, Offset(w * 0.16f, h * 0.26f), Offset(w * 0.84f, h * 0.26f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.62f, h * 0.14f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.38f, h * 0.14f), Offset(w * 0.36f, h * 0.26f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.62f, h * 0.14f), Offset(w * 0.64f, h * 0.26f), strokeWidth, StrokeCap.Round)
        // Body
        val body = Path().apply {
            moveTo(w * 0.25f, h * 0.26f)
            lineTo(w * 0.30f, h * 0.84f)
            lineTo(w * 0.70f, h * 0.84f)
            lineTo(w * 0.75f, h * 0.26f)
        }
        drawPath(body, color = tint, style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(tint, Offset(w * 0.43f, h * 0.42f), Offset(w * 0.43f, h * 0.68f), strokeWidth, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.57f, h * 0.42f), Offset(w * 0.57f, h * 0.68f), strokeWidth, StrokeCap.Round)
    }
}
