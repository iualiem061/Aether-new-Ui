@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package com.aethergui.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuBoxScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row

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
 * The app-wide replacement for chip walls and double segmented rows: a
 * read-only outlined field that opens a checked menu. One control, one line,
 * every section stays tidy in RTL and LTR alike.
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
    val selected = options.firstOrNull { it.key == selectedKey }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selected?.title ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            supportingText = if (supportingText != null) {
                { Text(supportingText) }
            } else {
                null
            },
            leadingIcon = leadingIcon,
            trailingIcon = {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null)
            },
            shape = MaterialTheme.shapes.extraLarge,
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, false),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 420.dp),
        ) {
            options.forEach { option ->
                val selected = option.key == selectedKey
                DropdownOptionRow(
                    option = option,
                    selected = selected,
                    onClick = {
                        expanded = false
                        onSelect(option.key)
                    },
                )
            }
        }
    }
}

/** One row inside [SelectionField]'s menu, split out so every composable
 *  call stays inside a plain @Composable function. */
@Composable
private fun DropdownOptionRow(
    option: DropdownOption,
    selected: Boolean,
    onClick: () -> Unit,
) {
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
        trailingIcon = if (selected) {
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
        onClick = onClick,
    )
}

/**
 * Marker row used to name a group inside a large dropdown (SNI picker).
 */
@Composable
fun ExposedDropdownMenuBoxScope.DropdownGroupHeader(text: String) {
    Text(
        text = text,
        style = com.aethergui.app.ui.theme.AetherTextStyles.eyebrow,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp, end = 16.dp),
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
        modifier = modifier.size(size),
    )
}
