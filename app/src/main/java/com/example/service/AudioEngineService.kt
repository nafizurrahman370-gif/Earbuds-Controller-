package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.audio.AudioDeviceMonitor
import com.example.audio.AudioEffectsController
import com.example.audio.AudioEngineBackend
import com.example.audio.AudioEngineRepository
import com.example.audio.BassTestSynthesizer
import com.example.model.AudioEngineState
import com.example.model.EngineStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Foreground Service (mediaPlayback) owning all native Android AudioEffect instances,
 * AudioDeviceMonitor, real-time AudioTrack bass synthesizer, and dynamic audio session tracking.
 */
class AudioEngineService : Service(), AudioEngineBackend {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val effectsController = AudioEffectsController()

    private lateinit var deviceMonitor: AudioDeviceMonitor
    private lateinit var synthesizer: BassTestSynthesizer

    // Ordered map of active third-party app audio sessions (sessionId -> packageName)
    private val activeAppSessions = LinkedHashMap<Int, String?>()

    @Volatile
    private var testToneSessionId: Int? = null

    private var isReceiverRegistered = false

    private val audioSessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val sessionId = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioEffect.ERROR_BAD_VALUE)
            if (sessionId <= 0) return
            val pkg = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME)

            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    synchronized(activeAppSessions) {
                        activeAppSessions.remove(sessionId)
                        activeAppSessions[sessionId] = pkg
                    }
                    Log.d(TAG, "Opened audio session $sessionId from $pkg")
                    if (!AudioEngineRepository.state.value.forceGlobalMix) {
                        reattachTargetSession()
                    }
                }

                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    synchronized(activeAppSessions) {
                        activeAppSessions.remove(sessionId)
                    }
                    Log.d(TAG, "Closed audio session $sessionId from $pkg")
                    if (!AudioEngineRepository.state.value.forceGlobalMix) {
                        reattachTargetSession()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        AudioEngineRepository.ensureInitialized(applicationContext)
        createNotificationChannel()

        synthesizer = BassTestSynthesizer(
            scope = serviceScope,
            onSessionStarted = { sessionId ->
                testToneSessionId = sessionId
                AudioEngineRepository.onTestToneStateChanged(true)
                // If auto-session tracking is active OR global mix failed to attach Equalizer,
                // attach directly to the AudioTrack's session so user always hears real-time EQ/Bass.
                val forceGlobal = AudioEngineRepository.state.value.forceGlobalMix
                if (!forceGlobal || !effectsController.hasWorkingEqualizer()) {
                    reattachTargetSession()
                }
            },
            onSessionStopped = {
                val hadTestSession = testToneSessionId != null
                testToneSessionId = null
                AudioEngineRepository.onTestToneStateChanged(false)
                if (hadTestSession) {
                    reattachTargetSession()
                }
            },
            onLevelChanged = { level ->
                AudioEngineRepository.onTestToneLevelChanged(level)
            }
        )

        deviceMonitor = AudioDeviceMonitor(applicationContext) { device, btPermMissing ->
            AudioEngineRepository.onDeviceChanged(device, btPermMissing)
        }
        deviceMonitor.start()

        registerAudioSessionReceiver()
        AudioEngineRepository.attachBackend(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TURN_OFF -> {
                synthesizer.stop()
                AudioEngineRepository.setMasterEnabled(false)
                effectsController.releaseAll()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_REFRESH_DEVICES -> {
                deviceMonitor.refreshCurrentDevice()
            }

            ACTION_START_TEST_SOUND -> {
                promoteToForeground(AudioEngineRepository.state.value)
                reattachTargetSession()
                synthesizer.start()
                return START_STICKY
            }
        }

        promoteToForeground(AudioEngineRepository.state.value)
        reattachTargetSession()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        synthesizer.stop()
        unregisterAudioSessionReceiver()
        deviceMonitor.stop()
        effectsController.releaseAll()
        AudioEngineRepository.detachBackend(this)
        serviceScope.cancel()
        super.onDestroy()
    }

    // --- AudioEngineBackend callbacks ---

    override fun onSyncRequested(state: AudioEngineState) {
        if (!effectsController.isAttachedTo(resolveTargetSession().first)) {
            reattachTargetSession()
        } else {
            val effectiveEnabled = AudioEngineRepository.isEffectivelyEnabled(state)
            effectsController.setAllBandLevels(state.bands.map { it.levelMb })
            effectsController.setBassStrength(state.bassStrength, effectiveEnabled)
            effectsController.setVirtualizerStrength(state.virtualizerStrength, effectiveEnabled)
            effectsController.setLoudnessGain(state.loudnessGainMb, effectiveEnabled)
            effectsController.setMasterEnabled(
                enabled = effectiveEnabled,
                bassStrength = state.bassStrength,
                virtualizerStrength = state.virtualizerStrength,
                loudnessGainMb = state.loudnessGainMb
            )
            updateNotification(state)
        }
    }

    override fun onMasterToggled(enabled: Boolean, state: AudioEngineState) {
        effectsController.setMasterEnabled(
            enabled = enabled,
            bassStrength = state.bassStrength,
            virtualizerStrength = state.virtualizerStrength,
            loudnessGainMb = state.loudnessGainMb
        )
        updateNotification(state)
    }

    override fun onBandLevelChanged(bandIndex: Int, levelMb: Int) {
        effectsController.setBandLevel(bandIndex, levelMb)
    }

    override fun onAllBandLevelsChanged(levelsMb: List<Int>) {
        effectsController.setAllBandLevels(levelsMb)
    }

    override fun onBassChanged(strength: Int, effectiveEnabled: Boolean) {
        effectsController.setBassStrength(strength, effectiveEnabled)
    }

    override fun onVirtualizerChanged(strength: Int, effectiveEnabled: Boolean) {
        effectsController.setVirtualizerStrength(strength, effectiveEnabled)
    }

    override fun onLoudnessChanged(gainMb: Int, effectiveEnabled: Boolean) {
        effectsController.setLoudnessGain(gainMb, effectiveEnabled)
    }

    override fun onForceGlobalMixChanged(forceGlobal: Boolean) {
        reattachTargetSession()
    }

    override fun onToggleTestSound(play: Boolean) {
        if (play) {
            synthesizer.start()
        } else {
            synthesizer.stop()
        }
    }

    override fun onUpdateNotification(state: AudioEngineState) {
        updateNotification(state)
    }

    // --- Dual-Mode Audio Session Resolution ---

    private fun resolveTargetSession(): Pair<Int, String?> {
        val state = AudioEngineRepository.state.value
        val activeTestSession = testToneSessionId

        if (state.forceGlobalMix) {
            // If test tone is playing and Global Mix (0) lacks EQ on this hardware, use test session
            if (activeTestSession != null && activeTestSession > 0 && !effectsController.hasWorkingEqualizer()) {
                return activeTestSession to packageName
            }
            return 0 to null
        }

        // Auto-Session Tracking Mode: prefer active test synth, else latest third-party player session, else Global Mix (0)
        if (activeTestSession != null && activeTestSession > 0) {
            return activeTestSession to packageName
        }

        val latestExternal = synchronized(activeAppSessions) {
            activeAppSessions.entries.lastOrNull()
        }
        return if (latestExternal != null && latestExternal.key > 0) {
            latestExternal.key to latestExternal.value
        } else {
            0 to null
        }
    }

    private fun reattachTargetSession() {
        val state = AudioEngineRepository.state.value
        val (targetSessionId, targetPackage) = resolveTargetSession()
        val effectiveEnabled = AudioEngineRepository.isEffectivelyEnabled(state)

        val config = effectsController.attachToSession(
            sessionId = targetSessionId,
            enabled = effectiveEnabled,
            desiredBandLevelsMb = state.bands.map { it.levelMb },
            bassStrength = state.bassStrength,
            virtualizerStrength = state.virtualizerStrength,
            loudnessGainMb = state.loudnessGainMb
        )

        AudioEngineRepository.onHardwareConfigUpdated(
            config = config,
            activePackage = targetPackage,
            isGlobalMix = targetSessionId == 0
        )
    }

    // --- BroadcastReceiver Registration ---

    private fun registerAudioSessionReceiver() {
        if (isReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        try {
            ContextCompat.registerReceiver(
                this,
                audioSessionReceiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            isReceiverRegistered = true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed registering audio session receiver", t)
        }
    }

    private fun unregisterAudioSessionReceiver() {
        if (!isReceiverRegistered) return
        try {
            unregisterReceiver(audioSessionReceiver)
        } catch (_: Throwable) {
        }
        isReceiverRegistered = false
    }

    // --- Ongoing Foreground Notification ---

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(state: AudioEngineState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPending = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val turnOffIntent = Intent(this, AudioEngineService::class.java).apply {
            action = ACTION_TURN_OFF
        }
        val turnOffPending = PendingIntent.getService(
            this,
            1,
            turnOffIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val statusLabel = when (state.engineStatus) {
            EngineStatus.ACTIVE_GLOBAL -> getString(R.string.status_active_global)
            EngineStatus.ACTIVE_APP_SESSION -> getString(R.string.status_active_session)
            EngineStatus.AUTO_DISABLED_SPEAKER -> getString(R.string.status_auto_disabled_speaker)
            EngineStatus.PAUSED -> getString(R.string.status_paused)
        }

        val title = "${getString(R.string.app_name)} • ${state.activePresetName}"
        val content = "${state.connectedDevice.name} • $statusLabel"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_eq)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppPending)
            .addAction(
                0,
                getString(R.string.notification_action_turn_off),
                turnOffPending
            )
            .build()
    }

    private fun promoteToForeground(state: AudioEngineState) {
        val notification = buildNotification(state)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unable to promote AudioEngineService to foreground", t)
        }
    }

    private fun updateNotification(state: AudioEngineState) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(NOTIFICATION_ID, buildNotification(state))
        } catch (_: Throwable) {
        }
    }

    private fun stopForegroundCompat() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val TAG = "AudioEngineService"
        private const val CHANNEL_ID = "pulseeq_audio_engine"
        private const val NOTIFICATION_ID = 1042

        const val ACTION_START_OR_SYNC = "com.example.action.START_OR_SYNC"
        const val ACTION_TURN_OFF = "com.example.action.TURN_OFF"
        const val ACTION_REFRESH_DEVICES = "com.example.action.REFRESH_DEVICES"
        const val ACTION_START_TEST_SOUND = "com.example.action.START_TEST_SOUND"

        fun startEngine(context: Context) {
            val intent = Intent(context, AudioEngineService::class.java).apply {
                action = ACTION_START_OR_SYNC
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed starting foreground service, falling back to startService", t)
                try {
                    context.startService(intent)
                } catch (_: Throwable) {
                }
            }
        }

        fun startWithTestSound(context: Context) {
            val intent = Intent(context, AudioEngineService::class.java).apply {
                action = ACTION_START_TEST_SOUND
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (t: Throwable) {
                try {
                    context.startService(intent)
                } catch (_: Throwable) {
                }
            }
        }

        fun refreshDevices(context: Context) {
            if (!AudioEngineRepository.state.value.isServiceRunning) return
            val intent = Intent(context, AudioEngineService::class.java).apply {
                action = ACTION_REFRESH_DEVICES
            }
            try {
                context.startService(intent)
            } catch (_: Throwable) {
            }
        }
    }
}
