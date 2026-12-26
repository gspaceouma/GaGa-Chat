"""Regression checks for the public GaGa marketing site's crawl metadata.

Run from repository root:
    python3 -m unittest discover -s hosting/tests -p 'test_seo.py'

These are source checks, NOT a claim that Firebase Hosting has been deployed,
Search Console ownership is verified, or Google has indexed the URLs.
"""
from __future__ import annotations

import json
import re
import unittest
import xml.etree.ElementTree as ET
from html.parser import HTMLParser
from pathlib import Path

BASE = Path(__file__).resolve().parents[1]
PUBLIC = BASE / "public"
SITE = "https://gagachat.app"
PUBLIC_PAGES = {
    "index.html": "/",
    "download.html": "/download",
    "links.html": "/links",
    "privacy.html": "/privacy",
    "terms.html": "/terms",
    "delete-account.html": "/delete-account",
}
# Preserve the two existing Search Console verification tokens. Their presence
# in source does not prove current property ownership or domain-property DNS
# verification; confirm both in Search Console after deployment.
VERIFICATION = "r1RIACY44uVA1SVD6Cy_-zyFQgcTpwwYgSn-6C9yI1Y"
LEGACY_VERIFICATION = "nmyW__zH-LC191JoeiIxM8EQbOOrcTYUL8A0nuay7l0"
VERIFICATION_HTML = "google5c5c7934b5445edd.html"


class HeadParser(HTMLParser):
    def __init__(self) -> None:
        super().__init__()
        self.in_head = False
        self.meta: list[dict[str, str]] = []
        self.links: list[dict[str, str]] = []
        self.title: list[str] = []
        self.in_title = False
        self.json_ld = ""
        self.in_json_ld = False

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        a = dict(attrs)
        if tag == "head":
            self.in_head = True
        if not self.in_head:
            return
        if tag == "meta":
            self.meta.append({k: v or "" for k, v in a.items()})
        elif tag == "link":
            self.links.append({k: v or "" for k, v in a.items()})
        elif tag == "title":
            self.in_title = True
        elif tag == "script" and a.get("type") == "application/ld+json":
            self.in_json_ld = True

    def handle_endtag(self, tag: str) -> None:
        if tag == "title":
            self.in_title = False
        elif tag == "script":
            self.in_json_ld = False
        elif tag == "head":
            self.in_head = False

    def handle_data(self, data: str) -> None:
        if self.in_title:
            self.title.append(data)
        if self.in_json_ld:
            self.json_ld += data


def read_head(name: str) -> HeadParser:
    p = HeadParser()
    p.feed((PUBLIC / name).read_text(encoding="utf-8"))
    return p


def graph_nodes(head: HeadParser) -> list[dict]:
    """Return the JSON-LD nodes, whether the page uses a bare object or @graph."""
    document = json.loads(head.json_ld)
    return document.get("@graph", [document])


def app_node(head: HeadParser) -> dict:
    node = next(n for n in graph_nodes(head) if n.get("@type") == "SoftwareApplication")
    return node


class SeoSourceChecks(unittest.TestCase):
    def test_existing_search_console_verification_tokens_are_preserved_once(self) -> None:
        source = (PUBLIC / "index.html").read_text(encoding="utf-8")
        head = read_head("index.html")
        tokens = [m["content"] for m in head.meta
                  if m.get("name") == "google-site-verification"]
        self.assertEqual(tokens, [VERIFICATION, LEGACY_VERIFICATION])
        self.assertEqual(source.count("google-site-verification"), 2)
        self.assertEqual(len(set(tokens)), len(tokens), "duplicate verification token")

    def test_verification_html_file_is_served_for_url_prefix_property(self) -> None:
        path = PUBLIC / VERIFICATION_HTML
        self.assertTrue(path.exists(), f"{VERIFICATION_HTML} must exist for URL-prefix verification")
        body = path.read_text(encoding="utf-8").strip()
        self.assertEqual(body, "google-site-verification: " + VERIFICATION_HTML)

    def test_structured_data_graph_is_valid_and_cross_linked(self) -> None:
        head = read_head("index.html")
        nodes = graph_nodes(head)
        types = {n.get("@type") for n in nodes}
        self.assertEqual(types, {"Organization", "WebSite", "SoftwareApplication"})
        ids = {n["@id"] for n in nodes}
        self.assertEqual(len(ids), len(nodes), "every node needs a unique @id")
        website = next(n for n in nodes if n["@type"] == "WebSite")
        app = next(n for n in nodes if n["@type"] == "SoftwareApplication")
        self.assertIn(website["publisher"]["@id"], ids)
        self.assertIn(app["publisher"]["@id"], ids)
        # A rating without real reviews is invalid for the Software App rich
        # result and is what produced the Search Console "Review snippets"
        # error. It must stay absent until genuine reviews exist.
        for node in nodes:
            self.assertNotIn("aggregateRating", node)
            self.assertNotIn("review", node)

    def test_public_pages_have_matching_self_canonicals(self) -> None:
        for file, relative in PUBLIC_PAGES.items():
            with self.subTest(file=file):
                head = read_head(file)
                urls = [link.get("href") for link in head.links
                        if link.get("rel") == "canonical"]
                self.assertEqual(urls, [SITE + relative])
                og_urls = [m["content"] for m in head.meta if m.get("property") == "og:url"]
                self.assertEqual(og_urls, [SITE + relative])
                self.assertTrue(any(m.get("name") == "twitter:card"
                                    and m.get("content") == "summary_large_image"
                                    for m in head.meta))
                self.assertTrue(any(m.get("property") == "og:image"
                                    and m.get("content") == SITE + "/assets/og-image.png"
                                    for m in head.meta))
                self.assertTrue("".join(head.title).strip())
                self.assertEqual(
                    len([m for m in head.meta if m.get("name") == "description"]), 1,
                )

    def test_sitemap_contains_only_canonical_public_pages(self) -> None:
        tree = ET.parse(PUBLIC / "sitemap.xml")
        ns = "{http://www.sitemaps.org/schemas/sitemap/0.9}"
        urls = [node.text for node in tree.findall(f".//{ns}loc")]
        self.assertEqual(set(urls), {SITE + x for x in PUBLIC_PAGES.values()})
        self.assertEqual(len(urls), len(set(urls)))
        # A <lastmod> that never moves tells crawlers nothing changed.
        self.assertTrue(tree.findall(f".//{ns}lastmod"))

    def test_robots_and_clean_urls_match_sitemap(self) -> None:
        robots = (PUBLIC / "robots.txt").read_text(encoding="utf-8")
        self.assertIn("Sitemap: " + SITE + "/sitemap.xml", robots)
        for config in (BASE / "firebase.json", BASE.parent / "firebase.json"):
            document = json.loads(config.read_text(encoding="utf-8"))
            self.assertIs(document["hosting"]["cleanUrls"], True)

    def test_homepage_application_json_ld_has_no_fake_rating(self) -> None:
        head = read_head("index.html")
        app = app_node(head)
        self.assertEqual(app["@type"], "SoftwareApplication")
        self.assertTrue(app["operatingSystem"].startswith("Android"))
        self.assertEqual(app["url"], SITE + "/")
        self.assertNotIn("aggregateRating", app)

    def test_homepage_brand_positioning_matches_communications_scope(self) -> None:
        html = (PUBLIC / "index.html").read_text(encoding="utf-8")
        head = read_head("index.html")
        title = "".join(head.title)
        description = next(m["content"] for m in head.meta
                           if m.get("name") == "description")
        self.assertIn("GaGa Chat", title)
        self.assertIn("Android Messenger", title)
        self.assertIn("GaGa Chat for Android", html)
        self.assertGreaterEqual(len(description), 100)
        self.assertLessEqual(len(description), 170)
        self.assertNotIn("GaGa Today", html)
        self.assertNotIn("plan your day", html.lower())
        self.assertNotIn("daily planning", html.lower())
        self.assertNotIn("Wallet (planned)", html)
        self.assertNotIn("1,250 coins", html)
        self.assertIn('id="groups"', html)

    def test_homepage_and_download_versions_are_consistent(self) -> None:
        home = read_head("index.html")
        download = read_head("download.html")
        home_app = app_node(home)
        download_app = app_node(download)
        self.assertEqual(home_app["softwareVersion"], download_app["softwareVersion"])
        self.assertEqual(download_app["applicationCategory"], "CommunicationApplication")

    def test_official_links_hub_lists_only_grounded_official_resources(self) -> None:
        html = (PUBLIC / "links.html").read_text(encoding="utf-8")
        for url in ("/", "/download", "/privacy", "/terms", "/delete-account",
                    "https://github.com/gspaceouma/GaGa-Chat"):
            self.assertIn(url, html)
        self.assertIn("Official GaGa Chat links", html)
        self.assertIn("Join closed testing", html)
        self.assertIn("https://play.google.com/apps/testing/gagachat.app", html)


    def test_download_metadata_uses_messaging_and_calling_positioning(self) -> None:
        html = (PUBLIC / "download.html").read_text(encoding="utf-8")
        head = read_head("download.html")
        description = next(m["content"] for m in head.meta if m.get("name") == "description")
        self.assertLessEqual(len("".join(head.title)), 60)
        self.assertLessEqual(len(description), 155)
        self.assertIn("private messaging", html.lower())
        self.assertIn("group chats", html.lower())
        self.assertNotIn("daily planning", html.lower())
        self.assertIn(f'rel="canonical" href="{SITE}/download"', html)

    def test_download_explains_existing_email_sign_in(self) -> None:
        text = (PUBLIC / "download.html").read_text(encoding="utf-8").lower()
        self.assertIn("sign up or sign in with your email", text)
        self.assertNotIn("verify your phone number", text)

    def test_account_deletion_page_is_public_and_discoverable(self) -> None:
        html = (PUBLIC / "delete-account.html").read_text(encoding="utf-8")
        self.assertIn("<h1>Delete your GaGa Chat account</h1>", html)
        self.assertIn("gagachat.app", html)
        self.assertIn('href="/privacy"', html)
        self.assertIn("without reinstalling the app", html)
        self.assertIn("Option 1", html)
        self.assertIn("Option 2", html)
        self.assertIn("gspaceouma@gmail.com", html)
        self.assertIn("mailto:gspaceouma@gmail.com", html)
        self.assertNotIn("@gagachat.app", html)
        self.assertIn("not</strong> delete the account automatically", html)
        self.assertIn("We will need to verify", html)
        self.assertIn("Do not send a password", html)

    def test_account_deletion_link_from_home_and_privacy(self) -> None:
        for name in ("index.html", "privacy.html"):
            with self.subTest(page=name):
                html = (PUBLIC / name).read_text(encoding="utf-8")
                self.assertIn('href="/delete-account"', html)
        self.assertNotIn("/delete-account", (PUBLIC / "robots.txt").read_text())

    def test_app_deep_link_fallback_is_not_indexed(self) -> None:
        head = read_head("open.html")
        self.assertTrue(any(m.get("name") == "robots"
                            and "noindex" in m.get("content", "")
                            for m in head.meta))


    def test_every_public_page_uses_official_domain_and_current_app_version(self) -> None:
        for name in PUBLIC_PAGES:
            with self.subTest(page=name):
                html = (PUBLIC / name).read_text(encoding="utf-8")
                self.assertNotIn("oumaga-chat-app.web.app", html)
                self.assertNotIn("firebaseapp.com", html)
                self.assertNotIn("2.8.20", html)
                self.assertNotIn("2.10.0", html)
                app = app_node(read_head(name))
                self.assertEqual(app["softwareVersion"], "2.11.5")
                organization = next(
                    n for n in graph_nodes(read_head(name))
                    if n.get("@type") == "Organization"
                )
                self.assertIn("https://github.com/gspaceouma/GaGa-Chat",
                              organization.get("sameAs", []))
                self.assertEqual(organization.get("alternateName"), "GaGa")
                self.assertEqual(app.get("alternateName"), "GaGa Messenger")
                self.assertIn(SITE + "/assets/logo-512.png",
                              json.dumps(organization.get("logo", {})))

    def test_download_page_matches_verified_production_manifest(self) -> None:
        manifest = json.loads(
            (PUBLIC / "app-updates" / "android.json").read_text(encoding="utf-8")
        )
        html = (PUBLIC / "download.html").read_text(encoding="utf-8")
        # The old public APK channel is retired; both the website and updater
        # registry now direct eligible users to the Build 96 Google Play test.
        self.assertEqual(manifest["latestVersionName"], "2.11.5")
        self.assertEqual(manifest["latestVersionCode"], 96)
        self.assertEqual(manifest["channels"]["apk"]["versionCode"], 0)
        self.assertEqual(manifest["channels"]["apk"]["url"], SITE + "/download")
        self.assertEqual(manifest["channels"]["play"]["versionCode"], 96)
        self.assertEqual(manifest["channels"]["play"]["url"],
                         "https://play.google.com/apps/testing/gagachat.app")
        self.assertIn("GaGa Chat 2.11.5", html)
        self.assertIn("Build 96", html)
        self.assertIn("https://play.google.com/apps/testing/gagachat.app", html)
        self.assertIn("direct-APK channel is retired", manifest["releaseNotes"])
        self.assertNotIn("Download APK", html)
        for config in (BASE / "firebase.json", BASE.parent / "firebase.json"):
            document = json.loads(config.read_text(encoding="utf-8"))
            redirects = {row["source"]: row["destination"]
                         for row in document["hosting"]["redirects"]}
            self.assertEqual(redirects["/downloads/gaga-latest.apk"],
                             "https://play.google.com/apps/testing/gagachat.app")
            self.assertEqual(redirects["/downloads/gaga-latest-consolidated.apk"],
                             "https://play.google.com/apps/testing/gagachat.app")
            self.assertEqual(redirects["/downloads/SHA256SUMS.txt"], "/download")
            self.assertFalse(any("/downloads/releases/" in source for source in redirects))

    def test_manifest_and_robots_advertise_only_official_domain(self) -> None:
        robots = (PUBLIC / "robots.txt").read_text(encoding="utf-8")
        sitemap = (PUBLIC / "sitemap.xml").read_text(encoding="utf-8")
        webmanifest = json.loads(
            (PUBLIC / "site.webmanifest").read_text(encoding="utf-8")
        )
        self.assertNotIn("oumaga-chat-app.web.app", robots + sitemap)
        self.assertIn("https://gagachat.app/sitemap.xml", robots)
        self.assertIn("gagachat.app", sitemap)
        self.assertNotIn("wallet and coins", webmanifest["description"].lower())

    def test_monetag_website_integration_is_explicit_and_separated_from_native_app(self) -> None:
        home = (PUBLIC / "index.html").read_text(encoding="utf-8")
        privacy = (PUBLIC / "privacy.html").read_text(encoding="utf-8")
        worker = (PUBLIC / "sw.js").read_text(encoding="utf-8")
        self.assertIn('href="https://uplcm.com/4/12487649"', home)
        self.assertIn('rel="sponsored noopener noreferrer"', home)
        self.assertIn("Sponsored link (Monetag)", home)
        self.assertIn('"zoneId": 12416623', worker)
        self.assertIn('importScripts(\'https://3nbf4.com/act/files/service-worker.min.js?r=sw\')', worker)
        self.assertIn("Monetag advertising is currently limited to the website", privacy)
        self.assertIn("no Monetag ad scripts or ad placements are installed in the native GaGa Android app", privacy)
        self.assertNotIn("we do not show advertising", privacy.lower())

    def test_terms_disclose_optional_sponsored_links(self) -> None:
        terms = (PUBLIC / "terms.html").read_text(encoding="utf-8")
        self.assertIn("9. Sponsored links and third-party websites", terms)
        self.assertIn("Sponsored links are optional", terms)
        self.assertIn("Last updated: 14 December 2026", terms)

    def test_monetag_service_worker_has_no_cache_headers(self) -> None:
        for config in (BASE / "firebase.json", BASE.parent / "firebase.json"):
            document = json.loads(config.read_text(encoding="utf-8"))
            headers = document["hosting"]["headers"]
            worker = next((item for item in headers if item["source"] == "/sw.js"), None)
            self.assertIsNotNone(worker)
            values = {h["key"]: h["value"] for h in worker["headers"]}
            self.assertIn("no-cache", values.get("Cache-Control", ""))

if __name__ == "__main__":
    unittest.main()
