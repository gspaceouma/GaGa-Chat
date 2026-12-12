package app.gagachat.core.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Single source of truth for outbound social sharing.
 *
 * Every profile share — My QR, own profile, another member's profile, the
 * Add Friends card and wallet receive — funnels through here so the link
 * format, the copy and the branding stay consistent.
 *
 * ## Canonical link
 *
 * Shared links use `https://gagachat.app/profile/<userId>`, which is
 * exactly the form [app.gagachat.push.DeepLinkRouter] resolves and the same
 * payload the QR encodes. The Firebase Hosting default domain is the single
 * canonical origin; the former custom domain has been removed from the product
 * entirely, so nothing mints or resolves it any more. Earlier screens shared
 * `.../u/<username>`, which the router did not recognise, so recipients landed
 * on a dead page. That form is gone.
 */
object GagaShare {

    const val APP_NAME = "GaGa Chat"
    const val WEB_BASE = "https://gagachat.app"
    const val PROFILE_URL_BASE = "$WEB_BASE/profile/"

    /** Builds the canonical, deep-linkable profile URL for [userId]. */
    fun profileLink(userId: String?): String? {
        val id = userId?.trim().orEmpty()
        return if (id.isEmpty()) null else PROFILE_URL_BASE + id
    }

    /**
     * Branded share copy. Kept short so it previews well in every messenger,
     * with the link on its own line so it is tappable and unfurls cleanly.
     */
    fun profileShareText(name: String?, link: String): String {
        val who = name?.trim()?.takeIf { it.isNotEmpty() } ?: "me"
        return buildString {
            append("Connect with ")
            append(who)
            append(" on ")
            append(APP_NAME)
            append(" \u2014 private chat, calls and location sharing.\n\n")
            append(link)
            append("\n\nGet GaGa: ")
            append(WEB_BASE)
        }
    }

    /** Shares plain branded text through the system chooser. */
    fun shareText(
        context: Context,
        subject: String,
        text: String,
        chooserTitle: String,
    ): Boolean {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        return launch(context, intent, chooserTitle)
    }

    /** Shares a profile link with branded copy. Returns false if no app handled it. */
    fun shareProfile(
        context: Context,
        name: String?,
        link: String,
        chooserTitle: String = "Share GaGa profile",
    ): Boolean = shareText(
        context = context,
        subject = "${name?.trim()?.takeIf { it.isNotEmpty() } ?: "My"} GaGa profile",
        text = profileShareText(name, link),
        chooserTitle = chooserTitle,
    )

    /**
     * Shares a logo-bearing QR card image together with the branded copy. The
     * image carries the GaGa mark, so the share preview shows the brand even in
     * apps that never render link thumbnails.
     */
    fun shareProfileImage(
        context: Context,
        name: String?,
        link: String,
        imageUri: Uri,
        chooserTitle: String = "Share GaGa profile",
    ): Boolean {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            putExtra(Intent.EXTRA_SUBJECT, "GaGa profile")
            putExtra(Intent.EXTRA_TEXT, profileShareText(name, link))
            clipData = ClipData.newRawUri("GaGa profile QR", imageUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return launch(context, intent, chooserTitle)
    }

    private fun launch(context: Context, intent: Intent, chooserTitle: String): Boolean =
        runCatching {
            context.startActivity(Intent.createChooser(intent, chooserTitle))
            true
        }.getOrDefault(false)
}
