// SPDX-License-Identifier: GPL-3.0
package com.podxboq.yahora.data

import android.content.Intent
import androidx.room.Room
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import com.podxboq.yahora.ui.shareIntent
import com.podxboq.yahora.ui.GridSettings
import com.podxboq.yahora.ui.migrateGridPreferences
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

    @Test fun upgradeMovesLegacySettingsOnlyOnce() {
        val p = context.getSharedPreferences("grid", 0)
        p.edit().putBoolean("grid", true).putInt("columns", 3).putInt("height", 144)
            .putInt("gap", 16).putInt("font", 22).putBoolean("night", true)
            .putBoolean("alphabetical", true).putBoolean("hideAddTag", true).apply()
        val views = SharedPreferencesTagViewStore(p)
        val night = NightModeStore(p)
        migrateGridPreferences(p, views, night)
        assertEquals(TagView.BLOCK, views.read())
        assertEquals(BlockSettings(3, 144, 22, 16), views.readBlockSettings())
        assertTrue(night.read())
        assertEquals(GridSettings(alphabetical = true, hideAddTag = true), GridSettings.read(p))
        views.write(TagView.LIST)
        views.writeBlockSettings(BlockSettings())
        night.write(false)
        migrateGridPreferences(p, views, night)
        assertEquals(TagView.LIST, views.read())
        assertEquals(BlockSettings(), views.readBlockSettings())
        assertFalse(night.read())
    }

    @Test fun upgradeWithGridDisabledPreservesListView() {
        val p = context.getSharedPreferences("legacy", 0)
        p.edit().putBoolean("grid", false).putString("tag_view", "LIST").apply()
        val views = SharedPreferencesTagViewStore(p)
        migrateGridPreferences(p, views, NightModeStore(p))
        assertEquals(TagView.LIST, views.read())
    }

    @Test fun reopeningExistingLogKeepsEntriesAndAutomaticBackup() = runBlocking {
        val name = "upgrade.db"
        val existing = sample.copy(
            tags = listOf(Tag(7, "Tea", isFavorite = true, color = 0xff338855.toInt()), Tag(8, "Rest")),
            entries = listOf(Entry(3, 7, 1000), Entry(4, 8, 2000), Entry(5, 8, 2000)),
        )
        val previous = Room.databaseBuilder(context, YahoraDatabase::class.java, name).build()
        try {
            previous.backupDao().replaceAll(existing.tags, existing.entries)
        } finally {
            previous.close()
        }
        context.getSharedPreferences("exports", 0).edit().putBoolean("enabled", true).apply()
        val p = context.getSharedPreferences("main", 0)
        migrateGridPreferences(p, SharedPreferencesTagViewStore(p), NightModeStore(p))
        val db = Room.databaseBuilder(context, YahoraDatabase::class.java, name).build()
        val job = SupervisorJob()
        try {
            val exports = AutoExport(context, db, CoroutineScope(job + Dispatchers.IO))
            assertTrue(exports.enabled.value)
            withTimeout(5000L) { exports.status.first { it != null && it > 0 } }
            val file = File(context.getExternalFilesDir(null), "exports/backup.json")
            val backup = file.inputStream().use { BackupFormat.read(it) }
            assertEquals(existing.tags, backup.tags)
            // Backup v2 carries tag IDs and timestamps. Row IDs belong to Room.
            assertEquals(existing.entries.map { it.copy(id = 0) }, backup.entries)
            assertEquals(existing.tags to existing.entries, db.backupDao().snapshot())
            assertEquals(2, BackupFormat.VERSION)
            assertEquals("yahora-backup", BackupFormat.MARKER)
        } finally {
            job.cancelAndJoin()
            db.close()
        }
    }
}
