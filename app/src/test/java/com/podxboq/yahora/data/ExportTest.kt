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

    @Test fun onlyOriginalBackupIsWrittenAndReflectsUndo() {
        val dir = File(context.cacheDir, "share/test")
        val json = writeBackup(dir, sample)
        assertEquals(listOf("backup.json"), dir.list()?.toList())
        val expected = java.io.ByteArrayOutputStream()
        BackupFormat.write(sample, expected)
        assertArrayEquals(expected.toByteArray(), json.readBytes())
        val backup = json.inputStream().use { BackupFormat.read(it) }
        assertEquals(sample.tags, backup.tags)
        assertEquals(listOf(1000L, 2000L), backup.entries.map { it.timestamp })
        writeBackup(dir, sample.copy(entries = emptyList()))
        assertTrue(json.inputStream().use { BackupFormat.read(it) }.entries.isEmpty())
    }

    @Test fun sharingGrantsOnlyReadAccess() {
        val folder = File(context.cacheDir, "share/sample")
        val send = shareIntent(context, writeBackup(folder, sample))
        assertEquals("com.decitre.yahoragrid", context.packageName)
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("application/json", send.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags)
        val uri = requireNotNull(androidx.core.content.IntentCompat.getParcelableExtra(
            send, Intent.EXTRA_STREAM, android.net.Uri::class.java,
        ))
        assertEquals("content", uri.scheme)
        assertEquals("backup.json", uri.lastPathSegment)
        val shared = requireNotNull(context.contentResolver.openInputStream(uri))
        assertEquals(sample.tags, shared.use { BackupFormat.read(it) }.tags)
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
        val grid = GridSettings(columns = 3, height = 144, gap = 16, font = 22, night = true, alphabetical = true, hideAddTag = true)
        grid.save(prefs)
        assertEquals(grid, GridSettings.read(prefs))
    }
}
