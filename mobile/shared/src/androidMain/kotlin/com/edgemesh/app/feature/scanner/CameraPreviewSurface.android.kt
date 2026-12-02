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
                .background(EdgeMeshColors.PureCanvas)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = EdgeMeshColors.CardSurface,
                border = BorderStroke(0.75.dp, EdgeMeshColors.HairlineStroke),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 120.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Camera access required",
                        style = MaterialTheme.typography.titleMedium,
                        color = EdgeMeshColors.TextPrimary,
                    )
                    Text(
                        text = "EdgeMesh uses the camera for live on-device LiteRT INT8 object detection and WebP ROI cropping.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EdgeMeshColors.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EdgeMeshColors.StudioWhite,
                            contentColor = EdgeMeshColors.PureCanvas,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Grant camera access",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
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

                    val selector = when {
                        useFrontCamera && hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                        hasBack -> CameraSelector.DEFAULT_BACK_CAMERA
                        hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                        else -> throw IllegalStateException("No camera lens found on device")
                    }
                    val mirrorFrontFrame = selector == CameraSelector.DEFAULT_FRONT_CAMERA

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

                            val upright = extractUprightRgba(
                                imageProxy = imageProxy,
                                mirrorHorizontally = mirrorFrontFrame,
                            )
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

private fun extractUprightRgba(
    imageProxy: ImageProxy,
    mirrorHorizontally: Boolean = false,
): UprightRgbaFrame {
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

    if (rotation == 0 && !mirrorHorizontally) {
        return UprightRgbaFrame(bytes = rawRgba, width = width, height = height)
    }

    val srcBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    var transformedBitmap: Bitmap? = null
    return try {
        srcBitmap.copyPixelsFromBuffer(ByteBuffer.wrap(rawRgba))
        val matrix = Matrix().apply {
            if (rotation != 0) postRotate(rotation.toFloat())
            if (mirrorHorizontally) postScale(-1f, 1f)
        }
        transformedBitmap = Bitmap.createBitmap(srcBitmap, 0, 0, width, height, matrix, false)
        val outW = transformedBitmap.width
        val outH = transformedBitmap.height
        val outBytes = ByteArray(outW * outH * 4)
        transformedBitmap.copyPixelsToBuffer(ByteBuffer.wrap(outBytes))
        UprightRgbaFrame(bytes = outBytes, width = outW, height = outH)
    } finally {
        transformedBitmap?.let { if (!it.isRecycled && it !== srcBitmap) it.recycle() }
        if (!srcBitmap.isRecycled) srcBitmap.recycle()
    }
}

private const val TAG = "EdgeMeshCameraX"
