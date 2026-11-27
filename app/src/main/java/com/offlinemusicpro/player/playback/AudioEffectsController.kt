package com.offlinemusicpro.player.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import com.offlinemusicpro.player.data.local.EqPresetEntity
import com.offlinemusicpro.player.data.local.ExtrasDao
import com.offlinemusicpro.player.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.ln
import kotlin.math.roundToInt

data class EffectsInfo(
    val eqAvailable: Boolean = false,
    val bandCount: Int = 0,
    val minMb: Int = 0,
    val maxMb: Int = 0,
    val centerHz: List<Int> = emptyList(),
    val bassAvailable: Boolean = false,
    val virtualizerAvailable: Boolean = false,
    /** Treble is offered when the device has bands at 4 kHz or above. */
    val trebleAvailable: Boolean = false,
)

data class EffectsState(
    val enabled: Boolean = false,
    val levelsMb: List<Int> = emptyList(),
    val preset: String = "Flat",
    val bass: Int = 0,
    val virtualizer: Int = 0,
    val trebleMb: Int = 0,
)

object EqPresets {
    private val FREQS = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)

    private val gains: Map<String, List<Float>> = linkedMapOf(
        "Flat" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Rock" to listOf(5f, 4f, 3f, 1f, -1f, -1f, 1f, 3f, 4f, 5f),
        "Pop" to listOf(-1.5f, 1f, 3f, 4f, 3f, 0f, -1.5f, -2f, -2f, -2f),
        "Classical" to listOf(0f, 0f, 0f, 0f, 0f, 0f, -3f, -3f, -3f, -4f),
        "Jazz" to listOf(3f, 2f, 1f, 2f, -2f, -2f, 0f, 1f, 2f, 3f),
    )

    val builtInNames: List<String> = gains.keys.toList()

    fun builtIn(name: String): List<Pair<Float, Float>>? = gains[name]?.let { FREQS.zip(it) }

    fun parse(curve: String): List<Pair<Float, Float>> =
        curve.split(';').mapNotNull {
            val p = it.split(':')
            val hz = p.getOrNull(0)?.toFloatOrNull()
            val db = p.getOrNull(1)?.toFloatOrNull()
            if (hz != null && db != null) hz to db else null
        }.sortedBy { it.first }

    fun serialize(points: List<Pair<Float, Float>>): String =
        points.joinToString(";") { "${it.first}:${it.second}" }

    /** Linear interpolation on a log-frequency axis, clamped at both ends. */
    fun interpolate(points: List<Pair<Float, Float>>, hz: Float): Float {
        if (points.isEmpty()) return 0f
        if (hz <= points.first().first) return points.first().second
        if (hz >= points.last().first) return points.last().second
        val i = points.indexOfFirst { it.first >= hz }
        val (f0, g0) = points[i - 1]
        val (f1, g1) = points[i]
        val t = (ln(hz) - ln(f0)) / (ln(f1) - ln(f0))
        return g0 + (g1 - g0) * t
    }
}

/**
 * Real android.media.audiofx effects bound to the player's audio session.
 * Nothing here is cosmetic: every slider change is written to the effect objects.
 */
class AudioEffectsController(
    private val settings: SettingsRepository,
    private val extras: ExtrasDao,
    private val scope: CoroutineScope,
) {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var sessionId = -1
    private var loaded = false
    private var persistJob: Job? = null

    private val _info = MutableStateFlow(EffectsInfo())
    val info: StateFlow<EffectsInfo> = _info.asStateFlow()

    private val _state = MutableStateFlow(EffectsState())
    val state: StateFlow<EffectsState> = _state.asStateFlow()

    val customPresets: Flow<List<EqPresetEntity>> = extras.observeEqPresets()

    init {
        scope.launch {
            val s = settings.current()
            _state.value = EffectsState(
                enabled = s.eqEnabled,
                levelsMb = s.eqLevelsMb,
                preset = s.eqPreset,
                bass = s.bassStrength,
                virtualizer = s.virtualizerStrength,
                trebleMb = s.trebleMb,
            )
            loaded = true
            normalizeLevels()
            applyToEffects()
        }
    }

    fun attach(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (audioSessionId == sessionId && equalizer != null) return
        releaseEffects()
        sessionId = audioSessionId
        equalizer = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
        bassBoost = runCatching { BassBoost(0, audioSessionId) }.getOrNull()
        virtualizer = runCatching { Virtualizer(0, audioSessionId) }.getOrNull()

        val eq = equalizer
        var centers = emptyList<Int>()
        var min = 0
        var max = 0
        if (eq != null) {
            runCatching {
                val n = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                min = range[0].toInt()
                max = range[1].toInt()
                centers = (0 until n).map { eq.getCenterFreq(it.toShort()) / 1000 }
            }
        }
        _info.value = EffectsInfo(
            eqAvailable = eq != null && centers.isNotEmpty(),
            bandCount = centers.size,
            minMb = min,
            maxMb = max,
            centerHz = centers,
            bassAvailable = runCatching { bassBoost?.strengthSupported == true }.getOrDefault(false),
            virtualizerAvailable = runCatching { virtualizer?.strengthSupported == true }.getOrDefault(false),
            trebleAvailable = centers.any { it >= 4000 },
        )
        normalizeLevels()
        applyToEffects()
    }

    private fun normalizeLevels() {
        val n = _info.value.bandCount
        if (n == 0) return
        _state.update { if (it.levelsMb.size == n) it else it.copy(levelsMb = List(n) { 0 }, preset = "Flat") }
    }

    private fun effectiveLevel(i: Int, s: EffectsState, info: EffectsInfo): Int {
        var level = s.levelsMb.getOrElse(i) { 0 }
        if (info.centerHz.getOrElse(i) { 0 } >= 4000) level += s.trebleMb
        return level.coerceIn(info.minMb, info.maxMb)
    }

    private fun applyToEffects() {
        if (!loaded) return
        val s = _state.value
        val info = _info.value
        equalizer?.let { eq ->
            runCatching {
                eq.setEnabled(s.enabled)
                if (s.enabled) {
                    for (i in 0 until info.bandCount) {
                        eq.setBandLevel(i.toShort(), effectiveLevel(i, s, info).toShort())
                    }
                }
            }
        }
        bassBoost?.let { b ->
            runCatching {
                b.setEnabled(s.enabled && s.bass > 0)
                if (b.strengthSupported) b.setStrength(s.bass.coerceIn(0, 1000).toShort())
            }
        }
        virtualizer?.let { v ->
            runCatching {
                v.setEnabled(s.enabled && s.virtualizer > 0)
                if (v.strengthSupported) v.setStrength(s.virtualizer.coerceIn(0, 1000).toShort())
            }
        }
    }

    // ---- user actions ----

    fun setEnabled(enabled: Boolean) = change { it.copy(enabled = enabled) }

    fun setBandLevel(band: Int, mb: Int) = change { s ->
        val info = _info.value
        val levels = s.levelsMb.toMutableList()
        if (band in levels.indices) levels[band] = mb.coerceIn(info.minMb, info.maxMb)
        s.copy(levelsMb = levels, preset = CUSTOM)
    }

    fun setBass(strength: Int) = change { it.copy(bass = strength.coerceIn(0, 1000)) }

    fun setVirtualizer(strength: Int) = change { it.copy(virtualizer = strength.coerceIn(0, 1000)) }

    fun setTreble(mb: Int) = change { it.copy(trebleMb = mb.coerceIn(-1200, 1200)) }

    fun applyPreset(name: String, curve: List<Pair<Float, Float>>) = change { s ->
        val info = _info.value
        val levels = info.centerHz.map { hz ->
            (EqPresets.interpolate(curve, hz.toFloat()) * 100f).roundToInt().coerceIn(info.minMb, info.maxMb)
        }
        s.copy(levelsMb = levels, preset = name, trebleMb = 0, enabled = true)
    }

    fun saveCurrentAsPreset(name: String) {
        val info = _info.value
        val s = _state.value
        if (name.isBlank() || info.bandCount == 0) return
        val points = info.centerHz.mapIndexed { i, hz -> hz.toFloat() to (effectiveLevel(i, s, info) / 100f) }
        scope.launch { extras.upsertEqPreset(EqPresetEntity(name.trim(), EqPresets.serialize(points))) }
        change { it.copy(preset = name.trim(), trebleMb = 0, levelsMb = points.map { p -> (p.second * 100).roundToInt() }) }
    }

    fun deleteCustomPreset(name: String) {
        scope.launch { extras.deleteEqPreset(name) }
        if (_state.value.preset == name) change { it.copy(preset = CUSTOM) }
    }

    private fun change(transform: (EffectsState) -> EffectsState) {
        _state.update(transform)
        applyToEffects()
        persistJob?.cancel()
        persistJob = scope.launch {
            delay(400)
            val s = _state.value
            settings.saveEq(s.enabled, s.levelsMb, s.preset, s.bass, s.virtualizer, s.trebleMb)
        }
    }

    private fun releaseEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
    }

    fun release() = releaseEffects()

    companion object {
        const val CUSTOM = "Custom"
    }
}
