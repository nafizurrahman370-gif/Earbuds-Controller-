package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure Kotlin real-time PCM synthesizer using Android's AudioTrack API (zero external audio assets).
 * Generates a continuous deep sub-bass + harmonic synth groove so users can immediately audition
 * Bass Boost, Equalizer bands (60Hz..14kHz), 3D Surround, and Volume Boost.
 */
class BassTestSynthesizer(
    private val scope: CoroutineScope,
    private val onSessionStarted: (audioSessionId: Int) -> Unit,
    private val onSessionStopped: () -> Unit,
    private val onLevelChanged: (Float) -> Unit
) {
    private var synthJob: Job? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    var isPlaying: Boolean = false
        private set

    fun start() {
        if (isPlaying) return
        isPlaying = true

        synthJob = scope.launch(Dispatchers.Default) {
            val sampleRate = 44100
            val minBuffer = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBuffer * 2)
                    .build()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize AudioTrack", t)
                isPlaying = false
                onLevelChanged(0f)
                onSessionStopped()
                return@launch
            }

            audioTrack = track
            val sessionId = try {
                track.audioSessionId
            } catch (_: Throwable) {
                0
            }

            try {
                track.play()
                onSessionStarted(sessionId)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to start AudioTrack playback", t)
                cleanupTrack(track)
                isPlaying = false
                onLevelChanged(0f)
                onSessionStopped()
                return@launch
            }

            // 124 BPM rich bass + stereo pad + crisp rhythmic pluck & shimmer
            val framesPerChunk = 1024
            val pcmBuffer = ShortArray(framesPerChunk * 2) // Stereo L/R

            val bpm = 124.0
            val beatDurationSec = 60.0 / bpm
            val sixteenthDurationSec = beatDurationSec / 4.0

            // 4-bar chord/bass progression: A1 (55Hz), F1 (43.65Hz), G1 (49.0Hz), E1 (41.2Hz)
            val bassNotesHz = doubleArrayOf(55.0, 43.65, 49.0, 41.2)
            val chordRootsHz = doubleArrayOf(220.0, 174.61, 196.0, 164.81)
            val chordThirdsHz = doubleArrayOf(261.63, 220.0, 246.94, 196.0)
            val chordFifthsHz = doubleArrayOf(329.63, 261.63, 293.66, 246.94)
            val pluckNotesHz = doubleArrayOf(880.0, 659.25, 783.99, 523.25, 659.25, 987.77, 783.99, 659.25)

            var sampleIndex = 0L
            var kickPhase = 0.0
            var subPhase = 0.0
            var midBassPhase = 0.0
            var padPhase1 = 0.0
            var padPhase2 = 0.0
            var padPhase3 = 0.0
            var pluckPhase = 0.0
            var noiseSeed = 22222L

            val twoPi = 2.0 * PI
            val invSampleRate = 1.0 / sampleRate

            try {
                while (isActive && isPlaying) {
                    var sumSquares = 0.0

                    for (i in 0 until framesPerChunk) {
                        val t = sampleIndex * invSampleRate
                        val totalBeats = t / beatDurationSec
                        val barIndex = ((totalBeats / 4.0).toInt()) % 4
                        val beatPos = t % beatDurationSec
                        val sixteenthIndex = (t / sixteenthDurationSec).toInt()
                        val sixteenthPos = t % sixteenthDurationSec

                        // 1. Deep 808 Kick Drum (150Hz -> 42Hz exponential pitch drop on every beat)
                        val kickEnv = exp(-beatPos * 9.5)
                        val kickFreq = 42.0 + 115.0 * exp(-beatPos * 38.0)
                        kickPhase += twoPi * kickFreq * invSampleRate
                        val kick = sin(kickPhase) * kickEnv * 0.52

                        // 2. Continuous Sub-Bass + Warm 2nd Harmonic (highlights 60Hz & 230Hz + BassBoost)
                        val subFreq = bassNotesHz[barIndex]
                        subPhase += twoPi * subFreq * invSampleRate
                        midBassPhase += twoPi * (subFreq * 2.0) * invSampleRate
                        // Sidechain duck slightly on kick transient for clean punch
                        val sidechain = (1.0 - exp(-beatPos * 14.0)).coerceIn(0.25, 1.0)
                        val subBass = (sin(subPhase) * 0.42 + sin(midBassPhase) * 0.14) * sidechain

                        // 3. Stereo Warm Pad (highlights 910Hz, 3.6kHz & Virtualizer 3D width)
                        padPhase1 += twoPi * chordRootsHz[barIndex] * invSampleRate
                        padPhase2 += twoPi * (chordThirdsHz[barIndex] * 1.003) * invSampleRate
                        padPhase3 += twoPi * (chordFifthsHz[barIndex] * 0.997) * invSampleRate
                        val padL = (sin(padPhase1) * 0.10 + sin(padPhase2) * 0.09) * sidechain
                        val padR = (sin(padPhase1) * 0.10 + sin(padPhase3) * 0.09) * sidechain

                        // 4. Crisp High-Mid Pluck on 8th-note syncopation (highlights 3.6kHz+)
                        val pluckNote = pluckNotesHz[sixteenthIndex % pluckNotesHz.size]
                        val isPluckStep = (sixteenthIndex % 2 == 0)
                        val pluckEnv = if (isPluckStep) exp(-sixteenthPos * 16.0) else 0.0
                        pluckPhase += twoPi * pluckNote * invSampleRate
                        val pluck = (sin(pluckPhase) * 0.7 + sin(pluckPhase * 2.0) * 0.3) * pluckEnv * 0.12
                        val pluckPan = if ((sixteenthIndex / 2) % 2 == 0) 0.75 else 0.25

                        // 5. Crisp Hi-Hat Shimmer on off-beats (highlights 14kHz air band)
                        val isHatStep = (sixteenthIndex % 2 == 1)
                        val hatEnv = if (isHatStep) exp(-sixteenthPos * 55.0) else 0.0
                        noiseSeed = (noiseSeed * 1103515245L + 12345L) and 0x7fffffffL
                        val white = (noiseSeed.toDouble() / 0x7fffffff.toDouble()) * 2.0 - 1.0
                        val hiHat = white * hatEnv * 0.08

                        // Mix & soft-clip with tanh for warm headroom
                        val rawL = kick + subBass + padL + pluck * (1.0 - pluckPan) + hiHat * 0.9
                        val rawR = kick + subBass + padR + pluck * pluckPan + hiHat * 1.1

                        val limitedL = tanh(rawL * 1.05) * 0.85
                        val limitedR = tanh(rawR * 1.05) * 0.85

                        pcmBuffer[i * 2] = (limitedL * Short.MAX_VALUE).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                        pcmBuffer[i * 2 + 1] = (limitedR * Short.MAX_VALUE).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

                        val mono = (limitedL + limitedR) * 0.5
                        sumSquares += mono * mono
                        sampleIndex++
                    }

                    // Keep phases bounded to preserve floating-point precision during long playback
                    if (kickPhase > 1e6) kickPhase %= twoPi
                    if (subPhase > 1e6) subPhase %= twoPi
                    if (midBassPhase > 1e6) midBassPhase %= twoPi
                    if (padPhase1 > 1e6) padPhase1 %= twoPi
                    if (padPhase2 > 1e6) padPhase2 %= twoPi
                    if (padPhase3 > 1e6) padPhase3 %= twoPi
                    if (pluckPhase > 1e6) pluckPhase %= twoPi

                    val rms = sqrt(sumSquares / framesPerChunk).toFloat().coerceIn(0f, 1f)
                    onLevelChanged((rms * 1.6f).coerceIn(0f, 1f))

                    val written = track.write(pcmBuffer, 0, pcmBuffer.size, AudioTrack.WRITE_BLOCKING)
                    if (written < 0) break
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Synthesizer loop interrupted", t)
            } finally {
                cleanupTrack(track)
                isPlaying = false
                onLevelChanged(0f)
                onSessionStopped()
            }
        }
    }

    fun stop() {
        isPlaying = false
        try {
            audioTrack?.pause()
            audioTrack?.flush()
        } catch (_: Throwable) {
        }
        synthJob?.cancel()
        synthJob = null
    }

    private fun cleanupTrack(track: AudioTrack) {
        try {
            track.pause()
            track.flush()
            track.stop()
        } catch (_: Throwable) {
        }
        try {
            track.release()
        } catch (_: Throwable) {
        }
        if (audioTrack === track) {
            audioTrack = null
        }
    }

    companion object {
        private const val TAG = "BassTestSynthesizer"
    }
}
