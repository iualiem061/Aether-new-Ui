@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.aethergui.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import com.aethergui.app.ui.motion.softListItem
import com.aethergui.app.ui.motion.popEntrance
import com.aethergui.app.ui.motion.motionSpec
import com.aethergui.app.ui.motion.rememberReducedMotion
import com.aethergui.app.ui.motion.accordionEnter
import com.aethergui.app.ui.motion.accordionExit
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * One pickable row of a selection dropdown.
 *
 * @param key stable identity used for the selected check
 * @param title main line shown in the menu and in the collapsed field
 * @param subtitle optional second line inside the menu
 * @param leadingIcon optional leading icon inside the menu
 */
data class DropdownOption(
    val key: String,
    val title: String,
    val subtitle: String? = null,
    val leadingIcon: (@Composable () -> Unit)? = null,
)

/**
 * The app-wide selection control, rebuilt without popups.
 *
 * The old ExposedDropdownMenuBox opened a Popup window; inside the profile
 * editor's ModalBottomSheet that popup window is what kept crashing the whole
 * app ("SNI list throws me out"), and popups also misplace themselves in RTL.
 * This variant keeps the exact same outlined-field look, but the options
 * expand INLINE below the field: no window, no focus stealing, no crash, and
 * the list scrolls with the page instead of clipping at the screen edge.
 */
@Composable
fun SelectionField(
    label: String,
    selectedKey: String,
    options: List<DropdownOption>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val fieldInteraction = remember { MutableInteractionSource() }
    val selected = options.firstOrNull { it.key == selectedKey }
    val chevron by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motionSpec(rememberReducedMotion(), stiffness = 520f),
        label = "chevron",
    )

    Column(modifier) {
        Box(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = selected?.title ?: "",
                onValueChange = {},
                readOnly = true,
                enabled = true,
                label = { Text(label) },
                supportingText = if (supportingText != null) {
                    { Text(supportingText) }
                } else {
                    null
                },
                leadingIcon = leadingIcon,
                trailingIcon = {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.graphicsLayer { rotationZ = chevron },
                    )
                },
                shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                colors = androidx.compose.material3.TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                    unfocusedIndicatorColor = MaterialTheme.colorScheme.outlineVariant,
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            // A read-only text field still swallows taps for cursor placing,
            // so the tap target is a transparent sibling ON TOP of the field -
            // the same pattern the exit-country picker uses. This keeps every
            // tap opening the list instead of nothing happening.
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = fieldInteraction,
                        indication = null,
                        role = androidx.compose.ui.semantics.Role.Button,
                    ) { expanded = !expanded }
                    .semantics {
                        contentDescription = label
                        stateDescription = if (expanded) "expanded" else "collapsed"
                    },
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = accordionEnter(),
            exit = accordionExit(),
        ) {
            Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
            ) {
                val scroll = rememberScrollState()
                Column(
                    Modifier
                        .then(
                            if (options.size > INLINE_OPTION_SCROLL_AT) {
                                Modifier
                                    .heightIn(max = 360.dp)
                                    .verticalScroll(scroll)
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    options.forEachIndexed { optionIndex, option ->
                        val isSelected = option.key == selectedKey
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(option.title, style = MaterialTheme.typography.bodyLarge)
                                    if (!option.subtitle.isNullOrBlank()) {
                                        Text(
                                            text = option.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                            leadingIcon = option.leadingIcon,
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                expanded = false
                                onSelect(option.key)
                            },
                            modifier = Modifier.background(if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha=0.55f) else androidx.compose.ui.graphics.Color.Transparent),
                        )
                    }
                }
            }
        }
    }
}

/** Options beyond this count scroll instead of stretching the page. */
private const val INLINE_OPTION_SCROLL_AT = 7

/** Marker row used to name a group inside a large grouped list (SNI pane). */
@Composable
fun DropdownGroupHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = com.aethergui.app.ui.theme.AetherTextStyles.eyebrow,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp, end = 16.dp),
    )
}

/**
 * Checked pill used to flag the currently selected entry in compact lists
 * (scanner presets, country rows, profile rows).
 */
@Composable
fun SelectedCheck(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    Icon(
        imageVector = Icons.Rounded.Check,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size).popEntrance(),
    )
}
