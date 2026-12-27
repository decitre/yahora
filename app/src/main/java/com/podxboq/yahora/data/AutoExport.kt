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
import java.io.OutputStream
import java.time.Instant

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
                            writeExports(File(root, "exports"), backup)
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

internal fun writeExports(folder: File, backup: Backup) {
    if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Export directory unavailable")
    val names = backup.tags.associate { it.id to it.name }
    replace(folder, "events.csv") { output ->
        val csv = output.bufferedWriter(Charsets.UTF_8)
        csv.write("entry_id,tag_id,timestamp_ms,utc,tag,exported_at_ms\r\n")
        for (entry in backup.entries) {
            val raw = names.getValue(entry.tagId)
            // Escape spreadsheet formulas. JSON retains the exact original tag.
            val safe = if (raw.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$raw" else raw
            val quoted = safe.replace("\"", "\"\"")
            csv.write("${entry.id},${entry.tagId},${entry.timestamp},${Instant.ofEpochMilli(entry.timestamp)},")
            csv.write("\"$quoted\",${backup.exportedAt}\r\n")
        }
        csv.flush()
    }
    // Publish the restorable JSON last. Both outputs carry the same export time.
    replace(folder, "backup.json") { BackupFormat.write(backup, it) }
}

private fun replace(folder: File, name: String, write: (OutputStream) -> Unit) {
    val tmp = File(folder, ".$name.tmp")
    try {
        tmp.outputStream().use { stream ->
            write(stream)
            stream.fd.sync()
        }
        if (!tmp.renameTo(File(folder, name))) throw IOException("Could not publish export")
    } finally {
        tmp.delete()
    }
}
