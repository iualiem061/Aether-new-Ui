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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
            Modifier.fillMaxWidth().padding(16.dp),
        ) {
            Text(
                text = androidx.compose.ui.res.stringResource(com.aethergui.app.R.string.qr_scan_hint),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(16.dp),
            )
        }
        if (granted) {
            CameraScanner(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                onResult = onResult,
            )
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = androidx.compose.ui.res.stringResource(com.aethergui.app.R.string.camera_permission))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        Text(text = androidx.compose.ui.res.stringResource(com.aethergui.app.R.string.grant))
                    }
                }
            }
        }
        Button(
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            Text(text = androidx.compose.ui.res.stringResource(com.aethergui.app.R.string.close))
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
                    val value = analyze(image, reader)
                    image.close()
                    if (value != null && !done) {
                        done = true
                        ContextCompat.getMainExecutor(view).execute { onResult(value) }
                    }
                }
                provider.unbindAll()
                runCatching {
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
            }, ContextCompat.getMainExecutor(view))
            previewView
        },
    )
}

private fun analyze(image: ImageProxy, reader: MultiFormatReader): String? {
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
    return runCatching {
        val source = PlanarYUVLuminanceSource(rotated, outW, outH, 0, 0, outW, outH, false)
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    }.recoverCatching { reader.reset(); null }.getOrNull()
}
