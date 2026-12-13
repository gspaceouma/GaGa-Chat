"""Release version single-source consistency.

The repository has repeatedly drifted: the README advertised 2.8.14/69 while
the build was 2.8.20/75 and the newest candidate was 2.8.24/79. This test keeps
the Gradle build, the README table and the changelog aligned so a release can
never be described with a version it does not contain.
"""
from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
GRADLE = ROOT / "app/build.gradle.kts"
README = ROOT.parent / "README.md"
CHANGELOG = ROOT / "CHANGELOG.md"


def gradle_version() -> tuple[str, str]:
    text = GRADLE.read_text(encoding="utf-8")
    name = re.search(r'versionName\s*=\s*"([0-9.]+)"', text)
    code = re.search(r"versionCode\s*=\s*(\d+)", text)
    assert name and code, "versionName/versionCode missing from app/build.gradle.kts"
    return name.group(1), code.group(1)


class VersionConsistencyTests(unittest.TestCase):
    def test_readme_matches_gradle(self) -> None:
        version, code = gradle_version()
        readme = README.read_text(encoding="utf-8")
        self.assertIn(
            f"**Version** | {version} (versionCode {code})",
            readme,
            "README version table is stale; update it with the Gradle version",
        )

    def test_changelog_has_current_version(self) -> None:
        version, code = gradle_version()
        changelog = CHANGELOG.read_text(encoding="utf-8")
        self.assertRegex(
            changelog,
            rf"## \[{re.escape(version)}\] — versionCode {code}",
            "CHANGELOG.md has no entry for the current versionName/versionCode",
        )

    def test_version_code_increases_with_name(self) -> None:
        version, code = gradle_version()
        self.assertRegex(version, r"^\d+\.\d+\.\d+$")
        self.assertGreaterEqual(int(code), 93, "versionCode 92 is already released to internal testing; candidate must increment")


if __name__ == "__main__":
    unittest.main()
