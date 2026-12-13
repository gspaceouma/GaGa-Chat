export type StorageObject = { bucket: string; path: string };

/** Resolve only supported Storage object URLs belonging to this exact project. */
export function storageObject(url: string, expectedOrigin: string): StorageObject | null {
  try {
    const parsed = new URL(url);
    if (parsed.origin !== expectedOrigin || parsed.username || parsed.password) return null;
    const parts = parsed.pathname.split("/").filter(Boolean);
    const objectIndex = parts.indexOf("object");
    if (objectIndex < 0 || objectIndex + 2 >= parts.length) return null;
    const mode = parts[objectIndex + 1];
    const bucket = parts[objectIndex + 2];
    const pathParts = parts.slice(objectIndex + 3);
    if (!["public", "sign", "authenticated"].includes(mode)) return null;
    if (!["chat-media", "voice-messages"].includes(bucket) || pathParts.length === 0) return null;
    const decoded = pathParts.map((part) => decodeURIComponent(part));
    if (decoded.some((part) => part === "." || part === ".." || /[\x00-\x1F\x7F]/.test(part))) return null;
    return { bucket, path: decoded.join("/") };
  } catch {
    return null;
  }
}
