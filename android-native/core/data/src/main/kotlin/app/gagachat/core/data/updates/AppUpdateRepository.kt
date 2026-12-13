package app.gagachat.core.data.updates

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Reads the trusted, public GaGa release registry; never accepts APK URLs from FCM.
 * An update is offered only when it has actually been published for the user's
 * installation channel.
 *
 * The registry is the single source of truth for *what* the newest build is, its
 * release notes, and the exact bytes to expect (SHA-256 + size). Everything the
 * in-app updater does — the banner, the notification, the download, the install —
 * is derived from this one document, fetched over HTTPS from the first-party
 * domain. Nothing about an update is ever taken from a push payload.
 *
 * The website must deploy /app-updates/android.json alongside this client.
 */
data class GaGaUpdate(
    val versionCode: Long,
    val versionName: String,
    val releaseNotes: String,
    val required: Boolean,
    /** Where a browser/Play fallback should send the user (kept for the banner). */
    val destination: String,
    /** Direct, first-party APK URL the in-app downloader may fetch (apk channel). */
    val downloadUrl: String = destination,
    /** Expected lowercase hex SHA-256 of the APK, or null when the registry omits it. */
    val sha256: String? = null,
    /** Expected APK size in bytes, or 0 when unknown. */
    val sizeBytes: Long = 0L,
    val installedVersionCode: Long = 0L,
    val installedVersionName: String = "",
    val channel: String = CHANNEL_APK,
    /** Lowercase hex SHA-256 of the certificate that signed the published APK. */
    val publishedSigningCertSha256: String? = null,
    /** Lowercase hex SHA-256 of the certificate that signed the *installed* app. */
    val installedSigningCertSha256: String? = null,
) {
    /**
     * True when the published build is signed by a different certificate than the
     * installed one, so Android will refuse to apply it as an update
     * (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`).
     *
     * This is not hypothetical: the 2.9.0 upload key was lost and replaced on
     * 2026-12-04 (`ci/signing-identities.json`), so every direct-download install
     * of 2.9.0 or earlier carries a certificate that 2.9.1 no longer uses. Play
     * installs are unaffected because Play App Signing re-signs them with the
     * managed deployment key.
     *
     * Only reported when *both* digests are known. An unknown digest must never
     * be treated as a mismatch, or a registry that omits the field would tell
     * every user to uninstall the app.
     */
    val requiresFreshInstall: Boolean
        get() {
            val published = publishedSigningCertSha256?.normaliseFingerprint() ?: return false
            val installed = installedSigningCertSha256?.normaliseFingerprint() ?: return false
            return published != installed
        }

    /**
     * True when this update can be downloaded and installed inside the app.
     *
     * Deliberately strict. The in-app installer is the one code path that turns
     * a network response into executable code, so it only accepts a direct,
     * immutable, version-specific `.apk` URL over HTTPS. A mutable hosting alias
     * (`/downloads/gaga-latest.apk`) resolves to "whatever is newest right now",
     * which is exactly the property the release registry exists to avoid — it
     * once served a 2.8.24 binary under a 2.9.0 manifest. The downloader still
     * verifies SHA-256, but refusing the alias here means the app never even
     * starts a download whose bytes it cannot predict.
     */
    val isInAppInstallable: Boolean
        get() = channel == CHANNEL_APK &&
            !requiresFreshInstall &&
            downloadUrl.startsWith("https://") &&
            !isMutableDownloadAlias(downloadUrl) &&
            downloadUrl.substringBefore('?').substringBefore('#').endsWith(".apk", ignoreCase = true)

    companion object {
        const val CHANNEL_APK = "apk"
        const val CHANNEL_PLAY = "play"

        /**
         * Hosting aliases that resolve to whichever object is newest at request
         * time. A URL containing one of these can never be pinned to a digest.
         */
        private val MUTABLE_DOWNLOAD_ALIASES = listOf("/downloads/gaga-latest")

        /** True when [url] is served through a mutable "latest" hosting alias. */
        fun isMutableDownloadAlias(url: String): Boolean =
            MUTABLE_DOWNLOAD_ALIASES.any { url.contains(it, ignoreCase = true) }
    }
}

/** Lowercases and strips `:`/whitespace so a colon-separated digest still compares. */
internal fun String.normaliseFingerprint(): String =
    lowercase().replace(":", "").replace(" ", "").trim()

/** Installed build identity, resolved from the package manager. */
data class InstalledVersion(val versionCode: Long, val versionName: String)

/** Outcome of a manual or background update check. */
sealed interface UpdateCheckResult {
    data class Available(val update: GaGaUpdate) : UpdateCheckResult
    data class UpToDate(val installed: InstalledVersion) : UpdateCheckResult
    data class Failed(val reason: String) : UpdateCheckResult
}

@Singleton
class AppUpdateRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private var lastCheckAt = 0L
    private var cached: UpdateCheckResult? = null

    /**
     * Backwards-compatible accessor used by the Today banner and the push handler:
     * returns the offered update, or null when the app is current / the check failed.
     */
    suspend fun availableUpdate(force: Boolean = false): GaGaUpdate? =
        (checkForUpdate(force) as? UpdateCheckResult.Available)?.update

    /**
     * Full check. The manifest is cached for [CHECK_INTERVAL_MS] unless [force] is
     * set. A network failure is surfaced as [UpdateCheckResult.Failed] and never
     * blocks the caller — the app must keep working offline.
     */
    suspend fun checkForUpdate(force: Boolean = true): UpdateCheckResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && lastCheckAt != 0L && now - lastCheckAt in 0 until CHECK_INTERVAL_MS) {
            return@withContext cached ?: UpdateCheckResult.Failed(REASON_UNKNOWN)
        }

        val installed = installedVersion()
        val result = runCatching {
            val body = fetchManifest() ?: return@runCatching UpdateCheckResult.Failed(REASON_UNREACHABLE)
            evaluate(body, installed)
        }.getOrElse { UpdateCheckResult.Failed(REASON_UNREACHABLE) }

        cached = result
        lastCheckAt = now
        result
    }

    /** Installed version code/name from the package manager. */
    fun installedVersion(): InstalledVersion = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        InstalledVersion(code, info.versionName.orEmpty())
    }.getOrDefault(InstalledVersion(0L, ""))

    /**
     * SHA-256 of the certificate that signed the installed app, lowercase hex, or
     * null when it cannot be read.
     *
     * `GET_SIGNING_CERTIFICATES` (API 28+) is the only API that returns the
     * current signer after a key rotation; the deprecated `GET_SIGNATURES` path
     * reports the *original* certificate on a rotated install, which would make a
     * genuinely incompatible update look compatible. Below API 28 there is no
     * rotation support to worry about, so the legacy path is correct there.
     *
     * Any failure is swallowed: this is advisory information for a UI hint, and
     * must never make an update check fail.
     */
    fun installedSigningCertSha256(): String? = runCatching {
        val packageManager = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageManager.getPackageInfo(
                context.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
        val signer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.firstOrNull()
        } ?: return@runCatching null
        MessageDigest.getInstance("SHA-256")
            .digest(signer.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }.getOrNull()

    /** The channel this installation was delivered through. */
    fun channel(): String {
        val playInstalled = runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName == PLAY_PACKAGE
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getInstallerPackageName(context.packageName) == PLAY_PACKAGE
            }
        }.getOrDefault(false)
        return if (playInstalled) GaGaUpdate.CHANNEL_PLAY else GaGaUpdate.CHANNEL_APK
    }

    /**
     * Tries each manifest location in order and returns the first usable body.
     * A host that does not resolve, times out or answers non-200 is skipped
     * rather than ending the check, because the two locations serve the same
     * `hosting/public` tree and either one is authoritative.
     */
    private fun fetchManifest(): String? {
        for (url in MANIFEST_URLS) {
            val body = runCatching { fetchManifestFrom(url) }.getOrNull()
            if (body != null) return body
        }
        return null
    }

    private fun fetchManifestFrom(url: String): String? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            if (body.length > MAX_MANIFEST_BYTES) null else body
        } finally {
            connection.disconnect()
        }
    }

    private fun evaluate(body: String, installed: InstalledVersion): UpdateCheckResult {
        val json = JSONObject(body)
        if (json.optInt("schemaVersion") != 1 || json.optString("packageName") != context.packageName) {
            return UpdateCheckResult.Failed(REASON_INVALID)
        }
        val channel = channel()
        val target = json.optJSONObject("channels")?.optJSONObject(channel)
            ?: return UpdateCheckResult.UpToDate(installed)
        val publishedCode = target.optLong("versionCode", 0L)
        val latestCode = json.optLong("latestVersionCode", 0L)
        if (!shouldOfferUpdate(installed.versionCode, publishedCode, latestCode)) {
            return UpdateCheckResult.UpToDate(installed)
        }

        val minimum = json.optLong("minimumSupportedVersionCode", 0L)
        val playInstalled = channel == GaGaUpdate.CHANNEL_PLAY
        val destination = if (playInstalled) PLAY_DESTINATION else APK_DESTINATION
        val downloadUrl = target.optString("url").takeIf { it.startsWith("https://") } ?: destination
        return UpdateCheckResult.Available(
            GaGaUpdate(
                versionCode = publishedCode,
                versionName = json.optString("latestVersionName").take(32),
                releaseNotes = json.optString("releaseNotes").take(600),
                required = minimum > 0 && installed.versionCode < minimum,
                destination = destination,
                downloadUrl = downloadUrl,
                sha256 = target.optString("sha256").takeIf { it.isNotBlank() }?.lowercase(),
                sizeBytes = target.optLong("sizeBytes", 0L).coerceAtLeast(0L),
                installedVersionCode = installed.versionCode,
                installedVersionName = installed.versionName,
                channel = channel,
                publishedSigningCertSha256 = target.optString("signingCertSha256")
                    .takeIf { it.isNotBlank() }
                    ?.normaliseFingerprint(),
                installedSigningCertSha256 = installedSigningCertSha256(),
            ),
        )
    }

    companion object {
        private const val CHECK_INTERVAL_MS = 3 * 60 * 60 * 1000L
        private const val MAX_MANIFEST_BYTES = 32_768
        const val MANIFEST_URL = "https://gagachat.app/app-updates/android.json"

        /**
         * Manifest locations in priority order.
         *
         * gagachat.app is the official primary host. Keep the Firebase web.app
         * origin second as a temporary fallback for existing installs and shared links.
         */
        val MANIFEST_URLS: List<String> = listOf(
            MANIFEST_URL,
            "https://oumaga-chat-app.web.app/app-updates/android.json",
        )
        private const val PLAY_PACKAGE = "com.android.vending"
        /**
         * Where a Play-installed copy is sent to update.
         *
         * GaGa has no Play listing: `play.google.com/store/apps/details?id=gagachat.app`
         * answers 404, so the old destination dropped every Play-channel user on a
         * dead page. The official gagachat.app download page is the supported browser fallback
         * for both channels.
         */
        private const val PLAY_DESTINATION = "https://gagachat.app/download"

        /**
         * Browser fallback for direct-download installs. This used to be the
         * mutable `/downloads/gaga-latest.apk` hosting alias, which is precisely
         * the kind of moving target the registry was introduced to eliminate. The
         * releases page is stable, first-party and always shows the newest
         * verified artifacts, so a user who cannot use the in-app installer still
         * lands somewhere truthful.
         */
        private const val APK_DESTINATION = "https://gagachat.app/download"

        const val REASON_UNREACHABLE = "Couldn't reach the update server. Check your connection and try again."
        const val REASON_INVALID = "The update information could not be verified."
        const val REASON_UNKNOWN = "Update check failed. Please try again."

        /**
         * The client trusts the per-channel published code, not only the global
         * latest version: an unpublished Play rollout must not prompt Play users.
         */
        fun shouldOfferUpdate(installed: Long, published: Long, latest: Long): Boolean =
            installed >= 0 && published > installed && published <= latest

        /**
         * Destinations the update screen is allowed to open in a browser.
         *
         * Kept as one shared predicate because the screen used to re-implement it
         * and drifted: it accepted only `play.google.com` and the previous Firebase
         * hostname, so once the direct-download fallback moved to the GitHub
         * releases page the "Open official download" button silently did
         * nothing for every APK install. A dropped tap is worse than a visible
         * error.
         */
        private val ALLOWED_DESTINATIONS = listOf(
            "https://play.google.com/",
            "https://gagachat.app/",
            "https://oumaga-chat-app.web.app/",
            "https://github.com/gspaceouma/GaGa-Chat/releases/",
        )

        /** True when [url] is a first-party destination the UI may hand to a browser. */
        fun isAllowedDestination(url: String): Boolean =
            ALLOWED_DESTINATIONS.any { url.startsWith(it) }
    }
}
