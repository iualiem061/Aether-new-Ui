package com.aethergui.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.aethergui.app.ui.motion.rememberCappedBreath
import com.aethergui.app.ui.motion.rememberCappedPhase
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.softAppear
import com.aethergui.app.ui.motion.softPressed
import java.util.concurrent.Executors

/** Camera QR scanner built on CameraX + zxing core (no external scanner app). */
@Composable
fun QrScanScreen(
    onResult: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted = it }

    LaunchedEffect(Unit) {
        if (!granted) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    Column(Modifier.fillMaxSize()) {
        Card(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp),
            colors = androidx.compose.material3.CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp).softAppear(rise = 10.dp),
        ) {
            Text(
                text = androidx.compose.ui.res.stringResource(com.aethergui.app.R.string.qr_scan_hint),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp),
            )
        }
        if (granted) {
            // v1.0.25: the scanner now LOOKS alive - corner brackets that
            // breathe around the scan window and a light line sweeping it,
            // the detail pass the user asked for across every page.
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp)
                    .softAppear(delayMillis = 40, rise = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp)),
                ) {
                    CameraScanner(Modifier.matchParentSize(), onResult = onResult)
                    ScanFrameOverlay(Modifier.matchParentSize())
                }
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = androidx.compose.ui.res.stringResource(com.aethergui.app.R.string.camera_permission), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                    val grantInteraction = remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    }
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        interactionSource = grantInteraction,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                        modifier = Modifier.padding(top = 12.dp)
                            .softPressed(grantInteraction, pressedScale = 0.96f),
                    ) {
                        Text(text = androidx.compose.ui.res.stringResource(com.aethergui.app.R.string.grant))
                    }
                }
            }
        }
        val closeInteraction = remember {
            androidx.compose.foundation.interaction.MutableInteractionSource()
        }
        Button(
            onClick = onDismiss,
            interactionSource = closeInteraction,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.onSurface,
                contentColor = MaterialTheme.colorScheme.background,
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp)
                .heightIn(min = 56.dp)
                .softAppear(delayMillis = 60, rise = 10.dp)
                .softPressed(closeInteraction, pressedScale = 0.97f),
        ) {
            Text(text = androidx.compose.ui.res.stringResource(com.aethergui.app.R.string.close))
        }
    }
}

/** v1.0.25: breathing corner brackets + the sweeping scan line over the
 *  live camera preview - frozen to one calm frame under reduced motion. */
@Composable
private fun ScanFrameOverlay(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val reduced = rememberReducedMotion()
    // v1.1.6: frame-capped ambient clock - the same sweep and breath at a
    // fraction of the per-second draw work.
    val sweep = if (reduced) 0f else rememberCappedPhase(2_400)
    val cornerBreath = if (reduced) 0.86f else 0.86f + 0.14f * rememberCappedBreath(1_800)
    val alpha by animateFloatAsState(if (reduced) 0.7f else 0.9f, label = "qr-alpha")
    Canvas(modifier) {
        val inset = size.minDimension * 0.06f
        val frame = Size(size.width - inset * 2, size.height - inset * 2)
        val cornerLen = frame.minDimension * 0.18f * cornerBreath
        val stroke = 3.dp.toPx()
        val positions = listOf(
            Offset(inset, inset) to Offset(1f, 1f),
            Offset(inset + frame.width, inset) to Offset(-1f, 1f),
            Offset(inset, inset + frame.height) to Offset(1f, -1f),
            Offset(inset + frame.width, inset + frame.height) to Offset(-1f, -1f),
        )
        positions.forEach { (corner, dir) ->
            drawLine(
                color = accent.copy(alpha = alpha),
                start = corner,
                end = Offset(corner.x + cornerLen * dir.x, corner.y),
                strokeWidth = stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            drawLine(
                color = accent.copy(alpha = alpha),
                start = corner,
                end = Offset(corner.x, corner.y + cornerLen * dir.y),
                strokeWidth = stroke,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
        // The sweep line, travelling top -> bottom -> top with soft ends.
        if (!reduced) {
            val pingPong = if (sweep < 0.5f) sweep * 2f else (1f - sweep) * 2f
            val y = inset + frame.height * (0.06f + 0.88f * pingPong)
            drawRoundRect(
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to accent.copy(alpha = 0f),
                    0.5f to accent.copy(alpha = 0.55f * alpha),
                    1f to accent.copy(alpha = 0f),
                    startY = y - 10.dp.toPx(),
                    endY = y + 10.dp.toPx(),
                ),
                size = Size(frame.width, 3.dp.toPx()),
                topLeft = Offset(inset, y),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
private fun CameraScanner(
    modifier: Modifier = Modifier,
    onResult: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var done by remember { mutableStateOf(false) }
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    AndroidView(
        modifier = modifier.aspectRatio(1f),
        factory = { view ->
            val previewView = PreviewView(view)
            val providerFuture = ProcessCameraProvider.getInstance(view)
            providerFuture.addListener({
                // v1.1.1: the provider future is guarded - the camera service
                // can be wedged/unavailable right after MIUI's own camera app
                // used it (or under heavy trim); providerFuture.get() then
                // throws ExecutionException on this main-thread listener and
                // the old code force-closed the app. The screen now stays up
                // and simply keeps the manual-paste path alive.
                runCatching {
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val reader = MultiFormatReader().apply {
                        setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { image ->
                        // v1.1.1: the WHOLE analyzer body is guarded - an
                        // exception on this executor thread used to reach the
                        // default uncaught handler (process exit). The frame
                        // is closed no matter what, so the camera never wedges.
                        val value: String? = try {
                            analyze(image, reader)
                        } catch (_: Throwable) {
                            null
                        }
                        runCatching { image.close() }
                        val hit = value
                        if (hit != null && !done) {
                            done = true
                            ContextCompat.getMainExecutor(view).execute { onResult(hit) }
                        }
                    }
                    runCatching { provider.unbindAll() }
                    runCatching {
                        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    }
                }.onFailure {
                    runCatching { com.aethergui.app.core.CrashGuard.record("qr-camera", it) }
                }
            }, ContextCompat.getMainExecutor(view))
            previewView
        },
    )
}

private fun analyze(image: ImageProxy, reader: MultiFormatReader): String? {
    // v1.1.1: plane/buffer reads guarded - a closed image or an empty-plane
    // frame (camera HAL edge cases) returns "no code" instead of throwing on
    // the analyzer executor.
    return runCatching {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val w = image.width
        val h = image.height
        val rotation = image.imageInfo.rotationDegrees
        val outW: Int
        val outH: Int
        val rotated: ByteArray
        when (rotation) {
            90 -> {
                outW = h; outH = w
                rotated = ByteArray(bytes.size)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        // 90 degrees clockwise: (x, y) -> (x2 = h-1-y, y2 = x)
                        rotated[x * h + (h - 1 - y)] = bytes[y * w + x]
                    }
                }
            }
            270 -> {
                outW = h; outH = w
                rotated = ByteArray(bytes.size)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        // 270 degrees: (x, y) -> (x2 = y, y2 = w-1-x)
                        rotated[(w - 1 - x) * h + y] = bytes[y * w + x]
                    }
                }
            }
            180 -> {
                outW = w; outH = h
                rotated = ByteArray(bytes.size)
                for (i in bytes.indices) rotated[i] = bytes[bytes.size - 1 - i]
            }
            else -> {
                outW = w; outH = h
                rotated = bytes
            }
        }
        val source = PlanarYUVLuminanceSource(rotated, outW, outH, 0, 0, outW, outH, false)
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    }.recoverCatching { reader.reset(); null }.getOrNull()
}
