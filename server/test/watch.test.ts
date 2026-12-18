/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
// r48 item 41: Watch together rooms. Pure rules, the HTTP entry and the room's message handling (with an in-memory
// Durable Object state and sockets). The real WebSocket path is covered by test/load/watch-live.mjs against wrangler dev.
import { test } from "node:test";
import assert from "node:assert/strict";
import worker, { type Env } from "../src/index.ts";
import { CODE_LENGTH, MAX_PER_SECOND, WatchRoom, accept, allow, cleanName, emptyState, isCode, newCode, parseInbound, uniform } from "../src/watch.ts";

test("codes: 6 characters, no look-alikes", () => {
  for (let i = 0; i < 200; i++) { const c = newCode(); assert.equal(c.length, CODE_LENGTH); assert.ok(isCode(c), c); }
  assert.ok(!isCode("ABCDE0")); assert.ok(!isCode("abcdef")); assert.ok(!isCode("ABCDEFG")); assert.ok(!isCode("ABCDE1"));
});

test("codes: letters are uniform (values from the incomplete last block of 2^32 are drawn again)", () => {
  // 2^32 % 31 = 4: the last 4 values would have made letters 0..3 more likely with a plain modulo.
  const seq = [0xffff_ffff, 0xffff_fffd, 0xffff_fffc, 37];
  let i = 0;
  assert.equal(uniform(31, () => seq[i++]), 37 % 31);
  assert.equal(i, 4, "the three biased draws were rejected");
  assert.equal(uniform(31, () => 0xffff_fffb), 0xffff_fffb % 31, "the highest unbiased value is kept");
});

test("accept: validates, clamps and stamps a proposed state", () => {
  const prev = { ...emptyState(), seq: 4 };
  const s = accept(prev, { api: "Hub", url: "https://x/1", version: "sub", index: 3, title: "T", positionMs: 12_345.6, playing: true, extra: 1 }, "p1", 1000)!;
  assert.deepEqual(s, { api: "Hub", url: "https://x/1", version: "sub", index: 3, title: "T", positionMs: 12_346, playing: true, at: 1000, seq: 5, by: "p1" });
  assert.equal(accept(prev, { api: "", url: "u" }, "p", 1), null, "no title, nothing to follow");
  assert.equal(accept(prev, "x", "p", 1), null);
  const c = accept(prev, { api: "A", url: "u", positionMs: -5, index: 9e9, playing: "yes", title: "x".repeat(500) }, "p", 1)!;
  assert.equal(c.positionMs, 0); assert.equal(c.index, 100_000); assert.equal(c.playing, false); assert.equal(c.title.length, 200);
});

test("names and messages", () => {
  assert.equal(cleanName("  Siam\u0007 "), "Siam"); assert.equal(cleanName(""), "Guest"); assert.equal(cleanName(null), "Guest"); assert.equal(cleanName("x".repeat(80)).length, 32);
  assert.deepEqual(parseInbound('{"t":"ping","c":5}'), { t: "ping", c: 5 });
  assert.deepEqual(parseInbound('{"t":"state","s":{"a":1}}'), { t: "state", s: { a: 1 } });
  assert.equal(parseInbound("nope"), null); assert.equal(parseInbound('{"t":"kick"}'), null); assert.equal(parseInbound("x".repeat(5000)), null);
});

test("allow: at most MAX_PER_SECOND state messages a second per socket", () => {
  let t: number[] = [];
  for (let i = 0; i < MAX_PER_SECOND; i++) t = allow(t, 1000 + i)!;
  assert.equal(allow(t, 1100), null);
  assert.ok(allow(t, 2050), "a second later it opens again");
});

function fakeRoom() {
  const store = new Map<string, unknown>();
  const sockets: FakeWs[] = [];
  const ctx = {
    storage: {
      get: async (k: string) => store.get(k), put: async (k: string, v: unknown) => { store.set(k, structuredClone(v)); },
      deleteAll: async () => { store.clear(); },
    },
    getWebSockets: () => sockets.filter((s) => s.readyState === 1),
    acceptWebSocket: (ws: FakeWs) => { sockets.push(ws); },
  };
  return { room: new WatchRoom(ctx as unknown as DurableObjectState, {}), store, sockets };
}
class FakeWs {
  readyState = 1; att: unknown = null; got: Record<string, unknown>[] = [];
  serializeAttachment(a: unknown) { this.att = structuredClone(a); }
  deserializeAttachment() { return this.att; }
  send(t: string) { this.got.push(JSON.parse(t)); }
  close() { this.readyState = 3; }
}

test("room: joins need a live room; create refuses a busy code", async () => {
  const { room, store, sockets } = fakeRoom();
  const ws = (q: string) => new Request(`https://r/v1/watch/ABCDEF?${q}`, { headers: { upgrade: "websocket" } });
  assert.equal((await room.fetch(new Request("https://r/v1/watch/ABCDEF"))).status, 426);
  assert.equal((await room.fetch(ws("name=a"))).status, 404, "no room with that code");
  store.set("room", { state: emptyState(), createdAt: 1 });
  sockets.push(Object.assign(new FakeWs(), { att: { id: "x", name: "X", times: [] } }));
  assert.equal((await room.fetch(ws("create=1"))).status, 409);
  for (let i = 1; i < 8; i++) sockets.push(Object.assign(new FakeWs(), { att: { id: "p" + i, name: "P", times: [] } }));
  assert.equal((await room.fetch(ws("name=late"))).status, 429, "8 people max");
});

test("room: a change from anyone reaches everyone, newest seq; the last one out clears the room", async () => {
  const { room, store, sockets } = fakeRoom();
  const a = Object.assign(new FakeWs(), { att: { id: "a", name: "A", times: [] } });
  const b = Object.assign(new FakeWs(), { att: { id: "b", name: "B", times: [] } });
  sockets.push(a, b);
  store.set("room", { state: emptyState(), createdAt: 1 });
  await room.webSocketMessage(b as unknown as WebSocket, JSON.stringify({ t: "state", s: { api: "Hub", url: "u", index: 0, positionMs: 5000, playing: true } }));
  const fromB = a.got.at(-1)!;
  assert.equal(fromB.t, "state");
  assert.deepEqual({ ...(fromB.s as object), at: 0 }, { api: "Hub", url: "u", version: "", index: 0, title: "", positionMs: 5000, playing: true, at: 0, seq: 1, by: "b" });
  assert.equal(b.got.at(-1)!.t, "state", "the sender gets it too (its seq)");
  await room.webSocketMessage(a as unknown as WebSocket, JSON.stringify({ t: "state", s: { api: "Hub", url: "u", index: 1, positionMs: 0, playing: false } }));
  assert.equal((b.got.at(-1)!.s as { seq: number; index: number; by: string }).seq, 2);
  assert.equal((b.got.at(-1)!.s as { by: string }).by, "a");
  await room.webSocketMessage(a as unknown as WebSocket, JSON.stringify({ t: "ping", c: 7 }));
  assert.equal(a.got.at(-1)!.t, "pong"); assert.equal(a.got.at(-1)!.c, 7);
  await room.webSocketClose(a as unknown as WebSocket);
  assert.deepEqual(b.got.at(-1), { t: "people", people: [{ id: "b", name: "B" }] });
  assert.ok(store.has("room"));
  await room.webSocketClose(b as unknown as WebSocket);
  assert.equal(store.size, 0, "nothing kept after the room empties");
});

test("HTTP: /v1/watch/new gives a code; rooms need the binding, a valid code and a WebSocket", async () => {
  const off = {} as Env;
  assert.equal((await worker.fetch(new Request("https://api/v1/watch/new", { method: "POST" }), off)).status, 503);
  let forwarded = "";
  const env = { WATCH_ROOMS: { idFromName: (n: string) => n, get: (id: string) => ({ fetch: async () => { forwarded = id; return new Response("ok"); } }) },
    WATCH: { limit: async () => ({ success: true }) } } as unknown as Env;
  const r = await worker.fetch(new Request("https://api/v1/watch/new", { method: "POST" }), env);
  const { code } = (await r.json()) as { code: string };
  assert.ok(isCode(code));
  assert.equal((await worker.fetch(new Request("https://api/v1/watch/ABCDE0"), env)).status, 400);
  assert.equal((await worker.fetch(new Request("https://api/v1/watch/ABCDEF"), env)).status, 426);
  await worker.fetch(new Request("https://api/v1/watch/ABCDEF", { headers: { upgrade: "websocket" } }), env);
  assert.equal(forwarded, "ABCDEF");
  const slow = { ...env, WATCH: { limit: async () => ({ success: false }) } } as unknown as Env;
  assert.equal((await worker.fetch(new Request("https://api/v1/watch/ABCDEF", { headers: { upgrade: "websocket" } }), slow)).status, 429);
});
