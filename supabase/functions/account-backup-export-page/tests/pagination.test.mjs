import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const source = readFileSync(new URL("../index.ts", import.meta.url), "utf8");

test("paginated export derives account identity only from the verified caller JWT", () => {
  assert.match(source, /authenticatedUser\(authorization\)/);
  assert.match(source, /account_id:\s*user\.id/);
  assert.match(source, /Authorization:\s*authorization/);
  assert.doesNotMatch(source, /SUPABASE_SERVICE_ROLE_KEY|service_role/i);
});

test("pagination accepts only a bounded cursor, never caller-selected tables or filters", () => {
  assert.match(source, /Object\.keys\(body\)\.some\(key => key !== "cursor"\)/);
  assert.match(source, /byteLength > 512/);
  assert.match(source, /const SECTIONS: ExportSection\[\] = \[/);
  assert.doesNotMatch(source, /body\.(table|columns|filters|user_id|account_id)/);
  assert.doesNotMatch(source, /rest\/v1\/\$\{body\./);
});

test("fixed section sequence uses explicit projections and stable table ordering", () => {
  assert.match(source, /const ORDER_BY_TABLE/);
  assert.match(source, /order: ORDER_BY_TABLE\[table\]/);
  assert.match(source, /MAX_ROWS_PER_SECTION = 5000/);
  assert.match(source, /MAX_FILTER_IDS = 100/);
  assert.match(source, /exceeds the safe filter window/);
  assert.match(source, /PAGE_SIZE = 250/);
  assert.match(source, /section: section\.name/);
  assert.match(source, /next_cursor: next \? encodeCursor\(next\) : null/);
});

test("messages retain destroyed, expired, and disappearing-content exclusions", () => {
  assert.match(source, /\["destroyed", "eq\.false"\]/);
  assert.match(source, /expires_at\.is\.null,expires_at\.gt/);
  assert.match(source, /disappearing_timer\.is\.null,disappearing_timer\.eq\.0/);
  assert.match(source, /disappearing_initiated_at/);
});

test("dependent message and group sections are derived from caller-visible parent rows", () => {
  assert.match(source, /selectDependency\(auth, "group_members"/);
  assert.match(source, /selectDependency\(auth, "chats"/);
  assert.match(source, /selectDependency\(auth, "chat_user_settings"/);
  assert.match(source, /buildPrivateChatMediaManifest\(rows, SUPABASE_URL\)/);
});

test("section overflow fails instead of silently producing an incomplete archive", () => {
  assert.match(source, /cursor\.offset === MAX_ROWS_PER_SECTION && rows\.length > 0/);
  assert.match(source, /section exceeds its safe export limit/);
  assert.match(source, /client must accept pages only in the exact returned order/);
});
