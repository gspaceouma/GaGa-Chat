"""Static contracts for the Supabase SQL regression suites in supabase/tests/.

The suites under `supabase/tests/*.sql` are the only place where the media,
view-once, wallet and privacy access-control invariants are asserted. They are
executed by `supabase/tests/run.sh`, which needs Docker and a Supabase stack, so
they cannot run inside the fast Python gate. What *can* run here is the set of
structural properties that decide whether a suite is worth running at all.

This module exists because a real defect slipped through exactly this gap:
`account_privacy.sql` opened with the comment "Run after the migration inside
BEGIN/ROLLBACK" but contained no BEGIN. Two consequences, both silent:

  * it inserted four fixture accounts, a fixture chat and friendships into
    whatever database it was pointed at, and it ran
    `alter table public.messages disable trigger gaga_push_on_messages`, which
    persisted because there was no transaction to roll back;
  * every assertion in it switched identity with `set local role authenticated`,
    and SET LOCAL is a no-op outside a transaction block. The statements kept
    running as the owning role, which bypasses row level security, so the suite
    reported success while testing nothing.

Neither failure produces an error, which is why nothing noticed. The tests below
turn both into hard failures at review time.

Run with:
    python3 -m unittest discover -s android-native/ci -p 'test_supabase_sql_suites.py' -v
"""

from __future__ import annotations

import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[2]
TESTS_DIR = ROOT / "supabase" / "tests"
RUNNER = TESTS_DIR / "run.sh"

# Suites that only read the catalogue and therefore need no transaction. Each
# entry must be justified: a read-only suite may not contain DML or DDL.
READ_ONLY_SUITES = {
    "chat_media_privacy.sql",
    "gaga_contact_remarks_private.sql",
    "gaga_messaging_rls_auth_cache.sql",
    "legacy_rpc_active_session_guards.sql",
    "legacy_rpc_active_session_guards.sql",
}

# Statements that change data or schema. A read-only suite may not contain any
# of them.
MUTATING = re.compile(
    r"\\b(insert\\s+into|update\\s+\\w|delete\\s+from|alter\\s+table|create\\s+table|"
    r"drop\\s+table|truncate|create\\s+function|create\\s+policy|drop\\s+policy)\\b",
    re.IGNORECASE,
)


def _strip_comments(sql: str) -> str:
    """Remove -- line comments so prose cannot satisfy or trip a rule."""
    return "\\n".join(line.split("--", 1)[0] for line in sql.splitlines())


def _executable_statements(sql: str) -> list[str]:
    """Split comment-free SQL into statements, ignoring dollar-quoted bodies.

    Dollar-quoted DO blocks contain semicolons that are not statement
    terminators, so a naive split would produce nonsense. We only need the
    statement boundaries that matter for the rules here (BEGIN, ROLLBACK,
    SET LOCAL, DML), all of which appear at top level.
    """
    code = _strip_comments(sql)
    statements: list[str] = []
    buf: list[str] = []
    i = 0
    tag: str | None = None
    while i < len(code):
        if tag is not None:
            if code.startswith(tag, i):
                buf.append(tag)
                i += len(tag)
                tag = None
                continue
            buf.append(code[i])
            i += 1
            continue
        if code[i] == "$":
            m = re.match(r"\\$[A-Za-z_]*\\$", code[i:])
            if m:
                tag = m.group(0)
                buf.append(tag)
                i += len(tag)
                continue
        if code[i] == ";":
            statements.append("".join(buf).strip())
            buf = []
            i += 1
            continue
        buf.append(code[i])
        i += 1
    tail = "".join(buf).strip()
    if tail:
        statements.append(tail)
    return [s for s in statements if s]


class SuiteDiscoveryTests(unittest.TestCase):
    def test_suites_directory_exists(self) -> None:
        self.assertTrue(TESTS_DIR.is_dir(), f"missing {TESTS_DIR}")

    def test_at_least_one_suite_is_present(self) -> None:
        suites = sorted(p.name for p in TESTS_DIR.glob("*.sql"))
        self.assertTrue(suites, "no .sql suites found in supabase/tests")


class RunnerRegistryTests(unittest.TestCase):
    """A suite that is not in run.sh is a suite nobody executes."""

    def setUp(self) -> None:
        self.assertTrue(RUNNER.is_file(), f"missing runner {RUNNER}")
        self.runner = RUNNER.read_text(encoding="utf-8")

    def test_runner_is_executable(self) -> None:
        mode = RUNNER.stat().st_mode
        self.assertTrue(mode & 0o111, "supabase/tests/run.sh is not executable")

    def test_runner_fails_fast_on_sql_errors(self) -> None:
        # Without ON_ERROR_STOP a raised assertion is printed and the script
        # still exits 0, which is worse than not running the suite at all.
        self.assertIn("ON_ERROR_STOP=1", self.runner)

    def test_every_suite_is_registered(self) -> None:
        registered = set(re.findall(r"^\\s*([A-Za-z0-9_]+\\.sql)\\s*$", self.runner, re.MULTILINE))
        present = {p.name for p in TESTS_DIR.glob("*.sql")}
        missing = sorted(present - registered)
        self.assertEqual(
            missing,
            [],
            "these suites exist but supabase/tests/run.sh never runs them: "
            f"{missing}. Add them to the SUITES array.",
        )

    def test_runner_does_not_reference_absent_suites(self) -> None:
        registered = set(re.findall(r"^\\s*([A-Za-z0-9_]+\\.sql)\\s*$", self.runner, re.MULTILINE))
        present = {p.name for p in TESTS_DIR.glob("*.sql")}
        stale = sorted(registered - present)
        self.assertEqual(stale, [], f"run.sh lists suites that do not exist: {stale}")


class SuiteSafetyTests(unittest.TestCase):
    """Every suite must leave the database exactly as it found it."""

    def _suites(self) -> list[pathlib.Path]:
        return sorted(TESTS_DIR.glob("*.sql"))

    def test_every_suite_is_transactional_or_declared_read_only(self) -> None:
        offenders = []
        for path in self._suites():
            if path.name in READ_ONLY_SUITES:
                continue
            statements = _executable_statements(path.read_text(encoding="utf-8"))
            lowered = [s.lower() for s in statements]
            if not any(s.startswith("begin") for s in lowered):
                offenders.append(f"{path.name}: no BEGIN")
            elif not any(s.startswith("rollback") for s in lowered):
                offenders.append(f"{path.name}: no ROLLBACK")
        self.assertEqual(
            offenders,
            [],
            "suites that mutate data must open a transaction and roll it back, "
            f"otherwise they leave fixtures behind: {offenders}",
        )

    def test_read_only_suites_really_are_read_only(self) -> None:
        offenders = []
        for name in sorted(READ_ONLY_SUITES):
            path = TESTS_DIR / name
            if not path.is_file():
                offenders.append(f"{name}: declared read-only but missing")
                continue
            code = _strip_comments(path.read_text(encoding="utf-8"))
            if MUTATING.search(code):
                offenders.append(f"{name}: declared read-only but contains DML/DDL")
        self.assertEqual(offenders, [], f"{offenders}")

    def test_set_local_only_appears_inside_a_transaction(self) -> None:
        # SET LOCAL outside a transaction block is silently ignored, so the
        # suite runs as the owner role and bypasses RLS. That makes the
        # assertions vacuous rather than failing.
        offenders = []
        for path in self._suites():
            statements = _executable_statements(path.read_text(encoding="utf-8"))
            lowered = [s.lower() for s in statements]
            uses_set_local = any("set local" in s for s in lowered)
            if not uses_set_local:
                continue
            if not any(s.startswith("begin") for s in lowered):
                offenders.append(
                    f"{path.name}: uses SET LOCAL but never opens a transaction, "
                    "so identity switching is a no-op and RLS is never exercised"
                )
        self.assertEqual(offenders, [], f"{offenders}")

    def test_identity_switches_are_reset(self) -> None:
        # A suite that sets a role and never resets it would leak the role into
        # whatever runs next on the same connection.
        offenders = []
        for path in self._suites():
            code = _strip_comments(path.read_text(encoding="utf-8")).lower()
            if "set local role" in code and "reset role" not in code:
                offenders.append(f"{path.name}: sets a role but never RESET ROLE")
        self.assertEqual(offenders, [], f"{offenders}")


class MediaInvariantTests(unittest.TestCase):
    """The media-specific invariants the user's roadmap item depends on."""

    def test_view_once_suite_asserts_the_bucket_is_private(self) -> None:
        sql = (TESTS_DIR / "view_once_photos.sql").read_text(encoding="utf-8")
        lowered = sql.lower()
        self.assertIn("gaga-view-once", lowered)
        self.assertIn("public", lowered)
        # The suite must actually check the bucket's public flag rather than
        # merely mention the bucket name.
        self.assertRegex(lowered, r"storage\\.buckets")

    def test_view_once_suite_denies_anonymous_execution(self) -> None:
        lowered = (TESTS_DIR / "view_once_photos.sql").read_text(encoding="utf-8").lower()
        self.assertIn("anon", lowered)
        self.assertIn("has_function_privilege", lowered)

    def test_chat_media_privacy_is_asserted_somewhere(self) -> None:
        # The blanket public-read policy on chat-media was a real production
        # hole. Some suite must keep asserting that the bucket stays private.
        combined = "\\n".join(
            p.read_text(encoding="utf-8").lower() for p in TESTS_DIR.glob("*.sql")
        )
        self.assertIn("chat-media", combined)
        self.assertRegex(combined, r"public\\s*=\\s*false|not\\s+\\w*public|public\\s*<>")


if __name__ == "__main__":
    unittest.main()
