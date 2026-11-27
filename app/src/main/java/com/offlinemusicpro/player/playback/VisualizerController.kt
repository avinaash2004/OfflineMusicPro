package com.offlinemusicpro.player.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

/** One animation frame. [bars] and [wave] are normalised 0..1 and -1..1. */
class VisualizerFrame(
    val bars: FloatArray = FloatArray(BAR_COUNT),
    val wave: FloatArray = FloatArray(WAVE_POINTS),
    val id: Long = 0L,
) {
    companion object {
        const val BAR_COUNT = 48
        const val WAVE_POINTS = 256
    }
}

/**
 * Wraps android.media.audiofx.Visualizer. It is only enabled while the visualizer
 * screen is visible and audio is playing, so it costs nothing otherwise.
 * Requires RECORD_AUDIO (Android's rule for Visualizer); no audio is recorded.
 */
class VisualizerController(private val context: Context) {
    private var visualizer: Visualizer? = null
    private var sessionId = -1
    private val smoothed = FloatArray(VisualizerFrame.BAR_COUNT)
    private var latestWave = FloatArray(VisualizerFrame.WAVE_POINTS)
    private var counter = 0L

    private val _frame = MutableStateFlow(VisualizerFrame())
    val frame: StateFlow<VisualizerFrame> = _frame.asStateFlow()

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    /** Returns false when permission is missing or the device cannot create a Visualizer. */
    fun start(audioSessionId: Int): Boolean {
        if (visualizer != null && sessionId == audioSessionId) return true
        stop()
        if (audioSessionId <= 0 || !hasPermission()) return false
        return try {
            val v = Visualizer(audioSessionId)
            v.setEnabled(false)
            val size = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
            v.setCaptureSize(size)
            v.setDataCaptureListener(listener, Visualizer.getMaxCaptureRate(), true, true)
            v.setEnabled(true)
            visualizer = v
            sessionId = audioSessionId
            true
        } catch (e: Exception) {
            stop()
            false
        }
    }

    fun stop() {
        visualizer?.let {
            runCatching { it.setEnabled(false) }
            runCatching { it.release() }
        }
        visualizer = null
        sessionId = -1
        smoothed.fill(0f)
        _frame.value = VisualizerFrame()
    }

    private val listener = object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(v: Visualizer, waveform: ByteArray, samplingRate: Int) {
            val out = FloatArray(VisualizerFrame.WAVE_POINTS)
            val step = waveform.size.toFloat() / out.size
            for (i in out.indices) {
                val b = waveform[(i * step).toInt().coerceAtMost(waveform.size - 1)].toInt() and 0xFF
                out[i] = (b - 128) / 128f
            }
            latestWave = out
        }

        override fun onFftDataCapture(v: Visualizer, fft: ByteArray, samplingRate: Int) {
            val n = fft.size / 2 // complex bins; index 0 holds DC/Nyquist
            if (n < 2) return
            val mags = FloatArray(n)
            for (k in 1 until n) {
                val re = fft[2 * k].toFloat()
                val im = fft[2 * k + 1].toFloat()
                mags[k] = hypot(re, im)
            }
            val bars = VisualizerFrame.BAR_COUNT
            val bins = (n - 1).toDouble()
            for (i in 0 until bars) {
                val lo = bins.pow(i.toDouble() / bars).toInt().coerceAtLeast(1)
                val hi = bins.pow((i + 1).toDouble() / bars).toInt().coerceAtLeast(lo + 1).coerceAtMost(n)
                var peak = 0f
                for (k in lo until hi) if (mags[k] > peak) peak = mags[k]
                val target = (ln(1f + peak) / ln(1f + 128f)).coerceIn(0f, 1f)
                // Fast attack, slower decay keeps the bars smooth.
                smoothed[i] = if (target > smoothed[i]) smoothed[i] + (target - smoothed[i]) * 0.65f
                else smoothed[i] + (target - smoothed[i]) * 0.2f
            }
            _frame.value = VisualizerFrame(smoothed.copyOf(), latestWave, ++counter)
        }
    }
}
