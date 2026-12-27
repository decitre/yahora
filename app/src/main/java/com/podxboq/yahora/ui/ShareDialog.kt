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
import com.podxboq.yahora.data.writeBackup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

internal fun shareIntent(context: Context, backup: File): Intent {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", backup)
    return Intent(Intent.ACTION_SEND).apply {
        type = "application/json"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

@Composable
internal fun ShareDialog(close: () -> Unit) {
    val context = LocalContext.current
    val title = stringResource(R.string.share_log)
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun share() {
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
                    shareIntent(context, writeBackup(dir, Backup(tags, entries, now)))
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
            }
        },
        confirmButton = {
            TextButton(onClick = { share() }, enabled = !busy) { Text(title) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.action_cancel)) } },
    )
}
