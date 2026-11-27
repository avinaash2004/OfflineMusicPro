package com.offlinemusicpro.player.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

const val DEFAULT_ACCENT_ARGB: Int = 0xFFA855F7.toInt()

data class AppSettings(
    val accentArgb: Int = DEFAULT_ACCENT_ARGB,
    val shakeToChange: Boolean = false,
    val crossfadeMs: Int = 0,
    val excludedFolders: Set<String> = emptySet(),
    // equalizer
    val eqEnabled: Boolean = false,
    val eqLevelsMb: List<Int> = emptyList(),
    val eqPreset: String = "Flat",
    val bassStrength: Int = 0,
    val virtualizerStrength: Int = 0,
    val trebleMb: Int = 0,
    // playback
    val repeatMode: Int = 0,
    val shuffle: Boolean = false,
    val speed: Float = 1f,
    // last session
    val lastQueue: List<Long> = emptyList(),
    val lastSongId: Long = -1L,
    val lastPositionMs: Long = 0L,
)

private object K {
    val ACCENT = intPreferencesKey("accent")
    val SHAKE = booleanPreferencesKey("shake")
    val CROSSFADE = intPreferencesKey("crossfade_ms")
    val EXCLUDED = stringSetPreferencesKey("excluded_folders")
    val EQ_ON = booleanPreferencesKey("eq_enabled")
    val EQ_LEVELS = stringPreferencesKey("eq_levels")
    val EQ_PRESET = stringPreferencesKey("eq_preset")
    val BASS = intPreferencesKey("bass")
    val VIRT = intPreferencesKey("virtualizer")
    val TREBLE = intPreferencesKey("treble_mb")
    val REPEAT = intPreferencesKey("repeat")
    val SHUFFLE = booleanPreferencesKey("shuffle")
    val SPEED = floatPreferencesKey("speed")
    val LAST_QUEUE = stringPreferencesKey("last_queue")
    val LAST_SONG = longPreferencesKey("last_song")
    val LAST_POS = longPreferencesKey("last_pos")
}

class SettingsRepository(private val context: Context) {

    val settings: Flow<AppSettings> = context.dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { p ->
            AppSettings(
                accentArgb = p[K.ACCENT] ?: DEFAULT_ACCENT_ARGB,
                shakeToChange = p[K.SHAKE] ?: false,
                crossfadeMs = p[K.CROSSFADE] ?: 0,
                excludedFolders = p[K.EXCLUDED] ?: emptySet(),
                eqEnabled = p[K.EQ_ON] ?: false,
                eqLevelsMb = p[K.EQ_LEVELS].toIntList(),
                eqPreset = p[K.EQ_PRESET] ?: "Flat",
                bassStrength = p[K.BASS] ?: 0,
                virtualizerStrength = p[K.VIRT] ?: 0,
                trebleMb = p[K.TREBLE] ?: 0,
                repeatMode = p[K.REPEAT] ?: 0,
                shuffle = p[K.SHUFFLE] ?: false,
                speed = p[K.SPEED] ?: 1f,
                lastQueue = p[K.LAST_QUEUE].toLongList(),
                lastSongId = p[K.LAST_SONG] ?: -1L,
                lastPositionMs = p[K.LAST_POS] ?: 0L,
            )
        }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setAccent(argb: Int) = context.dataStore.edit { it[K.ACCENT] = argb }
    suspend fun setShake(enabled: Boolean) = context.dataStore.edit { it[K.SHAKE] = enabled }
    suspend fun setCrossfade(ms: Int) = context.dataStore.edit { it[K.CROSSFADE] = ms }
    suspend fun setExcludedFolders(folders: Set<String>) = context.dataStore.edit { it[K.EXCLUDED] = folders }

    suspend fun saveEq(
        enabled: Boolean,
        levelsMb: List<Int>,
        preset: String,
        bass: Int,
        virtualizer: Int,
        trebleMb: Int,
    ) {
        context.dataStore.edit {
            it[K.EQ_ON] = enabled
            it[K.EQ_LEVELS] = levelsMb.joinToString(",")
            it[K.EQ_PRESET] = preset
            it[K.BASS] = bass
            it[K.VIRT] = virtualizer
            it[K.TREBLE] = trebleMb
        }
    }

    suspend fun savePlayback(repeatMode: Int, shuffle: Boolean, speed: Float) {
        context.dataStore.edit {
            it[K.REPEAT] = repeatMode
            it[K.SHUFFLE] = shuffle
            it[K.SPEED] = speed
        }
    }

    suspend fun saveLastQueue(ids: List<Long>) =
        context.dataStore.edit { it[K.LAST_QUEUE] = ids.joinToString(",") }

    suspend fun saveLastSong(songId: Long, positionMs: Long) {
        context.dataStore.edit {
            it[K.LAST_SONG] = songId
            it[K.LAST_POS] = positionMs
        }
    }
}

private fun String?.toIntList(): List<Int> =
    if (isNullOrBlank()) emptyList() else split(',').mapNotNull { it.toIntOrNull() }

private fun String?.toLongList(): List<Long> =
    if (isNullOrBlank()) emptyList() else split(',').mapNotNull { it.toLongOrNull() }
