package com.zionhuang.music.viewmodels

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.util.Base64
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zionhuang.music.MainActivity
import com.zionhuang.music.R
import com.zionhuang.music.db.InternalDatabase
import com.zionhuang.music.db.MusicDatabase
import com.zionhuang.music.extensions.zipInputStream
import com.zionhuang.music.extensions.zipOutputStream
import com.zionhuang.music.playback.MusicService
import com.zionhuang.music.playback.MusicService.Companion.PERSISTENT_QUEUE_FILE
import com.zionhuang.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import javax.inject.Inject
import kotlin.system.exitProcess

@HiltViewModel
class BackupRestoreViewModel @Inject constructor(
    val database: MusicDatabase,
) : ViewModel() {
    private var operation: Job? = null

    fun backup(context: Context, uri: Uri) {
        if (operation?.isActive == true) return
        operation = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val directory = stagingDirectory(context)
                    try {
                        val snapshot = File(directory, InternalDatabase.DB_NAME)
                        snapshotDatabase(snapshot)
                        validateDatabase(snapshot)
                        val manifest = playlistManifest(snapshot)
                        val settings = File(context.filesDir, "datastore/$SETTINGS_FILENAME")
                        val output = requireNotNull(context.contentResolver.openOutputStream(uri))
                        output.buffered().zipOutputStream().use { zip ->
                            if (settings.isFile) {
                                zip.putNextEntry(ZipEntry(SETTINGS_FILENAME))
                                settings.inputStream().use { it.copyTo(zip) }
                                zip.closeEntry()
                            }
                            zip.putNextEntry(ZipEntry(InternalDatabase.DB_NAME))
                            snapshot.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                            zip.putNextEntry(ZipEntry(PLAYLISTS_FILENAME))
                            zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
                            zip.closeEntry()
                        }
                    } finally {
                        directory.deleteRecursively()
                    }
                }
                Toast.makeText(context, R.string.backup_create_success, Toast.LENGTH_SHORT).show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                Toast.makeText(context, R.string.backup_create_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * The SQLite snapshot contains the entire library, covers and ordered song relationships.
     * VACUUM INTO makes a consistent standalone database even while the app uses WAL.
     * Older Android SQLite versions fall back to a checked checkpoint and file copy.
     */
    private fun snapshotDatabase(target: File) {
        val db = database.openHelper.writableDatabase
        try {
            db.execSQL("VACUUM INTO ?", arrayOf(target.absolutePath))
        } catch (_: android.database.sqlite.SQLiteException) {
            target.delete()
            db.query("PRAGMA wal_checkpoint(FULL)").use { cursor ->
                check(cursor.moveToFirst() && cursor.getInt(0) == 0 &&
                    cursor.getInt(1) == cursor.getInt(2)) { "Database backup checkpoint incomplete" }
            }
            File(requireNotNull(db.path)).copyTo(target, overwrite = true)
        }
    }

    /**
     * Portable index for the backup, not a collection of media files or signed stream URLs.
     * The database is the authoritative copy: its song IDs can be resolved on demand.
     */
    private fun playlistManifest(snapshot: File): JSONObject =
        SQLiteDatabase.openDatabase(snapshot.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            val playlists = JSONArray()
            db.rawQuery("SELECT id, name, coverImage FROM playlist ORDER BY rowid", null).use { rows ->
                while (rows.moveToNext()) {
                    val playlistId = rows.getString(0)
                    val tracks = JSONArray()
                    db.rawQuery(
                        """SELECT m.songId, s.title, m.position FROM playlist_song_map m
                           JOIN song s ON s.id = m.songId WHERE m.playlistId = ?
                           ORDER BY m.position, m.id""",
                        arrayOf(playlistId)
                    ).use { songs ->
                        while (songs.moveToNext()) {
                            tracks.put(
                                JSONObject()
                                    .put("songId", songs.getString(0))
                                    .put("title", songs.getString(1))
                                    .put("position", songs.getInt(2))
                            )
                        }
                    }
                    val cover = if (rows.isNull(2)) JSONObject.NULL
                        else Base64.encodeToString(rows.getBlob(2), Base64.NO_WRAP)
                    playlists.put(
                        JSONObject()
                            .put("id", playlistId)
                            .put("name", rows.getString(1))
                            .put("coverImageBase64", cover)
                            .put("tracks", tracks)
                    )
                }
            }
            JSONObject().put("version", 1).put("playlists", playlists)
        }

    private fun validateDatabase(snapshot: File) {
        SQLiteDatabase.openDatabase(snapshot.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            require(db.version in 1..13) { "Unsupported backup database version" }
            db.rawQuery("PRAGMA quick_check", null).use { cursor ->
                require(cursor.moveToFirst() && cursor.getString(0) == "ok") { "Invalid database backup" }
            }
            val tables = mutableSetOf<String>()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { cursor ->
                while (cursor.moveToNext()) tables.add(cursor.getString(0))
            }
            require("song" in tables && "playlist" in tables)
            require(if (db.version == 1) "playlist_song" in tables else "playlist_song_map" in tables)
        }
    }

    fun restore(context: Context, uri: Uri) {
        if (operation?.isActive == true) return
        operation = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val directory = stagingDirectory(context)
                    try {
                        // Read and validate everything before touching the current library.
                        val entries = mutableSetOf<String>()
                        requireNotNull(context.contentResolver.openInputStream(uri)).buffered().zipInputStream().use { zip ->
                            var entry = zip.nextEntry
                            while (entry != null) {
                                if (entry.name in setOf(SETTINGS_FILENAME, InternalDatabase.DB_NAME, PLAYLISTS_FILENAME)) {
                                    require(!entry.isDirectory && entries.add(entry.name)) { "Invalid duplicate backup entry" }
                                    File(directory, entry.name).outputStream().use { zip.copyTo(it) }
                                }
                                zip.closeEntry()
                                entry = zip.nextEntry
                            }
                        }
                        val snapshot = File(directory, InternalDatabase.DB_NAME)
                        require(snapshot.isFile) { "Missing library database" }
                        validateDatabase(snapshot)
                        val manifest = File(directory, PLAYLISTS_FILENAME)
                        if (manifest.isFile) {
                            require(JSONObject(manifest.readText()).toString() == playlistManifest(snapshot).toString()) {
                                "Playlist manifest does not match the library"
                            }
                        }

                        val liveDatabase = File(requireNotNull(database.openHelper.writableDatabase.path))
                        val liveSettings = File(context.filesDir, "datastore/$SETTINGS_FILENAME")
                        val newDb = File(liveDatabase.parentFile, "${liveDatabase.name}.restore")
                        val newSettings = File(liveSettings.parentFile, "$SETTINGS_FILENAME.restore")
                        try {
                            snapshot.copyTo(newDb, overwrite = true)
                            val settings = File(directory, SETTINGS_FILENAME)
                            if (settings.isFile) {
                                liveSettings.parentFile?.mkdirs()
                                settings.copyTo(newSettings, overwrite = true)
                            }
                            context.stopService(Intent(context, MusicService::class.java))
                            database.checkpoint()
                            database.close()
                            // Do not allow the old WAL to be applied to the restored database.
                            listOf("-wal", "-shm", "-journal").forEach {
                                File(liveDatabase.path + it).delete()
                            }
                            check(newDb.renameTo(liveDatabase)) { "Could not replace the library database" }
                            if (newSettings.isFile) {
                                check(newSettings.renameTo(liveSettings)) { "Could not restore settings" }
                            }
                            context.filesDir.resolve(PERSISTENT_QUEUE_FILE).delete()
                        } finally {
                            newDb.delete()
                            newSettings.delete()
                        }
                    } finally {
                        directory.deleteRecursively()
                    }
                }
                context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
                exitProcess(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
                Toast.makeText(context, R.string.restore_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun stagingDirectory(context: Context): File =
        File(context.cacheDir, "backup-${UUID.randomUUID()}").also {
            check(it.mkdirs()) { "Could not create backup staging directory" }
        }

    companion object {
        const val SETTINGS_FILENAME = "settings.preferences_pb"
        const val PLAYLISTS_FILENAME = "playlists.json"
    }
}
