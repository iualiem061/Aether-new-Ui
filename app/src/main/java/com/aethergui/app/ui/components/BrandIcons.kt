package com.aethergui.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Standard brand glyphs (v1.0.11): Telegram's paper-plane roundel,
 * Instagram's rounded-square camera mark, and GitHub's octocat silhouette.
 * Drawn as tintable vectors so they sit in any colour scheme; the geometry
 * follows each brand's well-known mark, at 24x24.
 */

private fun brandVector(name: String, builder: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(builder).build()

/** Telegram: the white plane inside a filled circle (the classic roundel). */
val TelegramIcon: ImageVector by lazy {
    brandVector("TelegramBrand") {
        addPath(
            pathData = addPathNodes(
                "M12,0C5.373,0 0,5.373 0,12s5.373,12 12,12 12,-5.373 12,-12S18.627,0 12,0zM17.576,7.226c0.1,-0.002 0.321,0.023 0.465,0.14 0.086,0.07 0.139,0.171 0.155,0.266 0.016,0.093 0.036,0.306 0.02,0.472 -0.18,1.898 -0.962,6.502 -1.36,8.627 -0.168,0.9 -0.499,1.201 -0.82,1.23 -0.696,0.065 -1.225,-0.46 -1.9,-0.902 -1.056,-0.693 -1.653,-1.124 -2.678,-1.8 -1.185,-0.78 -0.417,-1.21 0.258,-1.91 0.177,-0.184 3.247,-2.977 3.307,-3.23 0.007,-0.032 0.014,-0.15 -0.056,-0.212s-0.174,-0.041 -0.249,-0.024c-0.106,0.024 -1.793,1.14 -5.061,3.345 -0.48,0.33 -0.913,0.49 -1.302,0.48 -0.428,-0.008 -1.252,-0.241 -1.865,-0.44 -0.752,-0.245 -1.349,-0.374 -1.297,-0.789 0.027,-0.216 0.325,-0.437 0.893,-0.663 3.498,-1.524 5.83,-2.533 6.998,-3.028 3.332,-1.386 4.025,-1.627 4.476,-1.635z"
            ),
            fill = SolidColor(Color.Black),
        )
    }
}

/** Instagram: the outline camera - rounded square, lens circle, flash dot. */
val InstagramIcon: ImageVector by lazy {
    brandVector("InstagramBrand") {
        addPath(
            pathData = addPathNodes(
                "M7.75,2.5h8.5c2.9,0 5.25,2.35 5.25,5.25v8.5c0,2.9 -2.35,5.25 -5.25,5.25h-8.5c-2.9,0 -5.25,-2.35 -5.25,-5.25v-8.5c0,-2.9 2.35,-5.25 5.25,-5.25z"
            ),
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            pathData = addPathNodes(
                "M12,7.25a4.75,4.75 0,1 0,0 9.5a4.75,4.75 0,1 0,0 -9.5z"
            ),
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
        addPath(
            pathData = addPathNodes("M17.75,6.25m-1.25,0a1.25,1.25 0,1 1,2.5 0a1.25,1.25 0,1 1,-2.5 0"),
            fill = SolidColor(Color.Black),
        )
    }
}

/** GitHub: the octocat silhouette mark, as used on github.com. */
val GithubIcon: ImageVector by lazy {
    brandVector("GithubBrand") {
        addPath(
            pathData = addPathNodes(
                "M12,0.297c-6.63,0 -12,5.373 -12,12 0,5.303 3.438,9.8 8.205,11.385 0.6,0.113 0.82,-0.258 0.82,-0.577 0,-0.285 -0.01,-1.04 -0.015,-2.04 -3.338,0.724 -4.042,-1.61 -4.042,-1.61 -0.546,-1.387 -1.333,-1.756 -1.333,-1.756 -1.089,-0.745 0.083,-0.73 0.083,-0.73 1.205,0.084 1.838,1.236 1.838,1.236 1.07,1.835 2.809,1.305 3.495,0.998 0.108,-0.776 0.417,-1.305 0.76,-1.605 -2.665,-0.3 -5.466,-1.332 -5.466,-5.93 0,-1.31 0.465,-2.38 1.235,-3.22 -0.135,-0.303 -0.54,-1.523 0.105,-3.176 0,0 1.005,-0.322 3.3,1.23 0.96,-0.267 1.98,-0.399 3,-0.405 1.02,0.006 2.04,0.138 3,0.405 2.28,-1.552 3.285,-1.23 3.285,-1.23 0.645,1.653 0.24,2.873 0.12,3.176 0.765,0.84 1.23,1.91 1.23,3.22 0,4.61 -2.805,5.625 -5.475,5.92 0.42,0.36 0.81,1.096 0.81,2.22 0,1.606 -0.015,2.896 -0.015,3.286 0,0.315 0.21,0.69 0.825,0.57 4.765,-1.585 8.2,-6.082 8.2,-11.385 0,-6.627 -5.373,-12 -12,-12z"
            ),
            fill = SolidColor(Color.Black),
        )
    }
}
