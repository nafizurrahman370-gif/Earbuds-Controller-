package com.example.audio

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.util.Log
import com.example.model.EffectSupport
import com.example.model.EqBandInfo
import com.example.model.formatFrequencyHz

data class HardwareAudioConfig(
    val sessionId: Int,
    val minBandLevelMb: Int,
    val maxBandLevelMb: Int,
    val bands: List<EqBandInfo>,
    val support: EffectSupport
)

/**
 * Thread-safe, crash-proof owner of native Android AudioEffect instances.
 * Wraps every creation, query, parameter mutation, and release in try-catch blocks
 * and always releases prior effect instances before attaching to a new audio session.
 */
class AudioEffectsController {

    private val lock = Any()

    private var currentSessionId: Int = -1
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    private var cachedMinBandMb: Int = -1500
    private var cachedMaxBandMb: Int = 1500
    private var cachedBandMeta: List<Pair<Int, String>> = emptyList()
    private var cachedSupport: EffectSupport = EffectSupport()

    fun attachToSession(
        sessionId: Int,
        enabled: Boolean,
        desiredBandLevelsMb: List<Int>,
        bassStrength: Int,
        virtualizerStrength: Int,
        loudnessGainMb: Int
    ): HardwareAudioConfig = synchronized(lock) {
        // Always cleanly release existing effects first to prevent effect-slot leaks
        releaseAllLocked()

        currentSessionId = sessionId

        var eqSupported = false
        var minMb = -1500
        var maxMb = 1500
        val bandsList = mutableListOf<EqBandInfo>()

        // 1. Initialize Equalizer dynamically from device hardware
        try {
            val eq = Equalizer(0, sessionId)
            val numBands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            if (numBands > 0 && range != null && range.size >= 2) {
                minMb = range[0].toInt()
                maxMb = range[1].toInt()
                eqSupported = true
                equalizer = eq

                val meta = mutableListOf<Pair<Int, String>>()
                for (i in 0 until numBands) {
                    val centerHz = try {
                        (eq.getCenterFreq(i.toShort()) / 1000).coerceAtLeast(20)
                    } catch (_: Throwable) {
                        60 * (1 shl i)
                    }
                    val label = formatFrequencyHz(centerHz)
                    meta.add(centerHz to label)
                    val targetLevel = desiredBandLevelsMb.getOrElse(i) { 0 }.coerceIn(minMb, maxMb)
                    try {
                        eq.setBandLevel(i.toShort(), targetLevel.toShort())
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed setting initial band $i level", t)
                    }
                    bandsList.add(
                        EqBandInfo(
                            index = i,
                            centerFreqHz = centerHz,
                            label = label,
                            levelMb = targetLevel
                        )
                    )
                }
                cachedBandMeta = meta
                try {
                    eq.enabled = enabled
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed enabling Equalizer", t)
                }
            } else {
                safeReleaseEqualizer(eq)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Equalizer unsupported or failed on session $sessionId", t)
            eqSupported = false
        }

        // 2. Initialize BassBoost
        var bassSupported = false
        try {
            val bb = BassBoost(0, sessionId)
            if (bb.strengthSupported) {
                bassBoost = bb
                bassSupported = true
                try {
                    bb.setStrength(bassStrength.coerceIn(0, 1000).toShort())
                    bb.enabled = enabled && bassStrength > 0
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed applying initial BassBoost", t)
                }
            } else {
                safeReleaseBassBoost(bb)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "BassBoost unsupported on session $sessionId", t)
            bassSupported = false
        }

        // 3. Initialize Virtualizer (3D Surround)
        var virtSupported = false
        try {
            val virt = Virtualizer(0, sessionId)
            if (virt.strengthSupported) {
                virtualizer = virt
                virtSupported = true
                try {
                    virt.setStrength(virtualizerStrength.coerceIn(0, 1000).toShort())
                    virt.enabled = enabled && virtualizerStrength > 0
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed applying initial Virtualizer", t)
                }
            } else {
                safeReleaseVirtualizer(virt)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Virtualizer unsupported on session $sessionId", t)
            virtSupported = false
        }

        // 4. Initialize LoudnessEnhancer (safely capped 0..1500 mB)
        var loudnessSupported = false
        try {
            val le = LoudnessEnhancer(sessionId)
            loudnessEnhancer = le
            loudnessSupported = true
            try {
                le.setTargetGain(loudnessGainMb.coerceIn(0, MAX_LOUDNESS_MB))
                le.enabled = enabled && loudnessGainMb > 0
            } catch (t: Throwable) {
                Log.w(TAG, "Failed applying initial LoudnessEnhancer", t)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "LoudnessEnhancer unsupported on session $sessionId", t)
            loudnessSupported = false
        }

        cachedMinBandMb = minMb
        cachedMaxBandMb = maxMb
        cachedSupport = EffectSupport(
            equalizer = eqSupported,
            bassBoost = bassSupported,
            virtualizer = virtSupported,
            loudness = loudnessSupported
        )

        HardwareAudioConfig(
            sessionId = sessionId,
            minBandLevelMb = minMb,
            maxBandLevelMb = maxMb,
            bands = bandsList,
            support = cachedSupport
        )
    }

    fun isAttachedTo(sessionId: Int): Boolean = synchronized(lock) {
        currentSessionId == sessionId && (equalizer != null || bassBoost != null || virtualizer != null || loudnessEnhancer != null)
    }

    fun hasWorkingEqualizer(): Boolean = synchronized(lock) { equalizer != null }

    fun setMasterEnabled(
        enabled: Boolean,
        bassStrength: Int,
        virtualizerStrength: Int,
        loudnessGainMb: Int
    ) = synchronized(lock) {
        try {
            equalizer?.enabled = enabled
        } catch (t: Throwable) {
            Log.w(TAG, "Error toggling Equalizer enabled", t)
        }
        try {
            bassBoost?.enabled = enabled && bassStrength > 0
        } catch (t: Throwable) {
            Log.w(TAG, "Error toggling BassBoost enabled", t)
        }
        try {
            virtualizer?.enabled = enabled && virtualizerStrength > 0
        } catch (t: Throwable) {
            Log.w(TAG, "Error toggling Virtualizer enabled", t)
        }
        try {
            loudnessEnhancer?.enabled = enabled && loudnessGainMb > 0
        } catch (t: Throwable) {
            Log.w(TAG, "Error toggling LoudnessEnhancer enabled", t)
        }
    }

    fun setBandLevel(bandIndex: Int, levelMb: Int) {
        synchronized(lock) {
            val eq = equalizer ?: return
            val clamped = levelMb.coerceIn(cachedMinBandMb, cachedMaxBandMb)
            try {
                eq.setBandLevel(bandIndex.toShort(), clamped.toShort())
            } catch (t: Throwable) {
                Log.w(TAG, "Error setting band $bandIndex to $clamped mB", t)
            }
        }
    }

    fun setAllBandLevels(levelsMb: List<Int>) {
        synchronized(lock) {
            val eq = equalizer ?: return
            val count = cachedBandMeta.size
            for (i in 0 until count) {
                val clamped = levelsMb.getOrElse(i) { 0 }.coerceIn(cachedMinBandMb, cachedMaxBandMb)
                try {
                    eq.setBandLevel(i.toShort(), clamped.toShort())
                } catch (t: Throwable) {
                    Log.w(TAG, "Error setting band $i", t)
                }
            }
        }
    }

    fun setBassStrength(strength: Int, masterEnabled: Boolean) {
        synchronized(lock) {
            val bb = bassBoost ?: return
            val clamped = strength.coerceIn(0, 1000)
            try {
                bb.setStrength(clamped.toShort())
                bb.enabled = masterEnabled && clamped > 0
            } catch (t: Throwable) {
                Log.w(TAG, "Error setting BassBoost strength $clamped", t)
            }
        }
    }

    fun setVirtualizerStrength(strength: Int, masterEnabled: Boolean) {
        synchronized(lock) {
            val virt = virtualizer ?: return
            val clamped = strength.coerceIn(0, 1000)
            try {
                virt.setStrength(clamped.toShort())
                virt.enabled = masterEnabled && clamped > 0
            } catch (t: Throwable) {
                Log.w(TAG, "Error setting Virtualizer strength $clamped", t)
            }
        }
    }

    fun setLoudnessGain(gainMb: Int, masterEnabled: Boolean) {
        synchronized(lock) {
            val le = loudnessEnhancer ?: return
            val clamped = gainMb.coerceIn(0, MAX_LOUDNESS_MB)
            try {
                le.setTargetGain(clamped)
                le.enabled = masterEnabled && clamped > 0
            } catch (t: Throwable) {
                Log.w(TAG, "Error setting LoudnessEnhancer gain $clamped mB", t)
            }
        }
    }

    fun releaseAll() = synchronized(lock) {
        releaseAllLocked()
    }

    private fun releaseAllLocked() {
        safeReleaseEqualizer(equalizer)
        equalizer = null

        safeReleaseBassBoost(bassBoost)
        bassBoost = null

        safeReleaseVirtualizer(virtualizer)
        virtualizer = null

        safeReleaseLoudness(loudnessEnhancer)
        loudnessEnhancer = null

        currentSessionId = -1
    }

    private fun safeReleaseEqualizer(eq: Equalizer?) {
        try {
            eq?.enabled = false
        } catch (_: Throwable) {
        }
        try {
            eq?.release()
        } catch (_: Throwable) {
        }
    }

    private fun safeReleaseBassBoost(bb: BassBoost?) {
        try {
            bb?.enabled = false
        } catch (_: Throwable) {
        }
        try {
            bb?.release()
        } catch (_: Throwable) {
        }
    }

    private fun safeReleaseVirtualizer(virt: Virtualizer?) {
        try {
            virt?.enabled = false
        } catch (_: Throwable) {
        }
        try {
            virt?.release()
        } catch (_: Throwable) {
        }
    }

    private fun safeReleaseLoudness(le: LoudnessEnhancer?) {
        try {
            le?.enabled = false
        } catch (_: Throwable) {
        }
        try {
            le?.release()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "AudioEffectsController"
        const val MAX_LOUDNESS_MB = 1500
    }
}
