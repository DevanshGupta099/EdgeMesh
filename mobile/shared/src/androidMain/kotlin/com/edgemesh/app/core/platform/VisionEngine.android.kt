package com.edgemesh.app.core.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.util.Log
import com.edgemesh.app.data.local.BundledModelCatalog
import com.edgemesh.app.domain.model.DetectionBox
import com.edgemesh.app.domain.model.HardwareDelegate
import com.edgemesh.app.domain.model.ModelManifest
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.TensorBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel

class AndroidLiteRtVisionEngine(
    private val context: Context,
) : VisionEngine {

    private val engineMutex = Mutex()

    @Volatile
    override var activeDelegate: HardwareDelegate = HardwareDelegate.CPU
        private set

    @Volatile
    override var lastInferenceDurationMs: Double = 0.0
        private set

    @Volatile
    override var rollingFps: Float = 0f
        private set

    @Volatile
    override var isModelLoaded: Boolean = false
        private set

    private var environment: Environment? = null
    private var compiledModel: CompiledModel? = null
    private var fallbackInterpreter: Interpreter? = null
    private var labels: List<String> = emptyList()

    private var modelSizeBytes: Long = DEFAULT_BUNDLED_MODEL_SIZE
    private var loadedModelKey: String? = null

    private var inputWidth: Int = 320
    private var inputHeight: Int = 320
    private var inputDataType: DataType = DataType.UINT8
    private var signatureKey: String? = null
    private var inputSignatureName: String? = null
    private var outputSignatureMap: OutputSignatureNames? = null

    private var locationsOutputIdx: Int = 0
    private var categoriesOutputIdx: Int = 1
    private var scoresOutputIdx: Int = 2
    private var countOutputIdx: Int = 3
    private var maxDetections: Int = 25

    private var argbPixels: IntArray = IntArray(320 * 320)
    private var rgbByteInput: ByteArray = ByteArray(320 * 320 * 3)
    private var floatInput: FloatArray = FloatArray(320 * 320 * 3)
    private var inputBitmap: Bitmap = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
    private var interpreterInputBuffer: ByteBuffer = ByteBuffer.allocateDirect(320 * 320 * 3)
        .order(ByteOrder.nativeOrder())

    private var compiledInputBuffer: TensorBuffer? = null
    private var compiledOutputBuffers: Map<String, TensorBuffer> = emptyMap()
    private var compiledOutputList: List<TensorBuffer> = emptyList()

    private var lastFrameTimestampNs: Long = 0L
    private var smoothedDurationMs: Double = 0.0

    override suspend fun loadModel(
        manifest: ModelManifest,
        modelPath: String,
        preferredDelegates: List<HardwareDelegate>,
    ) = withContext(Dispatchers.Default) {
        engineMutex.withLock {
            val resolvedPath = resolveExistingModelPath(modelPath)
            val fallbackChain = buildDelegateChain(preferredDelegates)
            val currentSignature = "$resolvedPath|${fallbackChain.joinToString(",") { it.name }}"
            if (isModelLoaded && loadedModelKey == currentSignature) {
                return@withContext
            }

            releaseRuntimeLocked()
            if (labels.isEmpty()) {
                labels = loadLabelsFromAssets()
            }

            val (mappedBuffer, byteLength, assetNameOrNull) = mapModelBuffer(resolvedPath)
            modelSizeBytes = byteLength

            inspectModelMetadata(mappedBuffer)
            allocateScratchBuffersLocked()

            var chosenDelegate: HardwareDelegate? = null
            var createdCompiled: CompiledModel? = null
            var createdInterpreter: Interpreter? = null

            val env = environment ?: runCatching { Environment.create(context) }
                .onFailure { Log.w(TAG, "LiteRT Environment init failed: ${it.message}") }
                .getOrNull()
                ?.also { environment = it }

            val availableAccelerators = env?.let {
                runCatching { it.getAvailableAccelerators() }.getOrDefault(emptySet())
            } ?: emptySet()

            if (env != null) {
                for (candidate in fallbackChain) {
                    val accelerator = candidate.toLiteRtAccelerator()
                    if (candidate != HardwareDelegate.CPU && accelerator !in availableAccelerators) {
                        Log.d(TAG, "Delegate $candidate not reported by LiteRT Environment ($availableAccelerators); trying next.")
                        continue
                    }
                    val attempt = runCatching {
                        val options = CompiledModel.Options(accelerator).apply {
                            if (candidate != HardwareDelegate.CPU) {
                                disableAutoFallbackToCpu()
                            } else {
                                cpuOptions = CompiledModel.CpuOptions(numThreads = 4)
                            }
                        }
                        val model = if (assetNameOrNull != null) {
                            CompiledModel.create(context.assets, assetNameOrNull, options, env)
                        } else {
                            CompiledModel.create(resolvedPath, options, env)
                        }
                        prepareCompiledBuffersAndSmokeTest(model)
                        model
                    }
                    if (attempt.isSuccess) {
                        createdCompiled = attempt.getOrThrow()
                        chosenDelegate = candidate
                        Log.i(TAG, "Loaded LiteRT CompiledModel on delegate=$candidate ($resolvedPath)")
                        break
                    } else {
                        Log.w(
                            TAG,
                            "LiteRT delegate $candidate unavailable for $resolvedPath: ${attempt.exceptionOrNull()?.message}",
                        )
                    }
                }
            }

            if (createdCompiled == null) {
                val options = Interpreter.Options().apply {
                    setNumThreads(4)
                    setUseXNNPACK(true)
                }
                createdInterpreter = Interpreter(mappedBuffer, options)
                chosenDelegate = HardwareDelegate.CPU
                Log.i(TAG, "Loaded LiteRT Interpreter XNNPACK CPU fallback ($resolvedPath)")
            }

            compiledModel = createdCompiled
            fallbackInterpreter = createdInterpreter
            activeDelegate = chosenDelegate ?: HardwareDelegate.CPU
            loadedModelKey = currentSignature
            isModelLoaded = true
        }
    }

    override suspend fun analyzeFrame(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
    ): List<DetectionBox> = withContext(Dispatchers.Default) {
        engineMutex.withLock {
            if (!isModelLoaded) {
                return@withLock emptyList()
            }

            val startNs = System.nanoTime()
            prepareInputFromFrameBytesLocked(
                frameBytes = frameBytes,
                width = width,
                height = height,
                rotationDegrees = rotationDegrees,
            )

            val rawOutputs = runInferenceLocked()
            val endNs = System.nanoTime()
            val durationMs = (endNs - startNs) / 1_000_000.0
            recordInferenceMetricsLocked(durationMs = durationMs, nowNs = endNs)

            LiteRtDetectionParser.parseDetections(
                locations = rawOutputs.locations,
                classIds = rawOutputs.classIds,
                scores = rawOutputs.scores,
                count = rawOutputs.count,
                labels = labels,
                minConfidence = DEFAULT_MIN_CONFIDENCE,
                rotationDegrees = 0,
            )
        }
    }

    override suspend fun validateModelCandidate(
        manifest: ModelManifest,
        candidatePath: String,
    ): Boolean = withContext(Dispatchers.Default) {
        runCatching {
            val (mappedBuffer, byteLength, _) = mapModelBuffer(candidatePath)
            require(byteLength > 0L) { "Candidate model file is empty: $candidatePath" }
            Interpreter(mappedBuffer, Interpreter.Options().setNumThreads(2)).use { probe ->
                val inTensor = probe.getInputTensor(0)
                val inShape = inTensor.shape()
                require(inShape.size >= 3) { "Unexpected input shape: ${inShape.contentToString()}" }
                val outCount = probe.outputTensorCount
                require(outCount >= 4) { "Unexpected output tensor count: $outCount" }

                val probeInput = ByteBuffer.allocateDirect(inTensor.numBytes()).order(ByteOrder.nativeOrder())
                val outputs = HashMap<Int, Any>(outCount)
                for (idx in 0 until outCount) {
                    val outTensor = probe.getOutputTensor(idx)
                    val outBuffer = ByteBuffer.allocateDirect(outTensor.numBytes()).order(ByteOrder.nativeOrder())
                    outputs[idx] = outBuffer
                }
                probe.runForMultipleInputsOutputs(arrayOf(probeInput), outputs)
            }
            true
        }.onFailure { err ->
            Log.w(TAG, "OTA candidate dry-run smoke test failed for ${manifest.id}: ${err.message}")
        }.getOrDefault(false)
    }

    override suspend fun runBenchmark(
        iterations: Int,
        warmup: Int,
    ): BenchmarkResult = withContext(Dispatchers.Default) {
        val safeIterations = iterations.coerceAtLeast(1)
        val safeWarmup = warmup.coerceAtLeast(0)

        if (!isModelLoaded) {
            loadModel(
                manifest = ModelManifest(
                    id = "logistics-v1.0.0-int8",
                    domainPack = com.edgemesh.app.domain.model.DomainPack.LOGISTICS,
                    semver = "v1.0.0",
                    quantizationType = "INT8",
                    fileSizeBytes = modelSizeBytes,
                    sha256Hash = "",
                    downloadUrl = "",
                    canaryCohortPercent = 100,
                    localFilePath = DEFAULT_BUNDLED_ASSET_URI,
                ),
                modelPath = DEFAULT_BUNDLED_ASSET_URI,
                preferredDelegates = HardwareDelegate.entries,
            )
        }

        engineMutex.withLock {
            val requested = HardwareDelegate.entries.firstOrNull {
                loadedModelKey?.contains("|${it.name}") == true
            } ?: activeDelegate

            val syntheticWidth = inputWidth.coerceAtLeast(64)
            val syntheticHeight = inputHeight.coerceAtLeast(64)
            val syntheticRgba = createSyntheticBenchmarkRgba(syntheticWidth, syntheticHeight)
            prepareInputFromFrameBytesLocked(
                frameBytes = syntheticRgba,
                width = syntheticWidth,
                height = syntheticHeight,
                rotationDegrees = 0,
            )

            repeat(safeWarmup) {
                runInferenceLocked()
            }

            val durationsMs = ArrayList<Double>(safeIterations)
            repeat(safeIterations) {
                val startNs = System.nanoTime()
                runInferenceLocked()
                val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                durationsMs.add(elapsedMs)
            }

            val avgLast = durationsMs.lastOrNull() ?: 0.0
            recordInferenceMetricsLocked(durationMs = avgLast, nowNs = System.nanoTime())

            LiteRtDetectionParser.computeBenchmarkStats(
                durationsMs = durationsMs,
                requestedDelegate = requested,
                resolvedDelegate = activeDelegate,
                modelSizeBytes = modelSizeBytes,
                warmupIterations = safeWarmup,
            )
        }
    }

    override fun close() {
        releaseRuntimeLocked()
        runCatching { environment?.close() }
        environment = null
        isModelLoaded = false
        loadedModelKey = null
    }

    private fun releaseRuntimeLocked() {
        compiledInputBuffer?.let { runCatching { it.close() } }
        compiledInputBuffer = null
        compiledOutputBuffers.values.forEach { buf -> runCatching { buf.close() } }
        compiledOutputBuffers = emptyMap()
        compiledOutputList.forEach { buf -> runCatching { buf.close() } }
        compiledOutputList = emptyList()
        runCatching { compiledModel?.close() }
        compiledModel = null
        runCatching { fallbackInterpreter?.close() }
        fallbackInterpreter = null
    }

    private fun resolveExistingModelPath(requestedPath: String): String {
        val trimmed = requestedPath.trim()
        if (trimmed.startsWith(ASSET_PREFIX)) {
            return trimmed
        }
        val file = File(trimmed)
        if (file.exists() && file.isFile) {
            return file.absolutePath
        }
        return DEFAULT_BUNDLED_ASSET_URI
    }

    private fun mapModelBuffer(modelPath: String): Triple<MappedByteBuffer, Long, String?> {
        if (modelPath.startsWith(ASSET_PREFIX)) {
            val assetName = modelPath.removePrefix(ASSET_PREFIX)
            context.assets.openFd(assetName).use { afd ->
                FileInputStream(afd.fileDescriptor).use { input ->
                    val mapped = input.channel.map(
                        FileChannel.MapMode.READ_ONLY,
                        afd.startOffset,
                        afd.declaredLength,
                    )
                    return Triple(mapped, afd.declaredLength, assetName)
                }
            }
        }
        val file = File(modelPath)
        FileInputStream(file).use { input ->
            val mapped = input.channel.map(FileChannel.MapMode.READ_ONLY, 0L, file.length())
            return Triple(mapped, file.length(), null)
        }
    }

    private fun inspectModelMetadata(mappedBuffer: MappedByteBuffer) {
        mappedBuffer.rewind()
        Interpreter(mappedBuffer, Interpreter.Options().setNumThreads(1)).use { probe ->
            val inTensor = probe.getInputTensor(0)
            val inShape = inTensor.shape()
            if (inShape.size >= 3) {
                inputHeight = inShape[1].coerceAtLeast(1)
                inputWidth = inShape[2].coerceAtLeast(1)
            }
            inputDataType = inTensor.dataType()

            val sigKeys = probe.signatureKeys
            val sig = sigKeys.firstOrNull()
            signatureKey = sig
            inputSignatureName = sig?.let { probe.getSignatureInputs(it).firstOrNull() }
            val sigOutputs = sig?.let { probe.getSignatureOutputs(it).toList() }.orEmpty()

            if (sigOutputs.isNotEmpty()) {
                val locName = sigOutputs.firstOrNull { it.contains("location", ignoreCase = true) }
                val catName = sigOutputs.firstOrNull {
                    it.contains("categor", ignoreCase = true) || it.contains("class", ignoreCase = true)
                }
                val scoreName = sigOutputs.firstOrNull { it.contains("score", ignoreCase = true) }
                val countName = sigOutputs.firstOrNull {
                    it.contains("number", ignoreCase = true) || it.contains("count", ignoreCase = true)
                }
                outputSignatureMap = if (locName != null && catName != null && scoreName != null && countName != null) {
                    OutputSignatureNames(
                        locations = locName,
                        categories = catName,
                        scores = scoreName,
                        count = countName,
                    )
                } else {
                    null
                }
            } else {
                outputSignatureMap = null
            }

            val outputCount = probe.outputTensorCount
            Log.i(
                TAG,
                "Model metadata: input=${inputWidth}x${inputHeight} $inputDataType, outputs=$outputCount, sig=$sig, sigOutputs=$sigOutputs",
            )
            var locIdx = -1
            var cntIdx = -1
            val listIndices = mutableListOf<Int>()
            for (i in 0 until outputCount) {
                val tensor = probe.getOutputTensor(i)
                val shape = tensor.shape()
                if (shape.size == 3 && shape.last() == 4) {
                    locIdx = i
                    maxDetections = shape[1].coerceAtLeast(1)
                } else if (shape.size == 1 && shape[0] == 1) {
                    cntIdx = i
                } else if (shape.size == 2) {
                    listIndices.add(i)
                }
            }

            locationsOutputIdx = if (locIdx >= 0) locIdx else 0
            countOutputIdx = if (cntIdx >= 0) cntIdx else (outputCount - 1).coerceAtLeast(0)
            if (listIndices.size >= 2) {
                val firstName = probe.getOutputTensor(listIndices[0]).name().lowercase()
                val secondName = probe.getOutputTensor(listIndices[1]).name().lowercase()
                when {
                    firstName.contains("score") -> {
                        scoresOutputIdx = listIndices[0]
                        categoriesOutputIdx = listIndices[1]
                    }
                    secondName.contains("score") -> {
                        categoriesOutputIdx = listIndices[0]
                        scoresOutputIdx = listIndices[1]
                    }
                    else -> {
                        // Standard MediaPipe / EfficientDet-Lite0 output order:
                        // 0: locations [1,25,4], 1: categories [1,25], 2: scores [1,25], 3: count [1]
                        categoriesOutputIdx = listIndices[0]
                        scoresOutputIdx = listIndices[1]
                    }
                }
            }
        }
        mappedBuffer.rewind()
    }

    private fun allocateScratchBuffersLocked() {
        val pixelCount = inputWidth * inputHeight
        argbPixels = IntArray(pixelCount)
        rgbByteInput = ByteArray(pixelCount * 3)
        floatInput = FloatArray(pixelCount * 3)
        if (inputBitmap.width != inputWidth || inputBitmap.height != inputHeight) {
            inputBitmap.recycle()
            inputBitmap = Bitmap.createBitmap(inputWidth, inputHeight, Bitmap.Config.ARGB_8888)
        }
        val bytesPerChannel = if (inputDataType == DataType.FLOAT32) 4 else 1
        interpreterInputBuffer = ByteBuffer.allocateDirect(pixelCount * 3 * bytesPerChannel)
            .order(ByteOrder.nativeOrder())
    }

    private fun prepareCompiledBuffersAndSmokeTest(model: CompiledModel) {
        val sig = signatureKey
        val inName = inputSignatureName
        val outNames = outputSignatureMap

        if (sig != null && inName != null && outNames != null) {
            val inBuf = model.createInputBuffer(inName, sig)
            val outMap = mapOf(
                outNames.locations to model.createOutputBuffer(outNames.locations, sig),
                outNames.categories to model.createOutputBuffer(outNames.categories, sig),
                outNames.scores to model.createOutputBuffer(outNames.scores, sig),
                outNames.count to model.createOutputBuffer(outNames.count, sig),
            )
            writeCompiledInputBuffer(inBuf)
            model.run(mapOf(inName to inBuf), outMap, sig)
            compiledInputBuffer = inBuf
            compiledOutputBuffers = outMap
            compiledOutputList = emptyList()
        } else {
            val inputs = model.createInputBuffers(0)
            val outputs = model.createOutputBuffers(0)
            require(inputs.isNotEmpty() && outputs.size >= 4) {
                "Unexpected CompiledModel IO counts: inputs=${inputs.size}, outputs=${outputs.size}"
            }
            val inBuf = inputs.first()
            writeCompiledInputBuffer(inBuf)
            model.run(inputs, outputs, 0)
            compiledInputBuffer = inBuf
            compiledOutputBuffers = emptyMap()
            compiledOutputList = outputs
        }
        Log.i(
            TAG,
            "Prepared CompiledModel buffers: outMap=${compiledOutputBuffers.size}, outList=${compiledOutputList.size}",
        )
    }

    private fun writeCompiledInputBuffer(buffer: TensorBuffer) {
        when (inputDataType) {
            DataType.FLOAT32 -> buffer.writeFloat(floatInput)
            else -> buffer.writeInt8(rgbByteInput)
        }
    }

    private fun prepareInputFromFrameBytesLocked(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
    ) {
        val srcBitmap = decodeFrameBitmap(frameBytes, width, height) ?: return
        try {
            val canvas = Canvas(inputBitmap)
            val matrix = Matrix()
            val normalizedRot = ((rotationDegrees % 360) + 360) % 360
            val postW = if (normalizedRot == 90 || normalizedRot == 270) srcBitmap.height else srcBitmap.width
            val postH = if (normalizedRot == 90 || normalizedRot == 270) srcBitmap.width else srcBitmap.height

            matrix.postTranslate(-srcBitmap.width / 2f, -srcBitmap.height / 2f)
            if (normalizedRot != 0) {
                matrix.postRotate(normalizedRot.toFloat())
            }
            matrix.postScale(
                inputWidth.toFloat() / postW.coerceAtLeast(1),
                inputHeight.toFloat() / postH.coerceAtLeast(1),
            )
            matrix.postTranslate(inputWidth / 2f, inputHeight / 2f)

            canvas.drawBitmap(srcBitmap, matrix, RESIZE_PAINT)
        } finally {
            if (srcBitmap !== inputBitmap) {
                srcBitmap.recycle()
            }
        }

        inputBitmap.getPixels(argbPixels, 0, inputWidth, 0, 0, inputWidth, inputHeight)
        if (inputDataType == DataType.FLOAT32) {
            var floatIdx = 0
            for (pixel in argbPixels) {
                floatInput[floatIdx++] = ((pixel shr 16) and 0xFF) / 255f
                floatInput[floatIdx++] = ((pixel shr 8) and 0xFF) / 255f
                floatInput[floatIdx++] = (pixel and 0xFF) / 255f
            }
        } else {
            val int8Bias = if (inputDataType == DataType.INT8) 128 else 0
            var byteIdx = 0
            for (pixel in argbPixels) {
                rgbByteInput[byteIdx++] = (((pixel shr 16) and 0xFF) - int8Bias).toByte()
                rgbByteInput[byteIdx++] = (((pixel shr 8) and 0xFF) - int8Bias).toByte()
                rgbByteInput[byteIdx++] = ((pixel and 0xFF) - int8Bias).toByte()
            }
        }
    }

    private fun decodeFrameBitmap(
        frameBytes: ByteArray,
        width: Int,
        height: Int,
    ): Bitmap? {
        if (width > 0 && height > 0 && frameBytes.size == width * height * 4) {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(frameBytes))
            return bitmap
        }
        return decodeOrientedBitmap(frameBytes)
    }

    private fun runInferenceLocked(): RawDetectionTensors {
        val model = compiledModel
        val inBuf = compiledInputBuffer
        val sig = signatureKey
        val inName = inputSignatureName
        val outNames = outputSignatureMap

        if (model != null && inBuf != null) {
            writeCompiledInputBuffer(inBuf)
            if (sig != null && inName != null && outNames != null && compiledOutputBuffers.isNotEmpty()) {
                model.run(mapOf(inName to inBuf), compiledOutputBuffers, sig)
                val locations = compiledOutputBuffers.getValue(outNames.locations).readFloat()
                val categories = compiledOutputBuffers.getValue(outNames.categories).readFloat()
                val scores = compiledOutputBuffers.getValue(outNames.scores).readFloat()
                val countArr = compiledOutputBuffers.getValue(outNames.count).readFloat()
                val count = countArr.firstOrNull()?.toInt()?.coerceIn(0, maxDetections) ?: maxDetections
                return RawDetectionTensors(
                    locations = locations,
                    classIds = categories,
                    scores = scores,
                    count = count,
                )
            } else if (compiledOutputList.size >= 4) {
                model.run(listOf(inBuf), compiledOutputList, 0)
                val locations = compiledOutputList[locationsOutputIdx].readFloat()
                val categories = compiledOutputList[categoriesOutputIdx].readFloat()
                val scores = compiledOutputList[scoresOutputIdx].readFloat()
                val countArr = compiledOutputList[countOutputIdx].readFloat()
                val count = countArr.firstOrNull()?.toInt()?.coerceIn(0, maxDetections) ?: maxDetections
                return RawDetectionTensors(
                    locations = locations,
                    classIds = categories,
                    scores = scores,
                    count = count,
                )
            }
        }

        val interpreter = requireNotNull(fallbackInterpreter) {
            "No LiteRT runtime initialized."
        }
        interpreterInputBuffer.rewind()
        if (inputDataType == DataType.FLOAT32) {
            interpreterInputBuffer.asFloatBuffer().put(floatInput)
        } else {
            interpreterInputBuffer.put(rgbByteInput)
        }
        interpreterInputBuffer.rewind()

        val locationsArray = Array(1) { Array(maxDetections) { FloatArray(4) } }
        val categoriesArray = Array(1) { FloatArray(maxDetections) }
        val scoresArray = Array(1) { FloatArray(maxDetections) }
        val countArray = FloatArray(1)

        val outputMap = mapOf(
            locationsOutputIdx to locationsArray,
            categoriesOutputIdx to categoriesArray,
            scoresOutputIdx to scoresArray,
            countOutputIdx to countArray,
        )
        interpreter.runForMultipleInputsOutputs(arrayOf(interpreterInputBuffer), outputMap)

        val flatLocations = FloatArray(maxDetections * 4)
        for (i in 0 until maxDetections) {
            val base = i * 4
            val box = locationsArray[0][i]
            flatLocations[base] = box[0]
            flatLocations[base + 1] = box[1]
            flatLocations[base + 2] = box[2]
            flatLocations[base + 3] = box[3]
        }
        val count = countArray[0].toInt().coerceIn(0, maxDetections)
        return RawDetectionTensors(
            locations = flatLocations,
            classIds = categoriesArray[0],
            scores = scoresArray[0],
            count = count,
        )
    }

    private fun recordInferenceMetricsLocked(durationMs: Double, nowNs: Long) {
        lastInferenceDurationMs = durationMs
        smoothedDurationMs = if (smoothedDurationMs <= 0.0) {
            durationMs
        } else {
            smoothedDurationMs * 0.7 + durationMs * 0.3
        }
        val instantFps = if (lastFrameTimestampNs > 0L && nowNs > lastFrameTimestampNs) {
            val deltaMs = (nowNs - lastFrameTimestampNs) / 1_000_000.0
            if (deltaMs in 1.0..2000.0) {
                (1000.0 / deltaMs).toFloat()
            } else {
                (1000.0 / smoothedDurationMs.coerceAtLeast(1.0)).toFloat()
            }
        } else {
            (1000.0 / smoothedDurationMs.coerceAtLeast(1.0)).toFloat()
        }
        lastFrameTimestampNs = nowNs
        rollingFps = if (rollingFps <= 0f) {
            instantFps
        } else {
            rollingFps * 0.7f + instantFps * 0.3f
        }
    }

    private fun loadLabelsFromAssets(): List<String> = runCatching {
        context.assets.open(LABELS_ASSET_NAME).bufferedReader().useLines { lines ->
            lines.map { it.trim() }.toList()
        }
    }.getOrDefault(emptyList())

    private fun buildDelegateChain(preferred: List<HardwareDelegate>): List<HardwareDelegate> {
        val ordered = LinkedHashSet<HardwareDelegate>(preferred)
        ordered.add(HardwareDelegate.CPU)
        return ordered.toList()
    }

    private fun HardwareDelegate.toLiteRtAccelerator(): Accelerator = when (this) {
        HardwareDelegate.NPU -> Accelerator.NPU
        HardwareDelegate.GPU -> Accelerator.GPU
        HardwareDelegate.CPU -> Accelerator.CPU
    }

    private fun createSyntheticBenchmarkRgba(w: Int, h: Int): ByteArray {
        val bytes = ByteArray(w * h * 4)
        var idx = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val inBox = x in (w / 4)..(3 * w / 4) && y in (h / 4)..(3 * h / 4)
                val r = if (inBox) 210 else ((x * 255) / w)
                val g = if (inBox) 140 else ((y * 255) / h)
                val b = if (inBox) 65 else 42
                bytes[idx++] = r.toByte()
                bytes[idx++] = g.toByte()
                bytes[idx++] = b.toByte()
                bytes[idx++] = 0xFF.toByte()
            }
        }
        return bytes
    }

    private data class OutputSignatureNames(
        val locations: String,
        val categories: String,
        val scores: String,
        val count: String,
    )

    private class RawDetectionTensors(
        val locations: FloatArray,
        val classIds: FloatArray,
        val scores: FloatArray,
        val count: Int,
    )

    companion object {
        private const val TAG = "EdgeMeshLiteRT"
        private const val ASSET_PREFIX = "asset://"
        const val DEFAULT_BUNDLED_ASSET_URI = BundledModelCatalog.DEFAULT_BUNDLED_ASSET_URI
        private const val LABELS_ASSET_NAME = "models/labels.txt"
        private const val DEFAULT_BUNDLED_MODEL_SIZE = BundledModelCatalog.DEFAULT_BUNDLED_MODEL_SIZE_BYTES
        private const val DEFAULT_MIN_CONFIDENCE = 0.15f
        private val RESIZE_PAINT = Paint(Paint.FILTER_BITMAP_FLAG)
    }
}

actual fun createPlatformVisionEngine(): VisionEngine =
    AndroidLiteRtVisionEngine(AndroidContextHolder.requireAppContext())
