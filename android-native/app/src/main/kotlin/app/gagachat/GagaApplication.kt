package app.gagachat

import android.app.Application
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import app.gagachat.core.common.di.ApplicationScope
import app.gagachat.core.common.diagnostics.AnrWatchdog
import app.gagachat.core.common.diagnostics.BackgroundFailureMonitor
import app.gagachat.core.data.repository.AuthRepository
import app.gagachat.core.data.repository.MediaRepository
import app.gagachat.core.data.repository.UserRepository
import app.gagachat.core.data.preferences.SettingsPreferences
import app.gagachat.core.data.sync.RealtimeCoordinator
import app.gagachat.diagnostics.CrashReporter
import app.gagachat.diagnostics.CrashlyticsSink
import com.google.firebase.analytics.FirebaseAnalytics
import app.gagachat.push.NotificationChannels
import app.gagachat.updates.UpdateScheduler
import app.gagachat.core.data.updates.UpdatePreferences
import coil.imageLoader
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Application entry point (PDF §2.1 `app`). Wires Hilt, provides the
 * WorkManager configuration (so workers can be Hilt-injected) and creates the
 * notification channels used by push and calls (PDF §8).
 *
 * It also owns the process-wide [RealtimeCoordinator] so the realtime socket is
 * connected for the whole app lifetime — the fast path for message deltas — with
 * the periodic sync workers acting as the offline safety net (PDF §4).
 */
@HiltAndroidApp
class GagaApplication : Application(), Configuration.Provider, ImageLoaderFactory {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var realtimeCoordinator: RealtimeCoordinator

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var authRepository: AuthRepository

    @Inject
    lateinit var userRepository: UserRepository

    @Inject
    lateinit var mediaRepository: MediaRepository

    @Inject
    lateinit var settingsPreferences: SettingsPreferences

    @Inject
    lateinit var updateScheduler: UpdateScheduler

    @Inject
    lateinit var updatePreferences: UpdatePreferences

    /** Cached privacy flag — when false we never advertise "online" (Master Spec §C). */
    @Volatile
    @javax.inject.Inject lateinit var userDao: app.gagachat.core.database.dao.UserDao
    private var shareLastSeen: Boolean = false

    /** Periodic presence heartbeat, alive only while the app is foregrounded. */
    private var presenceJob: Job? = null

    /** Detects a blocked UI thread (an ANR) that the crash handler cannot see. */
    private var anrWatchdog: AnrWatchdog? = null

    override fun onCreate() {
        super.onCreate()
        // Install crash capture first (idempotent with the androidx.startup
        // initializer) so any failure below is written to a retrievable file.
        CrashReporter.install(this)
        installDiagnostics()
        // None of the work below is required to show the first frame, so a
        // failure here must never take the whole app down.
        runCatching { NotificationChannels.createAll(this) }
            .onFailure { Log.w(TAG, "Notification channel setup failed", it) }
        // Keep the background-call channel in sync with the ringtone chosen in
        // Settings (GTA theme by default). Android freezes a channel's sound at
        // creation, so this re-creates the call channels only when it changes.
        applicationScope.launch {
            settingsPreferences.callToneStyle.collect { style ->
                runCatching { NotificationChannels.applyCallToneStyle(this@GagaApplication, style) }
                    .onFailure { Log.w(TAG, "Call ringtone channel sync failed", it) }
            }
        }
        // Firebase Analytics is opt-in. The manifest disables collection by default;
        // this DataStore preference is the only path that enables it.
        applicationScope.launch {
            settingsPreferences.analyticsConsent.collect { enabled ->
                runCatching { FirebaseAnalytics.getInstance(this@GagaApplication).setAnalyticsCollectionEnabled(enabled) }
                    .onFailure { Log.w(TAG, "Analytics consent setting could not be applied", it) }
            }
        }
        // Connect the realtime fast path for the app lifetime. Safe to call
        // before a session exists: subscriptions are re-joined on reconnect.
        runCatching { realtimeCoordinator.start(applicationScope) }
            .onFailure { Log.w(TAG, "Realtime start failed", it) }
        // Honor the device's automatic-update preference continuously, including
        // after the user changes it without restarting GaGa. WorkManager runs on
        // its own OS schedule; no live background service is held open.
        applicationScope.launch {
            updatePreferences.autoCheckEnabled.collect { enabled ->
                runCatching {
                    if (enabled) {
                        updateScheduler.schedulePeriodic()
                        updateScheduler.checkNow()
                    } else {
                        updateScheduler.cancelAutomaticChecks()
                    }
                }.onFailure { Log.w(TAG, "Update check scheduling failed", it) }
            }
        }

        applicationScope.launch {
            authRepository.sessionFlow.collect { session ->
                if (session != null) {
                    // Recover Room-backed uploads left queued if the process died
                    // before ChatViewModel completed its nearby-first relay.
                    runCatching { mediaRepository.startQueuedUploads() }
                        .onFailure { Log.w(TAG, "Pending media upload recovery could not start", it) }
                    userDao.redactOtherProfiles(session.userId)
                    userDao.clearMemberAvatars()
                    imageLoader.memoryCache?.clear()
                }
                runCatching { settingsPreferences.refreshAccountPrivacy() }
            }
        }
        runCatching { observePrivacyForPresence() }
            .onFailure { Log.w(TAG, "Presence privacy observer failed", it) }
        runCatching { observeAppLifecycleForPresence() }
            .onFailure { Log.w(TAG, "Lifecycle observer failed", it) }
    }

    /**
     * Wires crash, ANR and background-failure reporting.
     *
     * Three distinct failure modes need three mechanisms:
     *  * **crashes** — [CrashReporter]'s uncaught-exception handler (installed
     *    before any ContentProvider runs, so start-up crashes are caught);
     *  * **ANRs** — a blocked UI thread never reaches that handler, so
     *    [AnrWatchdog] polls the main looper and snapshots the stuck stack;
     *  * **background failures** — a worker or foreground service that dies has
     *    no screen to crash into, so [BackgroundFailureMonitor] is the funnel.
     *
     * All three feed the same [CrashlyticsSink], which no-ops when Firebase is
     * not configured (debug builds without `google-services.json`).
     */
    private fun installDiagnostics() {
        val sink = CrashlyticsSink()
        sink.enable()
        BackgroundFailureMonitor.install(sink)
        anrWatchdog = AnrWatchdog { blockedMs, stack ->
            runCatching {
                CrashReporter.persistAnr(this, CrashReporter.buildAnrReport(this, blockedMs, stack))
            }.onFailure { Log.w(TAG, "Could not persist ANR report", it) }
            BackgroundFailureMonitor.recordAnr(blockedMs, stack)
        }.also { it.start() }
    }

    /**
     * Keeps the presence heartbeat honest about the "share last seen" privacy
     * setting: toggling it off immediately publishes "offline" so peers stop
     * seeing a stale online state.
     */
    private fun observePrivacyForPresence() {
        applicationScope.launch {
            settingsPreferences.shareLastSeenEnabled.collect { enabled ->
                shareLastSeen = enabled
                if (!enabled) publishPresence(isOnline = false)
            }
        }
    }

    /**
     * Presence heartbeat (Phase 8.2): the moment the app comes to the foreground
     * we publish "online" and refresh it on an interval; when it leaves the
     * foreground we publish "offline" and stop the heartbeat. This keeps
     * online/last-seen accurate without draining the battery in the background.
     */
    private fun observeAppLifecycleForPresence() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    applicationScope.launch { runCatching { settingsPreferences.refreshAccountPrivacy() } }
                    publishPresence(isOnline = true)
                    presenceJob?.cancel()
                    presenceJob = applicationScope.launch {
                        while (isActive) {
                            delay(PRESENCE_HEARTBEAT_MS)
                            runCatching { authRepository.validateAndRefresh() }
                            runCatching { settingsPreferences.refreshAccountPrivacy() }
                            publishPresence(isOnline = true)
                        }
                    }
                }

                override fun onStop(owner: LifecycleOwner) {
                    presenceJob?.cancel()
                    presenceJob = null
                    publishPresence(isOnline = false)
                }
            },
        )
    }

    private fun publishPresence(isOnline: Boolean) {
        val userId = authRepository.sessionFlow.value?.userId ?: return
        // Privacy: when the user hides last seen we never advertise "online".
        val online = presenceAllowed(isOnline, shareLastSeen)
        applicationScope.launch { userRepository.updatePresence(userId, online) }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(android.util.Log.INFO)
            .build()

    /**
     * Registers the [VideoFrameDecoder] so Coil can render a real frame for
     * video-message thumbnails (the chat bubble shows the first frame before
     * playback), and installs an identifying User-Agent on every outbound image
     * request. The User-Agent matters for third-party imagery hosts (e.g. the
     * basemap used by location messages) that reject anonymous/generic clients.
     */
    override fun newImageLoader(): ImageLoader {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", USER_AGENT)
                    .build()
                chain.proceed(request)
            }
            .build()
        return ImageLoader.Builder(this)
            .components {
                add(VideoFrameDecoder.Factory())
                // Animated GIF/WebP support for the GIF picker and sticker tray.
                add(ImageDecoderDecoder.Factory())
            }
            .okHttpClient(client)
            .build()
    }

    private companion object {
        const val TAG = "GagaApplication"
        const val PRESENCE_HEARTBEAT_MS = 45_000L
        val USER_AGENT = "GaGaChat/${BuildConfig.VERSION_NAME} (Android)"
    }
}

/** A locked-down app must never advertise online while visibility is disabled. */
internal fun presenceAllowed(requestedOnline: Boolean, shareLastSeen: Boolean): Boolean =
    requestedOnline && shareLastSeen
