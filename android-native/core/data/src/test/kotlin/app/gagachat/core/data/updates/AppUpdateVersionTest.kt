package app.gagachat.core.data.updates

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateVersionTest {
    @Test fun redesignRolloutUpgradesCode56To57() {
        assertTrue(AppUpdateRepository.shouldOfferUpdate(56, 57, 57))
        assertFalse(AppUpdateRepository.shouldOfferUpdate(57, 57, 57))
    }

    @Test fun noOfferWhenCurrent() {
        assertFalse(AppUpdateRepository.shouldOfferUpdate(47, 47, 47))
    }

    @Test fun newerPublishedApkIsOffered() {
        assertTrue(AppUpdateRepository.shouldOfferUpdate(47, 48, 48))
    }

    @Test fun unreleasedPlayChannelIsNotOffered() {
        assertFalse(AppUpdateRepository.shouldOfferUpdate(47, 0, 48))
    }

    @Test fun futureClaimBeyondRegistryIsRejected() {
        assertFalse(AppUpdateRepository.shouldOfferUpdate(47, 99, 48))
    }

    @Test fun olderPublishedChannelIsNotOffered() {
        assertFalse(AppUpdateRepository.shouldOfferUpdate(48, 47, 48))
    }

    // ---- Background polling and update-push dedup ----

    @Test fun newlyPublishedUpdateProducesOneAlert() {
        assertTrue(shouldAnnounceUpdate(75, 74, 0))
        assertFalse(shouldAnnounceUpdate(75, 75, 0))
    }

    @Test fun dismissedUpdateMustNotReappearFromFcm() {
        assertFalse(shouldAnnounceUpdate(75, 0, 75))
        assertTrue(shouldAnnounceUpdate(76, 75, 75))
    }

    @Test fun invalidAndOlderUpdateClaimsAreIgnored() {
        assertFalse(shouldAnnounceUpdate(0, 0, 0))
        assertFalse(shouldAnnounceUpdate(-1, 0, 0))
        assertFalse(shouldAnnounceUpdate(74, 75, 0))
    }

    // ---- Manifest discovery ----

    /**
     * The updater prefers the restored official domain and keeps the Firebase
     * hostname as a compatibility fallback for existing installs.
     */
    @Test fun manifestIsServedFromTheSingleCanonicalOrigin() {
        assertEquals(listOf(AppUpdateRepository.MANIFEST_URL, "https://oumaga-chat-app.web.app/app-updates/android.json"), AppUpdateRepository.MANIFEST_URLS)
        assertEquals(
            "https://gagachat.app/app-updates/android.json",
            AppUpdateRepository.MANIFEST_URL,
        )
    }

    @Test fun everyManifestLocationIsHttpsOnTheSamePath() {
        for (url in AppUpdateRepository.MANIFEST_URLS) {
            assertTrue("not HTTPS: $url", url.startsWith("https://"))
            assertTrue("wrong path: $url", url.endsWith("/app-updates/android.json"))
            assertFalse("mutable alias: $url", GaGaUpdate.isMutableDownloadAlias(url))
        }
    }

    // ---- In-app installability ----

    @Test fun apkChannelOverHttpsIsInAppInstallable() {
        val update = update(
            channel = GaGaUpdate.CHANNEL_APK,
            url = "https://github.com/gspaceouma/GaGa-Chat/releases/download/android-2.9.1-build83/GaGa-2.9.1-release.apk",
        )
        assertTrue(update.isInAppInstallable)
    }

    @Test fun mutableDownloadAliasIsNeverInAppInstallable() {
        val update = update(
            channel = GaGaUpdate.CHANNEL_APK,
            url = "https://oumaga-chat-app.web.app/downloads/gaga-latest.apk",
        )
        assertFalse(update.isInAppInstallable)
        assertTrue(GaGaUpdate.isMutableDownloadAlias("https://oumaga-chat-app.web.app/downloads/gaga-latest.apk"))
        assertTrue(GaGaUpdate.isMutableDownloadAlias("https://oumaga-chat-app.web.app/downloads/gaga-latest-consolidated.apk"))
    }

    @Test fun immutableReleaseUrlIsNotAMutableAlias() {
        assertFalse(
            GaGaUpdate.isMutableDownloadAlias(
                "https://github.com/gspaceouma/GaGa-Chat/releases/download/android-2.9.1-build83/GaGa-2.9.1-release.apk",
            ),
        )
        assertFalse(GaGaUpdate.isMutableDownloadAlias("https://github.com/gspaceouma/GaGa-Chat/releases/latest"))
    }

    @Test fun httpsUrlThatIsNotAnApkIsNotInAppInstallable() {
        val update = update(channel = GaGaUpdate.CHANNEL_APK, url = "https://github.com/gspaceouma/GaGa-Chat/releases/latest")
        assertFalse(update.isInAppInstallable)
    }

    @Test fun apkUrlWithQueryStringIsStillInstallable() {
        val update = update(
            channel = GaGaUpdate.CHANNEL_APK,
            url = "https://github.com/gspaceouma/GaGa-Chat/releases/download/android-2.9.1-build83/GaGa-2.9.1-release.apk?download=1",
        )
        assertTrue(update.isInAppInstallable)
    }

    @Test fun playChannelIsNotInAppInstallable() {
        val update = update(channel = GaGaUpdate.CHANNEL_PLAY, url = "https://play.google.com/store/apps/details?id=gagachat.app")
        assertFalse(update.isInAppInstallable)
    }

    @Test fun insecureApkUrlIsNotInAppInstallable() {
        val update = update(channel = GaGaUpdate.CHANNEL_APK, url = "http://oumaga-chat-app.web.app/downloads/gaga-latest.apk")
        assertFalse(update.isInAppInstallable)
    }

    // ---- Signing-identity rotation (2.9.0 -> 2.9.1 key change) ----

    private val oldKey = "89194484c1c7a2f9d0d5b3e6a4f8c2b1d9e7f6a5c4b3d2e1f0a9b8c7d6e5f4a3"
    private val newKey = "c8c02d08fb92a228eabd06c7a08651a0119e696ed50d97a4f914a709f84a1d91"

    @Test fun sameCertificateDoesNotRequireFreshInstall() {
        val update = update(channel = GaGaUpdate.CHANNEL_APK, url = APK_URL)
            .copy(publishedSigningCertSha256 = newKey, installedSigningCertSha256 = newKey)
        assertFalse(update.requiresFreshInstall)
        assertTrue(update.isInAppInstallable)
    }

    @Test fun rotatedCertificateRequiresFreshInstallAndBlocksInAppInstall() {
        val update = update(channel = GaGaUpdate.CHANNEL_APK, url = APK_URL)
            .copy(publishedSigningCertSha256 = newKey, installedSigningCertSha256 = oldKey)
        assertTrue(update.requiresFreshInstall)
        // Android would reject this as an update, so the app must not offer it.
        assertFalse(update.isInAppInstallable)
    }

    @Test fun unknownCertificateIsNeverTreatedAsAMismatch() {
        // A registry that omits the field must not tell every user to uninstall.
        val missingPublished = update(channel = GaGaUpdate.CHANNEL_APK, url = APK_URL)
            .copy(publishedSigningCertSha256 = null, installedSigningCertSha256 = oldKey)
        assertFalse(missingPublished.requiresFreshInstall)

        val missingInstalled = update(channel = GaGaUpdate.CHANNEL_APK, url = APK_URL)
            .copy(publishedSigningCertSha256 = newKey, installedSigningCertSha256 = null)
        assertFalse(missingInstalled.requiresFreshInstall)
    }

    @Test fun colonSeparatedFingerprintComparesEqualToPlainHex() {
        val colonised = newKey.chunked(2).joinToString(":").uppercase()
        val update = update(channel = GaGaUpdate.CHANNEL_APK, url = APK_URL)
            .copy(publishedSigningCertSha256 = colonised, installedSigningCertSha256 = newKey)
        assertFalse(update.requiresFreshInstall)
    }

    // ---- Browser destination allow-list ----

    @Test fun officialGaGaChatReleasePageIsAnAllowedDestination() {
        // Regression: the update screen used to accept only play.google.com and
        // the old web.app host, so the APK fallback button did nothing at all.
        assertTrue(AppUpdateRepository.isAllowedDestination("https://github.com/gspaceouma/GaGa-Chat/releases/latest"))
        assertTrue(
            AppUpdateRepository.isAllowedDestination(
                "https://github.com/gspaceouma/GaGa-Chat/releases/download/android-2.9.1-build83/GaGa-2.9.1-release.apk",
            ),
        )
    }

    @Test fun retiredRepositoryOwnerIsRejected() {
        // Regression: the fallback destination and the allow-list both kept the
        // retired `omarouma` owner long after the repository moved to
        // `gspaceouma`. An APK install tapping "Open official download" landed on
        // a 404, and the correct URL was rejected by the allow-list. Neither the
        // retired owner nor any other account may be treated as first-party.
        assertFalse(AppUpdateRepository.isAllowedDestination("https://github.com/omarouma/GaGa/releases/latest"))
        assertFalse(
            AppUpdateRepository.isAllowedDestination(
                "https://github.com/omarouma/GaGa/releases/download/android-2.9.1-build83/GaGa-2.9.1-release.apk",
            ),
        )
        assertTrue(AppUpdateRepository.isAllowedDestination("https://github.com/gspaceouma/GaGa-Chat/releases/latest"))
    }

    @Test fun firstPartyDestinationsAreAllowed() {
        assertTrue(AppUpdateRepository.isAllowedDestination("https://play.google.com/store/apps/details?id=gagachat.app"))
        assertTrue(AppUpdateRepository.isAllowedDestination("https://gagachat.app/download"))
        assertTrue(AppUpdateRepository.isAllowedDestination("https://oumaga-chat-app.web.app/download"))
    }

    @Test fun officialDomainIsAllowedAndUnconfiguredWwwHostIsRejected() {
        // The apex domain is official; the unconfigured www alias must not be trusted.
        assertTrue(AppUpdateRepository.isAllowedDestination("https://gagachat.app/download"))
        assertFalse(AppUpdateRepository.isAllowedDestination("https://www.gagachat.app/download.html"))
    }

    @Test fun lookalikeAndThirdPartyDestinationsAreRejected() {
        assertFalse(AppUpdateRepository.isAllowedDestination("https://github.com.evil.example/gspaceouma/GaGa/releases/latest"))
        assertFalse(AppUpdateRepository.isAllowedDestination("https://evil.example/gagachat.app"))
        assertFalse(AppUpdateRepository.isAllowedDestination("http://gagachat.app/download.html"))
        assertFalse(AppUpdateRepository.isAllowedDestination("https://notgagachat.app/"))
    }

    // ---- Download host allow-list ----

    @Test fun firstPartyHostsAreAllowed() {
        assertTrue(AppUpdateDownloader.isAllowedHost("oumaga-chat-app.web.app"))
        assertTrue(AppUpdateDownloader.isAllowedHost("oumaga-chat-app.firebaseapp.com"))
        assertTrue(AppUpdateDownloader.isAllowedHost("oumagachat.web.app"))
    }

    @Test fun officialDomainIsAllowedAsDownloadHost() {
        assertTrue(AppUpdateDownloader.isAllowedHost("gagachat.app"))
        assertFalse(AppUpdateDownloader.isAllowedHost("www.gagachat.app"))
    }

    @Test fun releaseStorageIsLimitedToOurExactSupabaseProject() {
        assertTrue(AppUpdateDownloader.isAllowedHost("fcjgbbmfqdkucfpqjxae.supabase.co"))
        assertFalse(AppUpdateDownloader.isAllowedHost("another-project.supabase.co"))
        assertFalse(AppUpdateDownloader.isAllowedHost("fcjgbbmfqdkucfpqjxae.supabase.co.evil.example"))
    }

    @Test fun githubReleaseHostsAreAllowed() {
        assertTrue(AppUpdateDownloader.isAllowedHost("github.com"))
        assertTrue(AppUpdateDownloader.isAllowedHost("objects.githubusercontent.com"))
        assertTrue(AppUpdateDownloader.isAllowedHost("release-assets.githubusercontent.com"))
        assertTrue(AppUpdateDownloader.isAllowedHost("github-releases.githubusercontent.com"))
    }

    @Test fun thirdPartyHostsAreRejected() {
        assertFalse(AppUpdateDownloader.isAllowedHost("evil.example.com"))
        assertFalse(AppUpdateDownloader.isAllowedHost("gagachat.app.evil.com"))
        assertFalse(AppUpdateDownloader.isAllowedHost("notgagachat.app"))
    }

    @Test fun hostCheckIsCaseInsensitive() {
        assertTrue(AppUpdateDownloader.isAllowedHost("Oumaga-Chat-App.Web.App"))
    }

    // ---- Download progress ----

    @Test fun progressFractionIsNullWhenTotalUnknown() {
        assertNull(DownloadProgress(downloadedBytes = 512, totalBytes = 0).fraction)
    }

    @Test fun progressFractionIsComputedAndClamped() {
        assertEquals(0.5f, DownloadProgress(50, 100).fraction!!, 0.0f)
        assertEquals(1f, DownloadProgress(120, 100).fraction!!, 0.0f)
    }

    private companion object {
        const val APK_URL =
            "https://github.com/gspaceouma/GaGa-Chat/releases/download/android-2.9.1-build83/GaGa-2.9.1-release.apk"
    }

    private fun update(channel: String, url: String) = GaGaUpdate(
        versionCode = 51,
        versionName = "2.7.6",
        releaseNotes = "",
        required = false,
        destination = url,
        downloadUrl = url,
        channel = channel,
    )
}
