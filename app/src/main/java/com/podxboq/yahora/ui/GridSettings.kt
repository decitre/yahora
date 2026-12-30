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
import com.podxboq.yahora.data.BlockSettings
import com.podxboq.yahora.data.NightModeStore
import com.podxboq.yahora.data.TagView
import com.podxboq.yahora.data.TagViewStore
import java.text.DateFormat

// Grid 1–6 used activity preferences. Keep its extra switches and translate
// the old layout once so later changes in the upstream controls take precedence.
internal fun migrateGridPreferences(p: SharedPreferences, views: TagViewStore, night: NightModeStore) {
    if (p.getBoolean("gridMigrated", false)) return
    if (p.getBoolean("grid", true)) views.write(TagView.BLOCK)
    val defaults = BlockSettings()
    views.writeBlockSettings(
        BlockSettings(
            columns = p.getInt("columns", defaults.columns),
            height = p.getInt("height", defaults.height),
            textSize = p.getInt("font", defaults.textSize),
            spacing = p.getInt("gap", defaults.spacing),
        ).coercedToLimits(),
    )
    night.write(p.getBoolean("night", false))
    p.edit { putBoolean("gridMigrated", true) }
}

internal data class GridSettings(val alphabetical: Boolean = false, val hideAddTag: Boolean = false) {
    companion object {
        fun read(p: SharedPreferences) = GridSettings(
            alphabetical = p.getBoolean("alphabetical", false),
            hideAddTag = p.getBoolean("hideAddTag", false),
        )
    }
}

internal val LocalGrid = compositionLocalOf { GridSettings() }
private val LocalEditGrid = staticCompositionLocalOf<(GridSettings) -> Unit> { {} }
private val LocalExport = staticCompositionLocalOf<AutoExport?> { null }

@Composable
internal fun GridPreferences(prefs: SharedPreferences, exporter: AutoExport, content: @Composable () -> Unit) {
    var settings by remember { mutableStateOf(GridSettings.read(prefs)) }
    val change: (GridSettings) -> Unit = { updated ->
        settings = updated
        prefs.edit {
            putBoolean("alphabetical", updated.alphabetical)
            putBoolean("hideAddTag", updated.hideAddTag)
        }
    }
    CompositionLocalProvider(
        LocalGrid provides settings,
        LocalEditGrid provides change,
        LocalExport provides exporter,
        content = content,
    )
}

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
internal fun GridDialog(close: () -> Unit) {
    val g = LocalGrid.current
    val change = LocalEditGrid.current
    val exports = LocalExport.current
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.grid_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Toggle(stringResource(R.string.hide_add_tag), g.hideAddTag) {
                    change(g.copy(hideAddTag = it))
                }
                Toggle(stringResource(R.string.grid_alphabetical), g.alphabetical) {
                    change(g.copy(alphabetical = it))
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
