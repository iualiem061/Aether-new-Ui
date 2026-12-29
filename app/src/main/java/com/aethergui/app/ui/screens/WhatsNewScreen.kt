package com.aethergui.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aethergui.app.R
import com.aethergui.app.core.WhatsNew
import com.aethergui.app.ui.components.PremiumHairline
import com.aethergui.app.ui.components.PremiumTick
import com.aethergui.app.ui.components.premiumEdge
import com.aethergui.app.ui.components.premiumSheenOnce

/**
 * What's New (priority 7): a clean, premium release-notes screen.
 *
 * Pure renderer over [WhatsNew.entries] - newest first, the unreleased
 * round clearly labelled as not released yet, then v1.2.6. One language
 * at a time, picked from the active locale (FA/EN data in
 * [WhatsNew.LocalizedText]); RTL mirrors automatically through the
 * layout direction. No navigation is owned here: the caller shows this
 * as a sheet/full screen and handles [onClose]; the show-once flow and
 * the Settings > About entry point live in AppRoot/Settings. Chrome
 * strings come from resources (FA/EN/AR); entry text is trilingual
 * data in [WhatsNew], exactly one language rendered at a time.
 *
 * Visual voice matches the rest of the app: surfaceContainerLow cards
 * with the premium gradient edge, the section tick + fading hairline,
 * one sheen sweep on the newest card, no perpetual animation.
 */
@Composable
fun WhatsNewScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    entries: List<WhatsNew.Entry> = WhatsNew.entries,
    languageTag: String = LocalConfiguration.current.locales[0]?.language ?: "en",
) {
    val scheme = MaterialTheme.colorScheme

    Column(modifier = modifier.fillMaxSize()) {
        // Header: tick + title, close at the end edge.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 18.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PremiumTick()
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.whats_new_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.whats_new_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.whats_new_close),
                    tint = scheme.onSurfaceVariant,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(entries, key = { it.key }) { entry ->
                WhatsNewEntryCard(
                    entry = entry,
                    languageTag = languageTag,
                    highlight = entry.key == WhatsNew.CURRENT_KEY,
                )
            }
        }

        // One calm primary action; the notes themselves do the talking.
        Button(
            onClick = onClose,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            shape = RoundedCornerShape(18.dp),
        ) {
            Text(
                text = stringResource(R.string.whats_new_got_it),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}

/** One release card: version pill, headline, then its change rows. */
@Composable
private fun WhatsNewEntryCard(
    entry: WhatsNew.Entry,
    languageTag: String,
    highlight: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(26.dp)
    var cardModifier: Modifier = Modifier
        .fillMaxWidth()
        .premiumEdge(shape)
    if (highlight) cardModifier = cardModifier.premiumSheenOnce(shape, key = entry.key)

    Surface(
        modifier = cardModifier,
        shape = shape,
        color = scheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Version pill: accent-tinted for the newest round,
                // quiet container for shipped history.
                Surface(
                    shape = CircleShape,
                    color = if (highlight) {
                        scheme.primary.copy(alpha = 0.14f)
                    } else {
                        scheme.surfaceContainerHighest
                    },
                ) {
                    Text(
                        text = entry.versionLabel.pick(languageTag),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (highlight) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
                PremiumHairline(modifier = Modifier.weight(1f))
            }

            Text(
                text = entry.headline.pick(languageTag),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )

            entry.items.forEachIndexed { index, item ->
                WhatsNewItemRow(
                    item = item,
                    languageTag = languageTag,
                    icon = itemIcon(index),
                )
            }
        }
    }
}

/** One change: small icon seat, title, one honest sentence under it. */
@Composable
private fun WhatsNewItemRow(
    item: WhatsNew.Item,
    languageTag: String,
    icon: ImageVector,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(scheme.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = scheme.primary,
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title.pick(languageTag),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Text(
                text = item.body.pick(languageTag),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/** Quiet icon rotation for change rows; decorative, never semantic. */
private fun itemIcon(index: Int): ImageVector = when (index % 5) {
    0 -> Icons.Rounded.MonitorHeart
    1 -> Icons.Rounded.Shield
    2 -> Icons.Rounded.Bolt
    3 -> Icons.Rounded.Speed
    else -> Icons.Rounded.CheckCircle
}
