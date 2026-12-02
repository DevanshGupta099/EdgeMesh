package com.edgemesh.app.feature.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.edgemesh.app.core.designsystem.EdgeMeshColors
import com.edgemesh.app.core.designsystem.EdgeMeshMonoStyles
import com.edgemesh.app.core.platform.VisionEngine
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.HardwareDelegate
import kotlinx.coroutines.runBlocking
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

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
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCameraPermission = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA,
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    if (!hasCameraPermission) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(EdgeMeshColors.ObsidianBg)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = EdgeMeshColors.GraphiteSurface,
                border = BorderStroke(1.dp, EdgeMeshColors.HairlineBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 120.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "CAMERA PERMISSION REQUIRED",
                        style = EdgeMeshMonoStyles.HudReadout,
                        color = EdgeMeshColors.CoolCyan,
                    )
                    Text(
                        text = "EdgeMesh needs camera access for live on-device LiteRT INT8 object detection and WebP ROI cropping.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EdgeMeshColors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EdgeMeshColors.ElectricEmerald,
                            contentColor = Color(0xFF06130E),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Grant Camera Access",
                            style = EdgeMeshMonoStyles.HudReadout.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }
        return
    }

    val latestVisionEngine by rememberUpdatedState(visionEngine)
    val latestTargetFps by rememberUpdatedState(targetFps)
    val latestOnFrameAnalyzed by rememberUpdatedState(onFrameAnalyzed)
    val latestOnTorchAvail by rememberUpdatedState(onTorchAvailabilityChanged)
    val latestOnFrontAvail by rememberUpdatedState(onFrontCameraAvailabilityChanged)
    val latestTorchEnabled by rememberUpdatedState(torchEnabled)

    val previewView = remember(context) {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    LaunchedEffect(boundCamera, torchEnabled) {
        val cam = boundCamera ?: return@LaunchedEffect
        val hasFlash = cam.cameraInfo.hasFlashUnit()
        latestOnTorchAvail(hasFlash)
        runCatching {
            cam.cameraControl.enableTorch(hasFlash && torchEnabled)
        }
    }

    DisposableEffect(lifecycleOwner, hasCameraPermission, useFrontCamera) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val mainHandler = Handler(Looper.getMainLooper())
        val analyzerExecutor = Executors.newSingleThreadExecutor()
        val lastAnalyzedAtMs = AtomicLong(0L)
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        var boundProvider: ProcessCameraProvider? = null
        var disposed = false

        cameraProviderFuture.addListener(
            {
                if (disposed) return@addListener
                runCatching {
                    val provider = cameraProviderFuture.get()
                    boundProvider = provider

                    val hasBack = runCatching {
                        provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    }.getOrDefault(false)
                    val hasFront = runCatching {
                        provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                    }.getOrDefault(false)
                    latestOnFrontAvail(hasFront && hasBack)

                    val preview = Preview.Builder().build().apply {
                        surfaceProvider = previewView.surfaceProvider
                    }

                    val analysis = ImageAnalysis.Builder()
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                        try {
                            val nowMs = System.currentTimeMillis()
                            val minIntervalMs = 1000L / latestTargetFps.coerceIn(1, 60)
                            val prevMs = lastAnalyzedAtMs.get()
                            if (nowMs - prevMs < minIntervalMs) {
                                return@setAnalyzer
                            }
                            if (!lastAnalyzedAtMs.compareAndSet(prevMs, nowMs)) {
                                return@setAnalyzer
                            }

                            if (!latestVisionEngine.isModelLoaded) {
                                return@setAnalyzer
                            }

                            val upright = extractUprightRgba(imageProxy)
                            imageProxy.close()

                            val result = runBlocking {
                                latestVisionEngine.analyzeFrameTimed(
                                    frameBytes = upright.bytes,
                                    width = upright.width,
                                    height = upright.height,
                                    rotationDegrees = 0,
                                )
                            }

                            mainHandler.post {
                                if (!disposed) {
                                    latestOnFrameAnalyzed(
                                        result.detections,
                                        result.inferenceDurationMs,
                                        result.activeDelegate,
                                        upright.bytes,
                                        upright.width,
                                        upright.height,
                                    )
                                }
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "Frame analysis error: ${t.message}")
                        } finally {
                            runCatching { imageProxy.close() }
                        }
                    }

                    val selector = when {
                        useFrontCamera && hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                        hasBack -> CameraSelector.DEFAULT_BACK_CAMERA
                        hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                        else -> throw IllegalStateException("No camera lens found on device")
                    }

                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner,
                        selector,
                        preview,
                        analysis,
                    )
                    boundCamera = camera
                    val hasFlash = camera.cameraInfo.hasFlashUnit()
                    latestOnTorchAvail(hasFlash)
                    runCatching {
                        camera.cameraControl.enableTorch(hasFlash && latestTorchEnabled)
                    }
                    cameraError = null
                }.onFailure { error ->
                    Log.e(TAG, "Failed to bind CameraX use cases", error)
                    cameraError = error.message ?: "Unable to initialize camera."
                }
            },
            mainExecutor,
        )

        onDispose {
            disposed = true
            boundCamera = null
            runCatching { boundProvider?.unbindAll() }
            analyzerExecutor.shutdown()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize(),
        )

        cameraError?.let { msg ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(EdgeMeshColors.ObsidianBg.copy(alpha = 0.85f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Camera unavailable: $msg\nOpen LAB to switch to SIM mode or pick a Gallery photo.",
                    style = EdgeMeshMonoStyles.HudReadout,
                    color = EdgeMeshColors.PrecisionAmber,
                )
            }
        }
    }
}

private data class UprightRgbaFrame(
    val bytes: ByteArray,
    val width: Int,
    val height: Int,
)

private fun extractUprightRgba(imageProxy: ImageProxy): UprightRgbaFrame {
    val width = imageProxy.width
    val height = imageProxy.height
    val rotation = ((imageProxy.imageInfo.rotationDegrees % 360) + 360) % 360
    val plane = imageProxy.planes[0]
    val buffer = plane.buffer.duplicate()
    buffer.rewind()

    val rowStride = plane.rowStride
    val tightRowBytes = width * 4
    val rawRgba = ByteArray(tightRowBytes * height)

    if (rowStride == tightRowBytes) {
        buffer.get(rawRgba, 0, rawRgba.size)
    } else {
        val rowBuffer = ByteArray(rowStride)
        for (row in 0 until height) {
            val remaining = buffer.remaining()
            val toRead = minOf(rowStride, remaining)
            buffer.get(rowBuffer, 0, toRead)
            System.arraycopy(rowBuffer, 0, rawRgba, row * tightRowBytes, tightRowBytes)
        }
    }

    if (rotation == 0) {
        return UprightRgbaFrame(bytes = rawRgba, width = width, height = height)
    }

    val srcBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    var rotatedBitmap: Bitmap? = null
    return try {
        srcBitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rawRgba))
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        rotatedBitmap = Bitmap.createBitmap(srcBitmap, 0, 0, width, height, matrix, false)
        val outW = rotatedBitmap.width
        val outH = rotatedBitmap.height
        val outBytes = ByteArray(outW * outH * 4)
        rotatedBitmap.copyPixelsToBuffer(ByteBuffer.wrap(outBytes))
        UprightRgbaFrame(bytes = outBytes, width = outW, height = outH)
    } finally {
        rotatedBitmap?.let { if (!it.isRecycled && it !== srcBitmap) it.recycle() }
        if (!srcBitmap.isRecycled) srcBitmap.recycle()
    }
}

private const val TAG = "EdgeMeshCameraX"
