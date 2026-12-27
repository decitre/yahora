// SPDX-License-Identifier: GPL-3.0
package com.podxboq.yahora.data

import android.content.Intent
import androidx.room.Room
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import com.podxboq.yahora.ui.shareIntent
import com.podxboq.yahora.ui.GridSettings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ExportTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val sample = Backup(
        listOf(Tag(id = 7, name = "Tea, \"hot\""), Tag(id = 8, name = "=1+2")),
        listOf(Entry(3, 7, 1000), Entry(4, 8, 2000)),
        3000,
    )

    @Test fun csvAndBackupReflectUndo() {
        val dir = File(context.cacheDir, "share/test")
        writeExports(dir, sample)
        val csv = File(dir, "events.csv")
        assertTrue(csv.readText().contains("3,7,1000,1970-01-01T00:00:01Z,\"Tea, \"\"hot\"\"\",3000"))
        assertTrue(csv.readText().contains("\"'=1+2\""))
        val json = File(dir, "backup.json")
        val backup = json.inputStream().use { BackupFormat.read(it) }
        assertEquals(sample.tags, backup.tags)
        assertEquals(listOf(1000L, 2000L), backup.entries.map { it.timestamp })
        writeExports(dir, sample.copy(entries = emptyList()))
        assertEquals(1, csv.readLines().size)
        assertTrue(json.inputStream().use { BackupFormat.read(it) }.entries.isEmpty())
    }

    @Test fun sharingGrantsOnlyReadAccess() {
        val folder = File(context.cacheDir, "share/sample")
        writeExports(folder, sample)
        val csv = shareIntent(context, folder, listOf("events.csv"))
        assertEquals("com.decitre.yahoragrid", context.packageName)
        assertEquals(Intent.ACTION_SEND, csv.action)
        assertEquals("text/csv", csv.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, csv.flags)
        val pair = shareIntent(context, folder, listOf("events.csv", "backup.json"))
        assertEquals(Intent.ACTION_SEND_MULTIPLE, pair.action)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, pair.flags)
    }

    @Test fun automaticUpdatesAfterRestoreAndDelete() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, YahoraDatabase::class.java).build()
        val job = SupervisorJob()
        try {
            val exports = AutoExport(context, db, CoroutineScope(job + Dispatchers.IO))
            assertFalse(exports.enabled.value)
            val file = File(context.getExternalFilesDir(null), "exports/backup.json")
            suspend fun awaitCount(n: Int) = withTimeout(5000L) {
                exports.status.first { time ->
                    time != null && time > 0 && file.inputStream().use { BackupFormat.read(it) }.entries.size == n
                }
            }
            exports.setActive(true)
            awaitCount(0)
            db.backupDao().replaceAll(sample.tags, sample.entries)
            awaitCount(2)
            db.entryDao().deleteById(3)
            awaitCount(1)
            exports.setActive(false)
        } finally {
            job.cancelAndJoin()
            db.close()
        }
    }

    @Test fun settingsRoundTrip() {
        val prefs = context.getSharedPreferences("grid", 0)
        val grid = GridSettings(columns = 3, height = 144, gap = 16, font = 22, night = true)
        grid.save(prefs)
        assertEquals(grid, GridSettings.read(prefs))
    }
}
