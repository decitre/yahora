// SPDX-License-Identifier: GPL-3.0
package com.podxboq.yahora.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.podxboq.yahora.R
import com.podxboq.yahora.data.Backup
import com.podxboq.yahora.data.YahoraDatabase
import com.podxboq.yahora.data.writeExports
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

internal fun shareIntent(context: Context, folder: File, files: List<String>): Intent {
    val uris = ArrayList(files.map {
        FileProvider.getUriForFile(context, "${context.packageName}.share", File(folder, it))
    })
    return if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = if (files.first().endsWith(".csv")) "text/csv" else "application/json"
            putExtra(Intent.EXTRA_STREAM, uris.first())
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
    }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

@Composable
internal fun ShareDialog(close: () -> Unit) {
    val context = LocalContext.current
    val title = stringResource(R.string.share_log)
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun share(files: List<String>) {
        busy = true
        failed = false
        scope.launch {
            try {
                val send = withContext(Dispatchers.IO) {
                    val db = YahoraDatabase.getInstance(context.applicationContext)
                    val (tags, entries) = db.backupDao().snapshot()
                    val now = System.currentTimeMillis()
                    val root = File(context.cacheDir, "share")
                    root.listFiles()?.filter { it.lastModified() < now - 86_400_000L }
                        ?.forEach { it.deleteRecursively() }
                    val dir = File(root, UUID.randomUUID().toString())
                    writeExports(dir, Backup(tags, entries, now))
                    shareIntent(context, dir, files)
                }
                context.startActivity(Intent.createChooser(send, title))
                close()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.share_log)) },
        text = {
            Column {
                Text(stringResource(R.string.share_hint))
                if (failed) Text(stringResource(R.string.export_failed))
                TextButton({ share(listOf("events.csv")) }, enabled = !busy) { Text("CSV") }
                TextButton({ share(listOf("backup.json")) }, enabled = !busy) { Text("JSON") }
                TextButton({ share(listOf("events.csv", "backup.json")) }, enabled = !busy) {
                    Text("CSV + JSON")
                }
            }
        },
        confirmButton = { TextButton(close) { Text(stringResource(R.string.action_cancel)) } },
    )
}
