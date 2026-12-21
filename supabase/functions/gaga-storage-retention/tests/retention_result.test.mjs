import test from "node:test";
import assert from "node:assert/strict";
import { retentionChunkCount } from "../retention_result.ts";

test("counts every deleted queue object", () => {
  assert.deepEqual(retentionChunkCount({
    objectCount: 3,
    removed: true,
    markedDeleted: true,
  }), { deletedObjects: 3, failedObjects: 0 });
});

test("counts every failed queue object", () => {
  assert.deepEqual(retentionChunkCount({
    objectCount: 3,
    removed: false,
    markedDeleted: false,
  }), { deletedObjects: 0, failedObjects: 3 });
  assert.deepEqual(retentionChunkCount({
    objectCount: 2,
    removed: true,
    markedDeleted: false,
  }), { deletedObjects: 0, failedObjects: 2 });
});
