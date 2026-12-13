#!/usr/bin/env python3
"""Offline tests for check_public_surface.py.

Only the pure helpers are covered here; the network checks are exercised by
running the script itself. Keeping the tests offline means they can run in CI
without depending on GitHub Releases or Firebase Hosting being reachable.
"""
from __future__ import annotations

import unittest

import check_public_surface as surface


class PublicDomainConfigTests(unittest.TestCase):
    def test_official_domain_is_the_live_app_link_host(self) -> None:
        self.assertEqual(surface.APP_LINK_HOST, "gagachat.app")
        self.assertEqual(surface.FALLBACK_BASE, "https://gagachat.app")


class AssetFilenameTests(unittest.TestCase):
    def test_plain_path(self) -> None:
        self.assertEqual(
            surface.asset_filename("https://example.test/downloads/GaGa-2.9.5-release.apk"),
            "GaGa-2.9.5-release.apk",
        )

    def test_github_signed_redirect_uses_content_disposition(self) -> None:
        # Shape of the 302 target GitHub Releases returns for a release asset.
        url = (
            "https://release-assets.githubusercontent.com/github-production-release-asset/"
            "a3189f3e-1b2c-4c95-8122-5428a44eccff"
            "?sp=r&sv=2018-11-09&sr=b"
            "&response-content-disposition=attachment%3B%20filename%3DGaGa-2.9.5-release.apk"
            "&response-content-type=application%2Fvnd.android.package-archive&sig=abc"
        )
        self.assertEqual(surface.asset_filename(url), "GaGa-2.9.5-release.apk")

    def test_filename_query_parameter(self) -> None:
        url = "https://cdn.test/blob/uuid?filename=GaGa-2.9.5-release.aab&sig=x"
        self.assertEqual(surface.asset_filename(url), "GaGa-2.9.5-release.aab")

    def test_quoted_filename_is_unwrapped(self) -> None:
        url = (
            "https://cdn.test/blob/uuid"
            '?response-content-disposition=attachment;%20filename="x.apk"'
        )
        self.assertEqual(surface.asset_filename(url), "x.apk")


class ReportTests(unittest.TestCase):
    def test_healthy_when_all_required_pass(self) -> None:
        report = surface.Report()
        report.add("a", True, "ok")
        report.add("b", True, "ok")
        self.assertTrue(report.healthy)
        self.assertEqual(report.failed_required, [])

    def test_optional_failure_does_not_break_health(self) -> None:
        report = surface.Report()
        report.add("a", True, "ok")
        report.add("b", False, "down", required=False)
        self.assertTrue(report.healthy)

    def test_required_failure_breaks_health(self) -> None:
        report = surface.Report()
        report.add("a", False, "down")
        self.assertFalse(report.healthy)
        self.assertEqual([r.name for r in report.failed_required], ["a"])


class ResolveTests(unittest.TestCase):
    def test_unresolvable_host_returns_empty_set(self) -> None:
        # .invalid is reserved by RFC 2606 and can never resolve.
        self.assertEqual(surface.resolve("nonexistent.invalid"), set())


if __name__ == "__main__":
    unittest.main()
