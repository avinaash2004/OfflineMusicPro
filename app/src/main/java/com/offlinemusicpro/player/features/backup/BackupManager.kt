package com.offlinemusicpro.player.features.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.offlinemusicpro.player.data.local.AppDatabase
import com.offlinemusicpro.player.data.local.EqPresetEntity
import com.offlinemusicpro.player.data.local.FavoriteEntity
import com.offlinemusicpro.player.data.local.PlaylistEntity
import com.offlinemusicpro.player.data.local.PlaylistSongEntity
import com.offlinemusicpro.player.data.local.RecentEntity
import com.offlinemusicpro.player.data.local.SongEntity
import com.offlinemusicpro.player.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class BackupResult(val ok: Boolean, val message: String)

/**
 * JSON backup via the Storage Access Framework (the caller supplies the Uri from
 * ACTION_CREATE_DOCUMENT / ACTION_OPEN_DOCUMENT, so no storage permission is needed).
 * Songs are stored with a content key (title|artist|duration) as well as the id,
 * so a backup still restores after the library gets re-indexed or moved to a new phone.
 */
class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
) {
    private val dao = db.songDao()
    private val extras = db.extrasDao()

    private fun key(s: SongEntity) = "${s.title.lowercase()}|${s.artist.lowercase()}|${s.durationMs / 1000}"

    suspend fun export(target: Uri): BackupResult = withContext(Dispatchers.IO) {
        try {
            val songs = dao.allSongs()
            val byId = songs.associateBy { it.id }
            fun ref(id: Long): JSONObject? = byId[id]?.let { JSONObject().put("id", it.id).put("key", key(it)) }

            val favorites = JSONArray()
            dao.allFavorites().forEach { f -> ref(f.songId)?.put("at", f.addedAt)?.let { favorites.put(it) } }

            val history = JSONArray()
            dao.allRecents().forEach { r -> ref(r.songId)?.put("at", r.lastPlayedAt)?.let { history.put(it) } }

            val songsByPlaylist = extras.allPlaylistSongs().groupBy { it.playlistId }
            val playlists = JSONArray()
            extras.allPlaylists().forEach { p ->
                val items = JSONArray()
                songsByPlaylist[p.id].orEmpty().forEach { ps -> ref(ps.songId)?.let { items.put(it) } }
                playlists.put(JSONObject().put("name", p.name).put("createdAt", p.createdAt).put("songs", items))
            }

            val presets = JSONArray()
            extras.allEqPresets().forEach { presets.put(JSONObject().put("name", it.name).put("curve", it.curve)) }

            val s = settings.current()
            val settingsJson = JSONObject()
                .put("accent", s.accentArgb)
                .put("shake", s.shakeToChange)
                .put("crossfadeMs", s.crossfadeMs)
                .put("excludedFolders", JSONArray(s.excludedFolders.toList()))
                .put("eqEnabled", s.eqEnabled)
                .put("eqLevelsMb", JSONArray(s.eqLevelsMb))
                .put("eqPreset", s.eqPreset)
                .put("bass", s.bassStrength)
                .put("virtualizer", s.virtualizerStrength)
                .put("trebleMb", s.trebleMb)
                .put("repeatMode", s.repeatMode)
                .put("shuffle", s.shuffle)
                .put("speed", s.speed.toDouble())

            val root = JSONObject()
                .put("format", FORMAT)
                .put("version", 1)
                .put("createdAt", System.currentTimeMillis())
                .put("favorites", favorites)
                .put("history", history)
                .put("playlists", playlists)
                .put("eqPresets", presets)
                .put("settings", settingsJson)

            val out = context.contentResolver.openOutputStream(target, "wt")
                ?: return@withContext BackupResult(false, "Could not open the destination file.")
            out.use { it.write(root.toString(2).toByteArray(Charsets.UTF_8)) }
            BackupResult(
                true,
                "Backed up ${favorites.length()} favorites, ${playlists.length()} playlists, " +
                    "${history.length()} history entries and ${presets.length()} presets."
            )
        } catch (e: Exception) {
            BackupResult(false, "Backup failed: ${e.message ?: "unknown error"}")
        }
    }

    suspend fun import(source: Uri): BackupResult = withContext(Dispatchers.IO) {
        try {
            val text = context.contentResolver.openInputStream(source)?.use { it.readBytes().toString(Charsets.UTF_8) }
                ?: return@withContext BackupResult(false, "Could not open the backup file.")
            val root = JSONObject(text)
            if (root.optString("format") != FORMAT) {
                return@withContext BackupResult(false, "This is not an Offline Music Pro backup.")
            }

            val songs = dao.allSongs()
            val ids = songs.mapTo(HashSet()) { it.id }
            val byKey = HashMap<String, Long>().also { m -> songs.forEach { m.putIfAbsent(key(it), it.id) } }
            fun resolve(o: JSONObject): Long? {
                val id = o.optLong("id", -1)
                val k = o.optString("key")
                // Prefer the content key (survives re-indexing); fall back to the id.
                return byKey[k] ?: id.takeIf { it in ids }
            }

            var favs = 0; var hist = 0; var lists = 0; var presetCount = 0
            db.withTransaction {
                val fa = root.optJSONArray("favorites") ?: JSONArray()
                val favItems = (0 until fa.length()).mapNotNull { i ->
                    val o = fa.getJSONObject(i)
                    resolve(o)?.let { FavoriteEntity(it, o.optLong("at", System.currentTimeMillis())) }
                }
                dao.addFavorites(favItems); favs = favItems.size

                val ha = root.optJSONArray("history") ?: JSONArray()
                val histItems = (0 until ha.length()).mapNotNull { i ->
                    val o = ha.getJSONObject(i)
                    resolve(o)?.let { RecentEntity(it, o.optLong("at", 0L)) }
                }
                dao.upsertRecents(histItems); hist = histItems.size

                val pa = root.optJSONArray("playlists") ?: JSONArray()
                for (i in 0 until pa.length()) {
                    val p = pa.getJSONObject(i)
                    val pid = extras.insertPlaylist(
                        PlaylistEntity(name = p.optString("name", "Playlist"), createdAt = p.optLong("createdAt", System.currentTimeMillis()))
                    )
                    val arr = p.optJSONArray("songs") ?: JSONArray()
                    val now = System.currentTimeMillis()
                    extras.addToPlaylist((0 until arr.length()).mapNotNull { j ->
                        resolve(arr.getJSONObject(j))?.let { PlaylistSongEntity(pid, it, now) }
                    })
                    lists++
                }

                val ea = root.optJSONArray("eqPresets") ?: JSONArray()
                for (i in 0 until ea.length()) {
                    val e = ea.getJSONObject(i)
                    extras.upsertEqPreset(EqPresetEntity(e.getString("name"), e.getString("curve")))
                    presetCount++
                }
            }

            root.optJSONObject("settings")?.let { st ->
                st.optInt("accent", 0).takeIf { it != 0 }?.let { settings.setAccent(it) }
                settings.setShake(st.optBoolean("shake", false))
                settings.setCrossfade(st.optInt("crossfadeMs", 0))
                st.optJSONArray("excludedFolders")?.let { a ->
                    settings.setExcludedFolders((0 until a.length()).map { a.getString(it) }.toSet())
                }
                val levels = st.optJSONArray("eqLevelsMb")?.let { a -> (0 until a.length()).map { a.getInt(it) } }.orEmpty()
                settings.saveEq(
                    st.optBoolean("eqEnabled", false), levels, st.optString("eqPreset", "Flat"),
                    st.optInt("bass", 0), st.optInt("virtualizer", 0), st.optInt("trebleMb", 0),
                )
                settings.savePlayback(st.optInt("repeatMode", 0), st.optBoolean("shuffle", false), st.optDouble("speed", 1.0).toFloat())
            }
            BackupResult(
                true,
                "Restored $favs favorites, $lists playlists, $hist history entries and $presetCount presets. " +
                    "Restart the app to apply equalizer and playback settings."
            )
        } catch (e: Exception) {
            BackupResult(false, "Restore failed: ${e.message ?: "invalid file"}")
        }
    }

    private companion object {
        const val FORMAT = "offline-music-pro-backup"
    }
}
