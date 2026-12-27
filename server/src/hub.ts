/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
// E1-A (owner 2026-11-22): the Yumeiro Hub catalog. Shelves, search and title pages for the one built-in
// "Yumeiro" source, built from TMDB (https://developer.themoviedb.org). The TMDB token is a Worker secret,
// never in the app. Only metadata is served (titles, years, posters, seasons); no video, no links.
// No 18+: include_adult=false on every call, and adult titles are dropped again here.

export type Kind = "movie" | "tv";

export interface HubItem {
  id: string; // "movie:603" / "tv:1396"
  type: Kind;
  title: string;
  original?: string;
  year?: number;
  poster?: string;
  lang?: string;
  anime?: boolean;
  /** Group O (B14, F8, F9): release or first-air day, TMDB's own score (with its vote count) and genre names. */
  date?: string;
  rating?: number;
  votes?: number;
  genres?: string[];
  /** Group W (B2): a wide still for genre and service art (w780). */
  backdrop?: string;
}

export interface HubTitle extends HubItem {
  overview?: string;
  backdrop?: string;
  genres: string[];
  /** Group O (F5): where it streams in the asked region (TMDB / JustWatch data), names only. */
  streaming?: string[];
  imdb?: string;
  tmdb: number;
  runtime?: number;
  rating?: number;
  seasons?: { n: number; count: number; name?: string }[];
  /** B20 (taste): TMDB keywords (themes such as "time travel", "revenge"), names only, at most 20. */
  keywords?: string[];
  /** R28-47: production companies (and, for series, networks) with TMDB logos, at most 16. */
  companies?: { name: string; logo?: string; net?: boolean }[];
  /** r41 item 63: top-billed cast (name, character, photo), at most 20. */
  cast?: { name: string; role?: string; photo?: string }[];
  /** r41 item 63: key crew (director, writer, composer, creator, producer), at most 16. */
  crew?: { name: string; job: string; photo?: string }[];
}

/** Home shelves: key -> [TMDB path, query]. The app shows them in this order. */
export const SHELVES: Record<string, { name: string; path: string; q?: Record<string, string> }> = {
  // Group O (F6): "Hot right now" (today's trending films and series together) and all-time top films.
  hot_today: { name: "Hot right now", path: "/trending/all/day" },
  top_movies: { name: "Top rated movies", path: "/movie/top_rated" },
  trending_movies: { name: "Trending movies", path: "/trending/movie/week" },
  trending_tv: { name: "Trending series", path: "/trending/tv/week" },
  popular_movies: { name: "Popular movies", path: "/movie/popular" },
  top_tv: { name: "Top rated series", path: "/tv/top_rated" },
  anime: { name: "Anime series", path: "/discover/tv", q: { with_genres: "16", with_original_language: "ja", sort_by: "popularity.desc" } },
  anime_movies: { name: "Anime movies", path: "/discover/movie", q: { with_genres: "16", with_original_language: "ja", sort_by: "popularity.desc" } },
  kdrama: { name: "Korean drama", path: "/discover/tv", q: { with_original_language: "ko", with_genres: "18", sort_by: "popularity.desc" } },
  cdrama: { name: "Chinese drama", path: "/discover/tv", q: { with_original_language: "zh", with_genres: "18", sort_by: "popularity.desc" } },
  jdrama: { name: "Japanese drama", path: "/discover/tv", q: { with_original_language: "ja", with_genres: "18", without_genres: "16", sort_by: "popularity.desc" } },
  thai: { name: "Thai series", path: "/discover/tv", q: { with_original_language: "th", sort_by: "popularity.desc" } },
  turkish: { name: "Turkish series", path: "/discover/tv", q: { with_original_language: "tr", sort_by: "popularity.desc" } },
  hindi: { name: "Hindi movies", path: "/discover/movie", q: { with_original_language: "hi", sort_by: "popularity.desc" } },
  telugu: { name: "Telugu movies", path: "/discover/movie", q: { with_original_language: "te", sort_by: "popularity.desc" } },
  tamil: { name: "Tamil movies", path: "/discover/movie", q: { with_original_language: "ta", sort_by: "popularity.desc" } },
  bangla: { name: "Bangla movies", path: "/discover/movie", q: { with_original_language: "bn", sort_by: "popularity.desc" } },
  spanish: { name: "Spanish-language series", path: "/discover/tv", q: { with_original_language: "es", sort_by: "popularity.desc" } },
  documentaries: { name: "Documentaries", path: "/discover/movie", q: { with_genres: "99", sort_by: "popularity.desc" } },
  kids: { name: "Kids and family", path: "/discover/tv", q: { with_genres: "10762", sort_by: "popularity.desc" } },
};

const IMG = "https://image.tmdb.org/t/p";

/** TMDB genre ids (stable, from /genre/movie/list and /genre/tv/list). Names only, no call needed. */
export const GENRES: Record<number, string> = {
  28: "Action", 12: "Adventure", 16: "Animation", 35: "Comedy", 80: "Crime", 99: "Documentary", 18: "Drama",
  10751: "Family", 14: "Fantasy", 36: "History", 27: "Horror", 10402: "Music", 9648: "Mystery", 10749: "Romance",
  878: "Science Fiction", 10770: "TV Movie", 53: "Thriller", 10752: "War", 37: "Western",
  10759: "Action & Adventure", 10762: "Kids", 10763: "News", 10764: "Reality", 10765: "Sci-Fi & Fantasy",
  10766: "Soap", 10767: "Talk", 10768: "War & Politics",
};
const ADULT = /\b(xxx|porn\w*|erotic\w*|hentai|nude|nudity|18\+)\b/i;
export const MAX_PAGE = 20;

// r75 (owner, 25 Dec): a person's own TMDB key, sent by the app as X-Tmdb-Key (as Nuvio's "Personal API key").
// Used for that call only: never stored, never logged, never part of the cache key (the answers are public data).

/** A TMDB v3 API key (32 hex) or a v4 read access token (a JWT); anything else is ignored. */
export function ownKey(raw: string | null | undefined): string | undefined {
  const k = (raw ?? "").trim();
  if (k.length > 1024) return undefined;
  return /^[0-9a-f]{32}$/.test(k) || /^eyJ[\w-]{10,}\.[\w-]{10,}\.[\w-]{10,}$/.test(k) ? k : undefined;
}

/** The TMDB call for [path] (`/discover/tv?...`): a v3 key goes in `api_key=`, a token in the bearer header. */
export function tmdbCall(path: string, key: string): { url: string; headers: Record<string, string> } {
  const base = `https://api.themoviedb.org/3${path}`;
  if (/^[0-9a-f]{32}$/.test(key)) return { url: `${base}${path.includes("?") ? "&" : "?"}api_key=${key}`, headers: { accept: "application/json" } };
  return { url: base, headers: { authorization: `Bearer ${key}`, accept: "application/json" } };
}
export const MAX_QUERY = 80;

type Raw = Record<string, unknown>;
const str = (v: unknown) => (typeof v === "string" && v.trim() ? v.trim() : undefined);
const num = (v: unknown) => (typeof v === "number" && Number.isFinite(v) ? v : undefined);

export function year(date: unknown): number | undefined {
  const y = Number(String(date ?? "").slice(0, 4));
  return y > 1800 && y < 3000 ? y : undefined;
}

/** One TMDB list row -> HubItem, or null for adult / person / broken rows (pure; unit-tested). */
export function item(r: Raw, fallback?: Kind): HubItem | null {
  const t = (str(r.media_type) as Kind | undefined) ?? fallback;
  if (t !== "movie" && t !== "tv") return null;
  if (r.adult === true) return null;
  const id = num(r.id);
  const title = str(t === "movie" ? r.title : r.name) ?? str(r.title) ?? str(r.name);
  if (!id || !title) return null;
  const original = str(t === "movie" ? r.original_title : r.original_name);
  if (ADULT.test(title) || (original && ADULT.test(original))) return null;
  const genres = Array.isArray(r.genre_ids) ? (r.genre_ids as unknown[]) : [];
  const lang = str(r.original_language);
  const out: HubItem = { id: `${t}:${id}`, type: t, title };
  if (original && original !== title) out.original = original;
  const y = year(t === "movie" ? r.release_date : r.first_air_date);
  if (y) out.year = y;
  const p = str(r.poster_path);
  if (p) out.poster = `${IMG}/w342${p}`;
  const bd = str(r.backdrop_path);
  if (bd) out.backdrop = `${IMG}/w780${bd}`;
  if (lang) out.lang = lang;
  if (genres.includes(16) && lang === "ja") out.anime = true;
  const d = str(t === "movie" ? r.release_date : r.first_air_date);
  if (d && /^\d{4}-\d{2}-\d{2}$/.test(d)) out.date = d;
  const votes = num(r.vote_count) ?? 0;
  const v = num(r.vote_average);
  // A score from a handful of votes is noise: only real ones (10 votes or more) are passed on.
  if (v && v > 0 && votes >= 10) { out.rating = Math.round(v * 10) / 10; out.votes = votes; }
  const names = genres.map((g) => GENRES[Number(g)]).filter((g): g is string => !!g);
  if (names.length) out.genres = names.slice(0, 4);
  return out;
}

/** TMDB title details -> HubTitle (pure; unit-tested). */
export function title(r: Raw, t: Kind): HubTitle | null {
  const base = item({ ...r, media_type: t, genre_ids: Array.isArray(r.genres) ? (r.genres as Raw[]).map((g) => g.id) : [] });
  if (!base) return null;
  const ext = (r.external_ids ?? {}) as Raw;
  const out: HubTitle = { ...base, tmdb: num(r.id)!, genres: Array.isArray(r.genres) ? (r.genres as Raw[]).map((g) => str(g.name)).filter((g): g is string => !!g) : [] };
  const ov = str(r.overview); if (ov) out.overview = ov.slice(0, 1500);
  const b = str(r.backdrop_path); if (b) out.backdrop = `${IMG}/w780${b}`;
  const imdb = str(r.imdb_id) ?? str(ext.imdb_id); if (imdb && imdb.startsWith("tt")) out.imdb = imdb;
  const rt = num(r.runtime) ?? (Array.isArray(r.episode_run_time) ? num((r.episode_run_time as unknown[])[0]) : undefined); if (rt) out.runtime = rt;
  // rating / votes come from item() (only real scores, 10 votes or more).
  const wp = ((r["watch/providers"] ?? {}) as Raw).results as Raw | undefined;
  const reg = typeof r._region === "string" ? r._region : "US";
  const here = (wp?.[reg] ?? {}) as Raw;
  const flat = Array.isArray(here.flatrate) ? (here.flatrate as Raw[]) : [];
  const streaming = [...new Set(flat.map((x) => str(x.provider_name)).filter((x): x is string => !!x))].slice(0, 8);
  if (streaming.length) out.streaming = streaming;
  if (t === "tv" && Array.isArray(r.seasons)) {
    out.seasons = (r.seasons as Raw[])
      .map((s) => ({ n: num(s.season_number) ?? -1, count: num(s.episode_count) ?? 0, name: str(s.name) }))
      .filter((s) => s.n >= 1 && s.count > 0)
      .slice(0, 60);
  }
  // B20: films carry keywords.keywords, series keywords.results.
  const kw = (r.keywords ?? {}) as Raw;
  const kwList = (Array.isArray(kw.keywords) ? kw.keywords : Array.isArray(kw.results) ? kw.results : []) as Raw[];
  const keywords = [...new Set(kwList.map((k) => str(k.name)).filter((k): k is string => !!k && k.length <= 60))].slice(0, 20);
  if (keywords.length) out.keywords = keywords;
  const co = (list: unknown, net: boolean) => (Array.isArray(list) ? (list as Raw[]) : [])
    .map((c) => {
      const name = str(c.name);
      if (!name) return null;
      const lp = str(c.logo_path);
      return { name: name.slice(0, 120), ...(lp ? { logo: `${IMG}/w185${lp}` } : {}), ...(net ? { net: true } : {}) };
    })
    .filter((c): c is { name: string; logo?: string; net?: boolean } => !!c);
  const companies = [...co(r.production_companies, false), ...(t === "tv" ? co(r.networks, true) : [])].slice(0, 16);
  if (companies.length) out.companies = companies;
  // r41 item 63: Cast & Crew for live action (TMDB credits; names, roles and photos only).
  const cr = (r.credits ?? {}) as Raw;
  const photo = (x: Raw) => { const pp = str(x.profile_path); return pp ? { photo: `${IMG}/w185${pp}` } : {}; };
  const cast = (Array.isArray(cr.cast) ? (cr.cast as Raw[]) : [])
    .slice().sort((a, b) => (num(a.order) ?? 999) - (num(b.order) ?? 999))
    .map((c) => { const name = str(c.name); if (!name) return null; const role = str(c.character); return { name: name.slice(0, 120), ...(role ? { role: role.slice(0, 120) } : {}), ...photo(c) }; })
    .filter((c): c is { name: string; role?: string; photo?: string } => !!c)
    .slice(0, 20);
  if (cast.length) out.cast = cast;
  const JOBS = ["Director", "Creator", "Screenplay", "Writer", "Novel", "Original Music Composer", "Director of Photography", "Producer", "Executive Producer"];
  const seen = new Set<string>();
  const creators: Raw[] = t === "tv" && Array.isArray(r.created_by) ? (r.created_by as Raw[]).map((c): Raw => ({ ...c, job: "Creator" })) : [];
  const crew = [...creators, ...(Array.isArray(cr.crew) ? (cr.crew as Raw[]) : [])]
    .filter((c) => JOBS.includes(str(c.job) ?? ""))
    .sort((a, b) => JOBS.indexOf(str(a.job)!) - JOBS.indexOf(str(b.job)!))
    .map((c) => { const name = str(c.name)!; const job = str(c.job)!; const k = name + "|" + job; if (!name || seen.has(k)) return null; seen.add(k); return { name: name.slice(0, 120), job, ...photo(c) }; })
    .filter((c): c is { name: string; job: string; photo?: string } => !!c)
    .slice(0, 16);
  if (crew.length) out.crew = crew;
  return out;
}

/** The TMDB request for a hub call, or an error code (pure; unit-tested). */
export function plan(path: string, params: URLSearchParams, today: string = new Date().toISOString().slice(0, 10)): { tmdb: string; also?: string; kind?: Kind; ttl: number } | { error: string } {
  const page = Math.min(Math.max(Number(params.get("page") ?? "1") | 0, 1), MAX_PAGE);
  if (path === "/v1/hub/shelves") return { tmdb: "", ttl: 86_400 };
  if (path === "/v1/hub/catalog") {
    const s = SHELVES[params.get("shelf") ?? ""];
    if (!s) return { error: "bad_shelf" };
    const q = new URLSearchParams({ ...(s.q ?? {}), include_adult: "false", page: String(page) });
    const kind: Kind | undefined = s.path.includes("/tv") ? "tv" : s.path.includes("/movie") ? "movie" : undefined;
    return { tmdb: `${s.path}?${q}`, kind, ttl: 6 * 3600 };
  }
  if (path === "/v1/hub/search") {
    const text = (params.get("q") ?? "").trim().slice(0, MAX_QUERY);
    if (!text) return { error: "bad_query" };
    return { tmdb: `/search/multi?${new URLSearchParams({ query: text, include_adult: "false", page: String(page) })}`, ttl: 3600 };
  }
  if (path === "/v1/hub/title") {
    const t = params.get("type");
    const id = Number(params.get("id"));
    if ((t !== "movie" && t !== "tv") || !Number.isInteger(id) || id <= 0 || id > 1e9) return { error: "bad_title" };
    return { tmdb: `/${t}/${id}?append_to_response=external_ids,watch/providers,keywords,credits`, kind: t, ttl: 24 * 3600 };
  }
  // Group O (F6 "If you like"): TMDB's recommendations for one title.
  if (path === "/v1/hub/recommend") {
    const t = params.get("type");
    const id = Number(params.get("id"));
    if ((t !== "movie" && t !== "tv") || !Number.isInteger(id) || id <= 0 || id > 1e9) return { error: "bad_title" };
    return { tmdb: `/${t}/${id}/recommendations?${new URLSearchParams({ page: String(page) })}`, kind: t, ttl: 24 * 3600 };
  }
  // Group O (F5): the streaming services TMDB knows in a region, most used first.
  if (path === "/v1/hub/providers") {
    const region = iso2(params.get("region")) ?? "US";
    // Group W (B3): films and series lists are merged in the Worker (one card per service, not two).
    return { tmdb: `/watch/providers/movie?${new URLSearchParams({ watch_region: region })}`, also: `/watch/providers/tv?${new URLSearchParams({ watch_region: region })}`, ttl: 24 * 3600 };
  }
  if (path === "/v1/hub/discover") return discover(params, page, today);
  return { error: "not_found" };
}

const yearParam = (v: string | null) => { const y = Number(v); return Number.isInteger(y) && y >= 1900 && y <= 2100 ? y : undefined; };
const iso2 = (v: string | null) => (v && /^[A-Z]{2}$/.test(v) ? v : undefined);
const ids = (v: string | null, max: number) => (v ?? "").split(/[,|]/).map(Number).filter((n) => Number.isInteger(n) && n > 0 && n < 1e6).slice(0, max);

/** Adds [days] to an ISO day (UTC), pure. */
export function plusDays(day: string, days: number): string {
  const d = new Date(`${day}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}

export const UPCOMING_DAYS = 60;

/**
 * Group O (B14, F5, F6, F9): one whitelisted TMDB Discover call. Only known parameters pass, each checked, so
 * the edge cache sees a small set of keys.
 *  type movie|tv · sort popular|top|new|upcoming · genre ids (up to 3, all must match) · provider ids (up to 3,
 *  any) with region · origin (country of origin) · lang (original language) · anime=1.
 * "upcoming" uses an explicit forward window (today .. +60 days) instead of TMDB's rolling /upcoming lists,
 * which are mostly already-released titles; for series it is the first air date.
 */
export function discover(params: URLSearchParams, page: number, today: string): { tmdb: string; kind: Kind; ttl: number } | { error: string } {
  const t = params.get("type");
  if (t !== "movie" && t !== "tv") return { error: "bad_type" };
  const sort = params.get("sort") ?? "popular";
  if (!["popular", "top", "new", "upcoming", "rating"].includes(sort)) return { error: "bad_sort" };
  const date = t === "movie" ? "primary_release_date" : "first_air_date";
  const q: Record<string, string> = { include_adult: "false", page: String(page) };
  const genres = ids(params.get("genre"), 3);
  const providers = ids(params.get("provider"), 3);
  const region = iso2(params.get("region"));
  const origin = iso2(params.get("origin"));
  const lang = params.get("lang");
  // Group W (B1, B2): themes (TMDB keyword ids, all of them, like genres), a year range and a lowest score.
  const keywords = ids(params.get("keyword"), 3);
  const yFrom = yearParam(params.get("year_from"));
  const yTo = yearParam(params.get("year_to"));
  const minRating = Number(params.get("min_rating"));
  if (params.get("anime") === "1") { genres.push(16); q.with_original_language = "ja"; }
  if (keywords.length) q.with_keywords = keywords.join(",");
  if (yFrom) q[`${date}.gte`] = `${yFrom}-01-01`;
  if (yTo) q[`${date}.lte`] = `${yTo}-12-31`;
  if (Number.isFinite(minRating) && minRating >= 1 && minRating <= 9) { q["vote_average.gte"] = String(Math.floor(minRating)); q["vote_count.gte"] ??= "50"; }
  if (genres.length) q.with_genres = [...new Set(genres)].join(",");
  if (providers.length) { q.with_watch_providers = providers.join("|"); q.watch_region = region ?? "US"; q.with_watch_monetization_types = "flatrate"; }
  if (origin) q.with_origin_country = origin;
  if (lang && /^[a-z]{2}$/.test(lang)) q.with_original_language = lang;
  switch (sort) {
    case "popular": q.sort_by = "popularity.desc"; break;
    case "top": q.sort_by = "vote_average.desc"; q["vote_count.gte"] = t === "movie" ? "300" : "150"; break;
    case "rating": q.sort_by = "vote_average.desc"; q["vote_count.gte"] ??= "100"; break;
    case "new": q.sort_by = `${date}.desc`; if (!q[`${date}.lte`] || q[`${date}.lte`] > today) q[`${date}.lte`] = today; q["vote_count.gte"] ??= "5"; break;
    case "upcoming": q.sort_by = "popularity.desc"; q[`${date}.gte`] = today; q[`${date}.lte`] = plusDays(today, UPCOMING_DAYS); break;
  }
  return { tmdb: `/discover/${t}?${new URLSearchParams(q)}`, kind: t, ttl: sort === "upcoming" || sort === "new" ? 6 * 3600 : 12 * 3600 };
}

export function shelves() {
  return { shelves: Object.entries(SHELVES).map(([key, s]) => ({ key, name: s.name })) };
}

/**
 * Group W (B3): rent-and-buy stores, profile variants and comparison-site channels. They are not services anyone
 * subscribes to, and several carry almost the same logo as a real service (Apple TV Store next to Apple TV+).
 * Ids read from the live TMDB lists (US, IN, GB, BD, JP), 2026-11-27.
 */
const NOT_A_SERVICE = new Set([2, 3, 7, 10, 175, 192, 332, 2285, 2784, 2785, 2791, 1796, 1825]);
/** The services most people have, pinned to the front (in the region's own order); the rest follow, also in it. */
export const MAJOR_SERVICES = [8, 9, 119, 337, 1899, 350, 283, 15, 531, 386, 2336, 232, 237, 315, 11, 526];

/** True when [name] / [id] is a service you subscribe to (pure; unit-tested). */
export function subscribable(id: number, name: string): boolean {
  if (NOT_A_SERVICE.has(id)) return false;
  const n = name.toLowerCase().trim();
  return !/(amazon channel|apple tv channel|roku premium channel|\bchannel$|\bstore$|\bkids$|with ads$|standard with ads|basic with ads)/.test(n);
}

/** Group O (F5) + W (B3): TMDB watch providers (films and series lists merged) -> the 40 most used in [region]. */
export function providers(body: Raw, region: string, also?: Raw): { id: number; name: string; logo?: string }[] {
  const rows = [...(Array.isArray(body.results) ? (body.results as Raw[]) : []), ...(Array.isArray(also?.results) ? (also!.results as Raw[]) : [])];
  const prio = (r: Raw) => num(((r.display_priorities ?? {}) as Raw)[region]) ?? num(r.display_priority) ?? 999;
  const rank = (id: number) => (MAJOR_SERVICES.includes(id) ? 0 : 1);
  const seen = new Set<number>();
  const names = new Set<string>();
  return rows
    .filter((r) => num(r.provider_id) && str(r.provider_name) && subscribable(num(r.provider_id)!, str(r.provider_name)!))
    .sort((a, b) => rank(num(a.provider_id)!) - rank(num(b.provider_id)!) || prio(a) - prio(b) || str(a.provider_name)!.localeCompare(str(b.provider_name)!))
    .filter((r) => {
      const id = num(r.provider_id)!, n = str(r.provider_name)!.toLowerCase().replace(/[^a-z0-9]/g, "");
      if (seen.has(id) || names.has(n)) return false;
      seen.add(id); names.add(n); return true;
    })
    .slice(0, 40)
    .map((r) => {
      const logo = str(r.logo_path);
      return { id: num(r.provider_id)!, name: str(r.provider_name)!, ...(logo ? { logo: `${IMG}/w154${logo}` } : {}) };
    });
}

/** Shapes a TMDB answer for the app (pure; unit-tested). */
export function shape(path: string, body: Raw, kind?: Kind, region?: string, also?: Raw): unknown {
  if (path === "/v1/hub/title") return title({ ...body, _region: region ?? "US" }, kind!) ?? { error: "not_found" };
  if (path === "/v1/hub/providers") return { providers: providers(body, region ?? "US", also) };
  const rows = Array.isArray(body.results) ? (body.results as Raw[]) : [];
  const items = rows.map((r) => item(r, kind)).filter((x): x is HubItem => !!x);
  const page = num(body.page) ?? 1, pages = num(body.total_pages) ?? 1;
  return { items, hasNext: page < Math.min(pages, MAX_PAGE) };
}
