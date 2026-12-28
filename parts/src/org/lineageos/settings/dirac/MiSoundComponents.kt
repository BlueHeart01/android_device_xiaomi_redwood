/*
 * Copyright (C) 2026 PixelCore-OS
 *
 * SPDX-License-Identifier: Apache-2.0
 */
package org.lineageos.settings.dirac

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.lineageos.settings.R
import kotlin.math.roundToInt

@Composable
internal fun PageTitle(title: String, summary: String? = null) {
    Column(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title, style = MaterialTheme.typography.displaySmall)
        if (summary != null) {
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun PageColumn(
    title: String,
    summary: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PageTitle(title, summary)
        content()
    }
}

@Composable
internal fun SectionLabel(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 4.dp),
    )
}

@Composable
internal fun MasterSwitch(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Surface(
        color = if (checked) colors.primaryContainer else colors.surfaceContainerHigh,
        contentColor = if (checked) colors.onPrimaryContainer else colors.onSurface,
        shape = shape,
        modifier = Modifier.fillMaxWidth().clip(shape).toggleable(
            value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange,
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                thumbContent = if (checked) {
                    { Icon(Icons.Outlined.Check, null, Modifier.size(16.dp)) }
                } else null,
            )
        }
    }
}

/** Keep hardware writes on completed gestures, as in the previous SeekBar preference. */
@Composable
internal fun SliderCard(
    title: String,
    value: Int,
    min: Int,
    max: Int,
    enabled: Boolean,
    valueLabel: (Int) -> String,
    onValueCommitted: (Int) -> Unit,
    showSteps: Boolean = false,
    shape: RoundedCornerShape = RoundedCornerShape(24.dp),
) {
    var preview by remember(value, min, max) { mutableIntStateOf(value.coerceIn(min, max)) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = shape,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
        ) {
            val tint = if (enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = tint,
                    modifier = Modifier.weight(1f))
                Text(
                    valueLabel(preview),
                    color = if (enabled) MaterialTheme.colorScheme.primary else tint,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.height(8.dp))
            Slider(
                value = preview.toFloat(),
                onValueChange = { preview = it.roundToInt().coerceIn(min, max) },
                enabled = enabled,
                valueRange = min.toFloat()..max.toFloat(),
                steps = if (showSteps) (max - min - 1).coerceAtLeast(0) else 0,
                onValueChangeFinished = {
                    if (enabled && preview != value) onValueCommitted(preview)
                    // Restore confirmed backend value on a rejected write, even if unchanged.
                    preview = value
                },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(valueLabel(min), style = MaterialTheme.typography.bodySmall, color = tint)
                Text(valueLabel(max), style = MaterialTheme.typography.bodySmall, color = tint)
            }
        }
    }
}

@Composable
internal fun InfoText(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 1.dp).size(20.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun applyError(): () -> Unit {
    val context = LocalContext.current
    return { Toast.makeText(context, R.string.misound_set_failed, Toast.LENGTH_SHORT).show() }
}
