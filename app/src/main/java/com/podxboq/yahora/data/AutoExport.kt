// SPDX-License-Identifier: GPL-3.0
package com.podxboq.yahora.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

// Application lifetime: leaving the screen must not interrupt a queued write.
class AutoExport(
    context: Context,
    private val db: YahoraDatabase,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("exports", Context.MODE_PRIVATE)
    private val requests = MutableStateFlow(0L)
    val enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    // null: off or preparing, -1: failed, otherwise last successful snapshot time
    val status = MutableStateFlow<Long?>(null)

    init {
        scope.launch {
            val changes = db.invalidationTracker.createFlow("tags", "entries")
            combine(changes, enabled, requests) { _, active, _ -> active }
                .conflate().collect { active ->
                    if (active && enabled.value) {
                        try {
                            val root = app.getExternalFilesDir(null) ?: throw IOException()
                            val (tags, entries) = db.backupDao().snapshot()
                            val backup = Backup(tags, entries, System.currentTimeMillis())
                            writeBackup(File(root, "exports"), backup)
                            status.value = backup.exportedAt
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            status.value = -1L
                        }
                    }
                }
        }
    }

    fun setActive(active: Boolean) {
        prefs.edit { putBoolean("enabled", active) }
        status.value = null
        enabled.value = active
    }

    fun retry() {
        status.value = null
        requests.value++
    }
}

internal fun writeBackup(folder: File, backup: Backup): File {
    if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Export directory unavailable")
    val target = File(folder, "backup.json")
    val tmp = File(folder, ".backup.json.tmp")
    try {
        tmp.outputStream().use { stream ->
            BackupFormat.write(backup, stream)
            stream.fd.sync()
        }
        if (!tmp.renameTo(target)) throw IOException("Could not publish backup")
        return target
    } finally {
        tmp.delete()
    }
}
