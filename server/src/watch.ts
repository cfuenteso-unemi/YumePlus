/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
// r48 item 41: Watch together over the internet. One Durable Object per room relays the shared playback state
// (title, episode, play/pause, position) between up to MAX_PEOPLE phones over WebSockets. No account, no video
// passes through here (every phone streams from its own source), and nothing is kept once the room is empty.

export const CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; // no 0/O, 1/I/L
export const CODE_LENGTH = 6;
export const MAX_PEOPLE = 8;
/** Per socket: more state messages than this in one second are dropped (a stuck slider can't flood the room). */
export const MAX_PER_SECOND = 8;

export interface PlayState {
  api: string; url: string; version: string; index: number; title: string;
  positionMs: number; playing: boolean;
  /** Server clock when positionMs was true. */
  at: number;
  /** Raised by one for every accepted change; the newest wins. */
  seq: number;
  /** Who made the change (person id), so a phone can tell its own echo. */
  by: string;
}

export interface Person { id: string; name: string }

export const emptyState = (): PlayState => ({ api: "", url: "", version: "", index: -1, title: "", positionMs: 0, playing: false, at: 0, seq: 0, by: "" });

export function isCode(c: string): boolean {
  if (c.length !== CODE_LENGTH) return false;
  for (const ch of c) if (!CODE_ALPHABET.includes(ch)) return false;
  return true;
}

/**
 * A uniform random integer in [0, n). Plain `x % n` favoured the first letters of the alphabet (CodeQL #144); values
 * from the incomplete last block of 2^32 are drawn again (rejection sampling), so every letter is equally likely.
 */
export function uniform(n: number, next: () => number = () => crypto.getRandomValues(new Uint32Array(1))[0]): number {
  const limit = 0x1_0000_0000 - (0x1_0000_0000 % n);
  for (;;) {
    const x = next();
    if (x < limit) return x % n;
  }
}

export function newCode(rand: (n: number) => number = (n) => uniform(n)): string {
  let s = "";
  for (let i = 0; i < CODE_LENGTH; i++) s += CODE_ALPHABET[rand(CODE_ALPHABET.length)];
  return s;
}

const str = (v: unknown, max: number) => (typeof v === "string" ? v.slice(0, max) : "");
const int = (v: unknown, lo: number, hi: number, d: number) => (typeof v === "number" && Number.isFinite(v) ? Math.min(hi, Math.max(lo, Math.round(v))) : d);

/** A person's name as shown to the others: trimmed, no control characters, 1–32 characters. */
export function cleanName(v: unknown): string {
  const s = str(v, 64).replace(/[\u0000-\u001f\u007f]/g, "").trim().slice(0, 32);
  return s || "Guest";
}

/** Validates a phone's proposed state and stamps it; null = not a usable state. */
export function accept(prev: PlayState, raw: unknown, by: string, now: number): PlayState | null {
  if (!raw || typeof raw !== "object") return null;
  const o = raw as Record<string, unknown>;
  const next: PlayState = {
    api: str(o.api, 120), url: str(o.url, 1000), version: str(o.version, 80), index: int(o.index, -1, 100_000, -1),
    title: str(o.title, 200), positionMs: int(o.positionMs, 0, 86_400_000, 0), playing: o.playing === true,
    at: now, seq: prev.seq + 1, by,
  };
  if (!next.api || !next.url) return null;
  return next;
}

/** Messages a phone may send. */
export type Inbound = { t: "state"; s: unknown } | { t: "ping"; c?: number };

export function parseInbound(text: string): Inbound | null {
  if (text.length > 4096) return null;
  try {
    const o = JSON.parse(text) as Record<string, unknown>;
    if (o.t === "state") return { t: "state", s: o.s };
    if (o.t === "ping") return { t: "ping", c: typeof o.c === "number" ? o.c : undefined };
  } catch { /* ignored */ }
  return null;
}

/** Sliding one-second budget per socket. */
export function allow(times: number[], now: number, max = MAX_PER_SECOND): number[] | null {
  const recent = times.filter((t) => now - t < 1000);
  if (recent.length >= max) return null;
  recent.push(now);
  return recent;
}

interface Attachment extends Person { times: number[] }
interface Stored { state: PlayState; createdAt: number }

/**
 * The room. Uses the WebSocket Hibernation API, so an idle room costs nothing; its state is in storage while anyone
 * is in it and deleted when the last person leaves. Free plan: SQLite-backed (see wrangler.toml migrations).
 */
export class WatchRoom {
  constructor(private ctx: DurableObjectState, _env: unknown) {}

  async fetch(req: Request): Promise<Response> {
    const url = new URL(req.url);
    if (req.headers.get("upgrade")?.toLowerCase() !== "websocket") return new Response("websocket only", { status: 426 });
    const create = url.searchParams.get("create") === "1";
    const stored = await this.ctx.storage.get<Stored>("room");
    const open = this.ctx.getWebSockets();
    if (create && stored && open.length > 0) return new Response("room exists", { status: 409 });
    if (!create && (!stored || open.length === 0)) return new Response("no such room", { status: 404 });
    if (open.length >= MAX_PEOPLE) return new Response("room full", { status: 429 });
    const room: Stored = create || !stored ? { state: emptyState(), createdAt: Date.now() } : stored;
    if (create || !stored) await this.ctx.storage.put("room", room);
    const id = str(url.searchParams.get("id"), 40) || crypto.randomUUID();
    const pair = new WebSocketPair();
    const [client, server] = [pair[0], pair[1]];
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment({ id, name: cleanName(url.searchParams.get("name")), times: [] } satisfies Attachment);
    server.send(JSON.stringify({ t: "welcome", you: id, s: room.state, now: Date.now(), people: this.people() }));
    this.broadcast({ t: "people", people: this.people() });
    return new Response(null, { status: 101, webSocket: client });
  }

  private people(): Person[] {
    return this.ctx.getWebSockets().map((ws) => ws.deserializeAttachment() as Attachment | null).filter((a): a is Attachment => !!a)
      .map(({ id, name }) => ({ id, name }));
  }

  private broadcast(msg: unknown) {
    const text = JSON.stringify(msg);
    for (const ws of this.ctx.getWebSockets()) { try { ws.send(text); } catch { /* closing */ } }
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer) {
    if (typeof message !== "string") return;
    const m = parseInbound(message);
    if (!m) return;
    const now = Date.now();
    if (m.t === "ping") { ws.send(JSON.stringify({ t: "pong", c: m.c, now })); return; }
    const a = ws.deserializeAttachment() as Attachment;
    const times = allow(a.times ?? [], now);
    if (!times) return;
    ws.serializeAttachment({ ...a, times });
    const room = await this.ctx.storage.get<Stored>("room");
    if (!room) return;
    const next = accept(room.state, m.s, a.id, now);
    if (!next) return;
    await this.ctx.storage.put("room", { ...room, state: next });
    this.broadcast({ t: "state", s: next, now });
  }

  async webSocketClose(ws: WebSocket) { await this.gone(ws); }
  async webSocketError(ws: WebSocket) { await this.gone(ws); }

  private async gone(ws: WebSocket) {
    try { ws.close(1000, "bye"); } catch { /* already closed */ }
    const left = this.ctx.getWebSockets().filter((w) => w !== ws && w.readyState === 1 /* OPEN */);
    if (left.length === 0) { await this.ctx.storage.deleteAll(); return; }
    const text = JSON.stringify({ t: "people", people: left.map((w) => w.deserializeAttachment() as Attachment).map(({ id, name }) => ({ id, name })) });
    for (const w of left) { try { w.send(text); } catch { /* closing */ } }
  }
}
