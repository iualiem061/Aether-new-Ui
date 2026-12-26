package com.aethergui.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.aethergui.app.core.Countries

/**
 * A country flag rendered from the bundled SVG asset (assets/flags/<cc>.svg)
 * through the shared Coil image loader, which registers the SVG decoder in
 * [com.aethergui.app.App]. Size it from the caller, typically 24x18dp (3:2).
 * Anything that is not a two-letter code draws the neutral seat only.
 */
@Composable
fun Flag(code: String, modifier: Modifier = Modifier, contentDescription: String? = null) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (Countries.hasFlag(code)) {
            val context = LocalContext.current
            val request = remember(code) {
                ImageRequest.Builder(context)
                    .data("file:///android_asset/flags/${code.trim().lowercase()}.svg")
                    .size(96)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription ?: code,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
