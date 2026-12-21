export type RetentionChunkResult = {
  objectCount: number;
  removed: boolean;
  markedDeleted: boolean;
};

export function retentionChunkCount(result: RetentionChunkResult): {
  deletedObjects: number;
  failedObjects: number;
} {
  if (!result.removed || !result.markedDeleted) {
    return { deletedObjects: 0, failedObjects: result.objectCount };
  }
  return { deletedObjects: result.objectCount, failedObjects: 0 };
}
