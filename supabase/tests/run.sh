#!/usr/bin/env bash
#
# Run every SQL regression suite in supabase/tests/ against a throwaway
# PostgreSQL/Supabase database.
#
# Why this exists
# ---------------
# These suites assert the access-control invariants that the media, view-once,
# wallet, privacy and device surfaces depend on: that chat-media and
# voice-messages are private buckets, that only a chat participant can sign an
# object, that a view-once photo is consumed under a row lock, that an
# anonymous role cannot execute a privileged RPC, and so on. They were written
# carefully and then never executed by anything, so a regression in any of them
# would have shipped silently.
#
# Usage
# -----
#   supabase/tests/run.sh                 # local Supabase stack (needs Docker)
#   DATABASE_URL=postgres://... supabase/tests/run.sh
#
# With DATABASE_URL the script connects to that database instead of starting a
# stack. That database MUST already have the migrations applied; it is meant
# for a disposable clone, never for the production project.
#
# Every suite is required to be self-cleaning: it either runs inside
# BEGIN/ROLLBACK or is a read-only catalogue check. `run.sh` additionally sets
# ON_ERROR_STOP so a raised assertion fails the run instead of being printed
# and ignored.
#
# Exit status is 0 only when every suite passes.

set -euo pipefail

HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$HERE/../.." && pwd)"

# Suites executed by this script, in order. android-native/ci/test_supabase_sql_suites.py
# asserts that this list matches the .sql files actually present in the
# directory, so a new suite cannot be added and silently never run.
SUITES=(
  account_privacy.sql
  chat_media_privacy.sql
  daily_life_rls.sql
  device_registration_guard.sql
  external_wallets.sql
  gaga_contact_remarks_private.sql
  gaga_messaging_rls_auth_cache.sql
  legacy_rpc_active_session_guards.sql
  verified_account_directory.sql
  view_once_photos.sql
  wallet_legacy_transfer_contract.sql
)

psql_run() {
  # --single-transaction is deliberately NOT used: the suites manage their own
  # transaction so that a failure inside one suite cannot abort the next.
  psql "$1" \
    --no-psqlrc \
    --quiet \
    --set ON_ERROR_STOP=1 \
    --file "$2"
}

started_stack=0
cleanup() {
  if [[ "$started_stack" == "1" ]]; then
    echo
    echo "Stopping local Supabase stack..."
    supabase stop --no-backup >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

if [[ -n "${DATABASE_URL:-}" ]]; then
  echo "Using DATABASE_URL (external database, migrations must already be applied)"
  db_url="$DATABASE_URL"
else
  command -v supabase >/dev/null 2>&1 || {
    echo "error: supabase CLI not found and DATABASE_URL is unset." >&2
    echo "       Install the CLI (https://supabase.com/docs/guides/cli) or set DATABASE_URL." >&2
    exit 2
  }
  command -v docker >/dev/null 2>&1 || {
    echo "error: Docker is required to start the local Supabase stack." >&2
    exit 2
  }

  echo "Starting local Supabase stack..."
  ( cd "$ROOT" && supabase start --ignore-health-check >/dev/null )
  started_stack=1

  # Reset to a known schema so a suite can never pass because of residue left
  # by an earlier run.
  echo "Applying migrations to a clean database..."
  ( cd "$ROOT" && supabase db reset --local --no-seed >/dev/null )

  db_url="$( cd "$ROOT" && supabase status --output env 2>/dev/null \
    | sed -n 's/^DB_URL="\(.*\)"$/\1/p' )"
  if [[ -z "$db_url" ]]; then
    echo "error: could not read DB_URL from 'supabase status'." >&2
    exit 2
  fi
fi

failures=0
passed=0
failed_names=()

for suite in "${SUITES[@]}"; do
  path="$HERE/$suite"
  if [[ ! -f "$path" ]]; then
    echo "MISSING  $suite"
    failures=$((failures + 1))
    failed_names+=("$suite (missing)")
    continue
  fi

  printf '%-40s ' "$suite"
  if output="$(psql_run "$db_url" "$path" 2>&1)"; then
    echo "PASS"
    passed=$((passed + 1))
  else
    echo "FAIL"
    failures=$((failures + 1))
    failed_names+=("$suite")
    # Indent the server error so it is obvious which suite produced it.
    printf '%s\n' "$output" | sed 's/^/    /'
  fi
done

echo
echo "----------------------------------------"
echo "suites passed: $passed"
echo "suites failed: $failures"
if (( failures > 0 )); then
  echo "failed: ${failed_names[*]}"
  echo "----------------------------------------"
  exit 1
fi
echo "----------------------------------------"
