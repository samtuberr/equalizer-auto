package com.samtuberr.autoeq

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.AudioEffect
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/** Watches for calls and playback, and keeps the equalizer on the matching curve. */
class EqService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var settings: Settings
    private lateinit var audio: AudioManager
    private lateinit var sessions: MediaSessionManager

    /** Live effects by audio session id. Key 0 is the whole output mix. */
    private val effects = mutableMapOf<Int, EqEffect>()
    private var controllers = emptyList<MediaController>()
    private var watchingSessions = false
    private var modeListener: Any? = null
    private var current: SoundContext? = null
    private var started = false

    // ---- triggers -------------------------------------------------------------------------

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) = refresh()
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { watchControllers(it.orEmpty()) }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onSessionDestroyed() = refresh()
    }

    /** Players that support equalizers announce their session ids with these broadcasts. */
    private val effectSessionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, 0)
            if (id <= 0 || !settings.perSession) return
            val app = intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: "unknown app"
            when (intent.action) {
                AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION -> {
                    EqState.log("$app opened session $id")
                    attach(id)
                }
                AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION -> {
                    EqState.log("$app closed session $id")
                    effects.remove(id)?.release()
                    showEffectStatus()
                }
            }
        }
    }

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when {
            key == Settings.KEY_PER_SESSION -> rebuildEffects()
            key?.startsWith("curve_") == true -> applyCurve()
        }
    }

    // ---- lifecycle ------------------------------------------------------------------------

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = Settings(this)
        audio = getSystemService(AudioManager::class.java)
        sessions = getSystemService(MediaSessionManager::class.java)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Equalizer status", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIFICATION_ID, notification())
            }
        } catch (e: IllegalStateException) {
            // Android 12+ may refuse when it restarts us in the background. Opening the app recovers.
            EqState.log("Android blocked a background restart: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            startWatching()
        }
        return START_STICKY
    }

    private fun startWatching() {
        EqState.serviceRunning = true
        EqState.log("Watching for audio")
        settings.prefs.registerOnSharedPreferenceChangeListener(prefsListener)

        val filter = IntentFilter().apply {
            addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
            addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
        }
        // Exported because the broadcasts come from other apps.
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(effectSessionReceiver, filter, RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(effectSessionReceiver, filter)
        }

        audio.registerAudioPlaybackCallback(playbackCallback, main)
        if (Build.VERSION.SDK_INT >= 31) {
            val l = AudioManager.OnModeChangedListener { refresh() }
            audio.addOnModeChangedListener(mainExecutor, l)
            modeListener = l
        } else {
            main.post(modePoll) // no mode callback before Android 12
        }
        watchMediaSessions()
        rebuildEffects()
        refresh()
    }

    private val modePoll = object : Runnable {
        override fun run() {
            refresh()
            main.postDelayed(this, 2000)
        }
    }

    override fun onDestroy() {
        instance = null
        main.removeCallbacksAndMessages(null)
        if (started) {
            settings.prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
            unregisterReceiver(effectSessionReceiver)
            audio.unregisterAudioPlaybackCallback(playbackCallback)
            if (Build.VERSION.SDK_INT >= 31) {
                (modeListener as? AudioManager.OnModeChangedListener)?.let(audio::removeOnModeChangedListener)
            }
            if (watchingSessions) sessions.removeOnActiveSessionsChangedListener(sessionsListener)
            controllers.forEach { it.unregisterCallback(controllerCallback) }
        }
        effects.values.forEach { it.release() }
        effects.clear()
        EqState.serviceRunning = false
        EqState.context = null
        EqState.effect = "Not attached"
        EqState.log("Stopped")
        super.onDestroy()
    }

    // ---- detection ------------------------------------------------------------------------

    /** Needs notification access; without it, Spotify is treated like any other audio. */
    private fun watchMediaSessions() {
        val listener = ComponentName(this, MediaAccessService::class.java)
        try {
            if (!watchingSessions) {
                sessions.addOnActiveSessionsChangedListener(sessionsListener, listener, main)
                watchingSessions = true
            }
            watchControllers(sessions.getActiveSessions(listener))
        } catch (_: SecurityException) {
            if (watchingSessions) {
                sessions.removeOnActiveSessionsChangedListener(sessionsListener)
                watchingSessions = false
            }
            watchControllers(emptyList())
            EqState.log("No notification access: can't tell Spotify from other apps")
        }
    }

    private fun watchControllers(now: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(controllerCallback) }
        controllers = now
        controllers.forEach { it.registerCallback(controllerCallback, main) }
        refresh()
    }

    private fun refresh() {
        val facts = AudioFacts(
            inCall = audio.mode == AudioManager.MODE_IN_CALL ||
                audio.mode == AudioManager.MODE_IN_COMMUNICATION,
            audioPlaying = audio.activePlaybackConfigurations.isNotEmpty(),
            playingPackages = controllers
                .filter { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                .map { it.packageName }.toSet(),
        )
        val next = selectContext(facts)
        if (next == current) return
        current = next
        EqState.context = next
        EqState.log(if (next == null) "Audio stopped" else "Detected: ${next.title}")
        applyCurve()
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
    }

    // ---- effect ---------------------------------------------------------------------------

    /** The two modes are exclusive; running both would equalize the same audio twice. */
    private fun rebuildEffects() {
        effects.values.forEach { it.release() }
        effects.clear()
        if (settings.perSession) {
            EqState.log("Per-app mode: restart playback so the player announces itself")
            showEffectStatus()
        } else {
            attach(0)
        }
    }

    private fun attach(session: Int) {
        effects.remove(session)?.release()
        EqEffect.attach(session)
            .onSuccess {
                effects[session] = it
                EqState.log("${it.name} attached to ${if (session == 0) "all audio" else "session $session"}")
                applyCurve()
            }
            .onFailure {
                EqState.log("Attach failed: ${it.message}")
                EqState.effect = "This phone refused the equalizer. Try the other mode."
            }
    }

    private fun applyCurve() {
        // In silence the last curve stays loaded, so the first notes are already equalized.
        val curve = current?.let(settings::curve)
        if (curve != null) {
            effects.values.forEach { fx ->
                runCatching { fx.apply(curve) }.onFailure { EqState.log("Apply failed: ${it.message}") }
            }
        }
        showEffectStatus()
    }

    private fun showEffectStatus() {
        EqState.effect = when {
            effects.isEmpty() && settings.perSession -> "Waiting for a player to announce itself"
            effects.isEmpty() -> "This phone refused the equalizer. Try the other mode."
            effects.values.any { !it.hasControl } -> "Another equalizer app has control"
            else -> "Attached (${effects.values.first().name})"
        }
    }

    private fun notification(): Notification =
        Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_eq)
            .setContentTitle("Auto EQ")
            .setContentText(current?.let { "Preset: ${it.title}" } ?: "Waiting for audio")
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    companion object {
        private const val CHANNEL = "status"
        private const val NOTIFICATION_ID = 1
        private var instance: EqService? = null

        fun start(context: Context) {
            context.startForegroundService(Intent(context, EqService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, EqService::class.java))
        }

        /** Notification access was granted or revoked while running. */
        fun listenerChanged() {
            instance?.let { s -> s.main.post { if (s.started) s.watchMediaSessions() } }
        }
    }
}
