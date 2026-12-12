import { assertEquals } from "https://deno.land/std@0.224.0/assert/mod.ts";
import { storageObject } from "./storage_object.ts";

const origin = "https://nbwugievpiurxjdhkixo.supabase.co";

Deno.test("accepts public, signed, and authenticated objects on this project", () => {
  assertEquals(storageObject(origin + "/storage/v1/object/public/chat-media/rooms/a.jpg", origin), {
    bucket: "chat-media", path: "rooms/a.jpg",
  });
  assertEquals(storageObject(origin + "/storage/v1/object/sign/voice-messages/call%2Fclip.ogg?token=x", origin), {
    bucket: "voice-messages", path: "call/clip.ogg",
  });
  assertEquals(storageObject(origin + "/storage/v1/object/authenticated/chat-media/a.png", origin), {
    bucket: "chat-media", path: "a.png",
  });
});

Deno.test("rejects foreign origins and embedded URL credentials", () => {
  assertEquals(storageObject("https://attacker.example/storage/v1/object/public/chat-media/a.jpg", origin), null);
  assertEquals(storageObject("https://user:pass@nbwugievpiurxjdhkixo.supabase.co/storage/v1/object/public/chat-media/a.jpg", origin), null);
  assertEquals(storageObject("http://nbwugievpiurxjdhkixo.supabase.co/storage/v1/object/public/chat-media/a.jpg", origin), null);
});

Deno.test("rejects unsupported modes, buckets, and empty object paths", () => {
  assertEquals(storageObject(origin + "/storage/v1/object/upload/chat-media/a.jpg", origin), null);
  assertEquals(storageObject(origin + "/storage/v1/object/public/avatars/a.jpg", origin), null);
  assertEquals(storageObject(origin + "/storage/v1/object/public/chat-media", origin), null);
});

Deno.test("rejects malformed URLs, encoded traversal, and control characters", () => {
  assertEquals(storageObject("not a URL", origin), null);
  assertEquals(storageObject(origin + "/storage/v1/object/public/chat-media/%2e%2e/private.txt", origin), null);
  assertEquals(storageObject(origin + "/storage/v1/object/public/chat-media/a%00b", origin), null);
  assertEquals(storageObject(origin + "/storage/v1/object/public/chat-media/%ZZ", origin), null);
});
