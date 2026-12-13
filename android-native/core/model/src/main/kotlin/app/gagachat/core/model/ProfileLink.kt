package app.gagachat.core.model

/**
 * The one canonical, shareable form of a GaGa profile link.
 *
 * Keeping this in `core:model` means every feature (QR, wallet, sharing,
 * deep-link routing) produces the identical URL, so a code generated in one
 * place always resolves in another.
 */
object ProfileLink {
    /**
     * Canonical public host for shareable links.
     *
     * The restored gagachat.app domain is canonical. The Firebase Hosting
     * default domain remains a compatibility host for previously shared links.
     */
    const val WEB_PREFIX = "https://gagachat.app/profile/"

    /** Prefixes recognised as a GaGa profile link, canonical first. */
    val RECOGNISED_PREFIXES: List<String> = listOf(
        WEB_PREFIX,
        "https://oumaga-chat-app.web.app/profile/",
    )

    fun forUser(userId: String): String = "$WEB_PREFIX$userId"
}
