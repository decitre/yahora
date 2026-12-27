// SPDX-License-Identifier: GPL-3.0
package com.podxboq.yahora.ui

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.podxboq.yahora.R
import com.podxboq.yahora.data.AutoExport
import java.text.DateFormat

data class GridSettings(
    val grid: Boolean = true,
    val columns: Int = 2,
    val height: Int = 112,
    val font: Int = 20,
    val gap: Int = 8,
    val night: Boolean = false,
    val alphabetical: Boolean = false,
    val hideAddTag: Boolean = false,
) {
    fun save(prefs: SharedPreferences) {
        prefs.edit {
            putBoolean("grid", grid)
            putInt("columns", columns)
            putInt("height", height)
            putInt("font", font)
            putInt("gap", gap)
            putBoolean("night", night)
            putBoolean("alphabetical", alphabetical)
            putBoolean("hideAddTag", hideAddTag)
        }
    }

    companion object {
        fun read(p: SharedPreferences) = GridSettings(
            grid = p.getBoolean("grid", true),
            columns = p.getInt("columns", 2).coerceIn(1, 4),
            height = p.getInt("height", 112).coerceIn(64, 224),
            font = p.getInt("font", 20).coerceIn(14, 32),
            gap = p.getInt("gap", 8).coerceIn(4, 20),
            night = p.getBoolean("night", false),
            alphabetical = p.getBoolean("alphabetical", false),
            hideAddTag = p.getBoolean("hideAddTag", false),
        )
    }
}

val LocalGrid = compositionLocalOf { GridSettings(grid = false) }
val LocalEditGrid = staticCompositionLocalOf<(GridSettings) -> Unit> { {} }
val LocalExport = staticCompositionLocalOf<AutoExport?> { null }

@Composable
private fun Toggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change)
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun Stepper(label: String, value: Int, limits: IntProgression, set: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton({ set(value - limits.step) }, Modifier.width(48.dp),
            enabled = value > limits.first, contentPadding = PaddingValues(0.dp)) { Text("−") }
        Text(value.toString(), style = MaterialTheme.typography.titleMedium)
        TextButton({ set(value + limits.step) }, Modifier.width(48.dp),
            enabled = value < limits.last, contentPadding = PaddingValues(0.dp)) { Text("+") }
    }
}

@Composable
internal fun GridDialog(close: () -> Unit) {
    val g = LocalGrid.current
    val change = LocalEditGrid.current
    val exports = LocalExport.current
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.grid_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Toggle(stringResource(R.string.night_mode), g.night) { change(g.copy(night = it)) }
                Toggle(stringResource(R.string.hide_add_tag), g.hideAddTag) {
                    change(g.copy(hideAddTag = it))
                }
                Toggle(stringResource(R.string.grid_mode), g.grid) { change(g.copy(grid = it)) }
                if (g.grid) {
                    Toggle(stringResource(R.string.grid_alphabetical), g.alphabetical) {
                        change(g.copy(alphabetical = it))
                    }
                    Stepper(stringResource(R.string.grid_columns), g.columns, 1..4) { change(g.copy(columns = it)) }
                    Stepper(stringResource(R.string.grid_height), g.height, 64..224 step 16) { change(g.copy(height = it)) }
                    Stepper(stringResource(R.string.grid_font), g.font, 14..32 step 2) { change(g.copy(font = it)) }
                    Stepper(stringResource(R.string.grid_gap), g.gap, 4..20 step 4) { change(g.copy(gap = it)) }
                }
                if (exports != null) {
                    HorizontalDivider()
                    val enabled by exports.enabled.collectAsStateWithLifecycle()
                    val status by exports.status.collectAsStateWithLifecycle()
                    Toggle(stringResource(R.string.auto_export), enabled, exports::setActive)
                    Text(stringResource(R.string.export_hint), style = MaterialTheme.typography.bodySmall)
                    if (enabled) {
                        val time = status
                        Text(when {
                            time == null -> stringResource(R.string.export_busy)
                            time < 0 -> stringResource(R.string.export_failed)
                            else -> stringResource(R.string.export_success,
                                DateFormat.getDateTimeInstance().format(java.util.Date(time)))
                        }, style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = exports::retry) { Text(stringResource(R.string.export_now)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(android.R.string.ok)) } },
    )
}
