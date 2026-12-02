package com.edgemesh.app.feature.scanner

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.edgemesh.app.core.platform.VisionEngine
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.HardwareDelegate

@Composable
expect fun CameraPreviewSurface(
    visionEngine: VisionEngine,
    targetFps: Int,
    useFrontCamera: Boolean = false,
    torchEnabled: Boolean = false,
    onTorchAvailabilityChanged: (Boolean) -> Unit = {},
    onFrontCameraAvailabilityChanged: (Boolean) -> Unit = {},
    onFrameAnalyzed: (
        detections: List<DetectionBox>,
        inferenceMs: Double,
        activeDelegate: HardwareDelegate,
        uprightRgbaBytes: ByteArray,
        frameWidth: Int,
        frameHeight: Int,
    ) -> Unit,
    modifier: Modifier = Modifier,
)
