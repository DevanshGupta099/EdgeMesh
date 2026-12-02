package com.edgemesh.app.feature.scanner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.platform.VisionEngine
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.HardwareDelegate

@Composable
actual fun CameraPreviewSurface(
    visionEngine: VisionEngine,
    targetFps: Int,
    useFrontCamera: Boolean,
    torchEnabled: Boolean,
    onTorchAvailabilityChanged: (Boolean) -> Unit,
    onFrontCameraAvailabilityChanged: (Boolean) -> Unit,
    onFrameAnalyzed: (
        detections: List<DetectionBox>,
        inferenceMs: Double,
        activeDelegate: HardwareDelegate,
        uprightRgbaBytes: ByteArray,
        frameWidth: Int,
        frameHeight: Int,
    ) -> Unit,
    modifier: Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EdgeMeshColors.PureCanvas),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "iOS AVCapture preview stub · Use Simulator mode",
            style = EdgeMeshMonoStyles.HudReadout,
            color = EdgeMeshColors.TextSecondary,
        )
    }
}
