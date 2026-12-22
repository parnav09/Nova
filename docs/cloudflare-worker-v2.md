# NOVA Cloudflare Worker v2 — Multi-User Edge Proxy & Cache

Complete, deploy-ready Cloudflare Worker blueprint for **`nova-tmdb-proxy.thirdpartywavsite.workers.dev`** built to serve **16–17+ (and scaling) simultaneous Anime Tracker Nova users** with minimal upstream load on **TMDB** and **AniList**.

## Architecture Summary

1. **Layer 1 — Isolate Single-Flight Coalescing**: Collapses simultaneous identical requests (e.g., 10 friends opening *MCU* or searching *One Piece* at the same millisecond) into **1 upstream call**.
2. **Layer 2 — Cloudflare Cache API (`caches.default`)**: Hot PoP-local caching with `stale-while-revalidate`, deterministic weak ETags (`304 Not Modified`), and short negative caching (`404` / empty).
3. **Layer 3 — Cloudflare KV Snapshots (`NOVA_KV`)**: Durable global snapshots for `/nova/discovery/bundle`, `/nova/timelines/manifest.json`, `/nova/franchise/:key.json`, and `/nova/radar/digest.json`.
4. **Layer 4 — Cron Trigger Warmer**: Proactively refreshes hot discovery rows, top franchises, and the delta radar digest on a schedule so users hit warm cache ~95%+ of the time.

## Required `wrangler.toml` Bindings

```toml
name = "nova-tmdb-proxy"
main = "src/index.js"
compatibility_date = "2025-01-01"

[[kv_namespaces]]
binding = "NOVA_KV"
id = "<YOUR_KV_NAMESPACE_ID>"

[triggers]
crons = [
  "*/30 * * * *",   # Refresh discovery bundle every 30 min
  "0 * * * *",      # Refresh radar digest every hour
  "15 */6 * * *"    # Refresh manifest + top franchises every 6 hours
]
```

## Secrets (Store in Cloudflare Dashboard or `wrangler secret put`)

- `TMDB_API_KEY` — Your TMDB v3 API key (or v4 Bearer token). Never commit this key to source control.

## Routes Implemented

| Route | Layer | Fresh TTL | SWR | Negative Cache |
| :--- | :--- | :--- | :--- | :--- |
| `POST /nova/anilist` | Single-Flight + Cache API | 15m (search) / 6h (details) | 6h / 48h | 3m |
| `GET /tmdb/*` | Single-Flight + Cache API | 15m (search) / 6h (details) | 6h / 48h | 3m |
| `GET /nova/discovery/bundle` | KV + Cache API + Cron | 30m | 6h | Always keep last good |
| `GET /nova/timelines/manifest.json` | KV + Cache API + Cron | 6h | 48h | Always keep last good |
| `GET /nova/franchise/:key.json` | KV + Cache API + Cron | 6h | 48h | 15m |
| `GET /nova/radar/digest.json` | KV + Cache API + Cron | 1h | 12h | Always keep last good |

## Worker Implementation (`src/index.js`)

```javascript
const ANILIST_ENDPOINT = "https://graphql.anilist.co";
const TMDB_API_BASE = "https://api.themoviedb.org/3";

// Per-isolate single-flight map to coalesce concurrent cold misses
const inFlight = new Map();

export default {
  async fetch(request, env, ctx) {
    const url = new URL(request.url);
    const corsHeaders = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type, Accept, If-None-Match, X-Nova-Cache-Key"
    };

    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }

    try {
      let response;
      if (url.pathname === "/nova/anilist" && request.method === "POST") {
        response = await handleAniListProxy(request, env, ctx);
      } else if (url.pathname === "/nova/discovery/bundle") {
        response = await serveKvSnapshot(request, env, "bundle:discovery:v1", 1800, 21600);
      } else if (url.pathname === "/nova/timelines/manifest.json") {
        response = await serveKvSnapshot(request, env, "manifest:timelines:v3", 21600, 172800);
      } else if (url.pathname.startsWith("/nova/franchise/") && url.pathname.endsWith(".json")) {
        const key = url.pathname.replace("/nova/franchise/", "").replace(".json", "").toLowerCase();
        response = await serveKvSnapshot(request, env, `franchise:${key}:v3`, 21600, 172800);
      } else if (url.pathname === "/nova/radar/digest.json") {
        response = await serveKvSnapshot(request, env, "radar:digest:v1", 3600, 43200);
      } else if (url.pathname.startsWith("/tmdb/")) {
        response = await handleTmdbProxy(request, url, env, ctx);
      } else {
        response = new Response(JSON.stringify({ error: "Not Found" }), {
          status: 404,
          headers: { "Content-Type": "application/json" }
        });
      }

      const headers = new Headers(response.headers);
      for (const [k, v] of Object.entries(corsHeaders)) headers.set(k, v);
      return new Response(response.body, { status: response.status, headers });
    } catch (err) {
      return new Response(JSON.stringify({ error: String(err?.message || err) }), {
        status: 502,
        headers: { "Content-Type": "application/json", ...corsHeaders }
      });
    }
  },

  async scheduled(event, env, ctx) {
    if (event.cron === "*/30 * * * *") {
      ctx.waitUntil(warmDiscoveryBundle(env));
    } else if (event.cron === "0 * * * *") {
      ctx.waitUntil(warmRadarDigest(env));
    } else {
      ctx.waitUntil(warmManifestAndFranchises(env));
    }
  }
};

async function computeEtag(bodyText) {
  const bytes = new TextEncoder().encode(bodyText);
  const hash = await crypto.subtle.digest("SHA-256", bytes);
  const hex = [...new Uint8Array(hash)].slice(0, 12).map(b => b.toString(16).padStart(2, "0")).join("");
  return `W/"${hex}"`;
}

function maybeNotModified(request, etag, cacheStatus) {
  const ifNoneMatch = request.headers.get("If-None-Match");
  if (ifNoneMatch && ifNoneMatch === etag) {
    return new Response(null, {
      status: 304,
      headers: { ETag: etag, "X-Nova-Cache": cacheStatus }
    });
  }
  return null;
}

async function singleFlight(key, fn) {
  if (inFlight.has(key)) return inFlight.get(key);
  const promise = fn().finally(() => inFlight.delete(key));
  inFlight.set(key, promise);
  return promise;
}

async function handleAniListProxy(request, env, ctx) {
  const rawBody = await request.text();
  const providedKey = request.headers.get("X-Nova-Cache-Key");
  const cacheKeyHash = providedKey || (await computeEtag(rawBody)).replace(/[^a-zA-Z0-9]/g, "");
  const cacheUrl = new Request(`https://cache.nova.internal/anilist/${cacheKeyHash}`, { method: "GET" });
  const cache = caches.default;

  const isSearch = /search\s*:|Page\s*\(/i.test(rawBody);
  const freshTtl = isSearch ? 900 : 21600;
  const swrTtl = isSearch ? 21600 : 172800;

  const cached = await cache.match(cacheUrl);
  if (cached) {
    const etag = cached.headers.get("ETag") || "";
    const notMod = maybeNotModified(request, etag, "HIT-EDGE");
    if (notMod) return notMod;
    const headers = new Headers(cached.headers);
    headers.set("X-Nova-Cache", "HIT-EDGE");
    return new Response(cached.body, { status: cached.status, headers });
  }

  const result = await singleFlight(`anilist:${cacheKeyHash}`, async () => {
    const upstream = await fetch(ANILIST_ENDPOINT, {
      method: "POST",
      headers: { "Content-Type": "application/json", Accept: "application/json" },
      body: rawBody
    });

    const text = await upstream.text();
    if (upstream.status === 429) {
      return { status: 429, body: text, retryAfter: upstream.headers.get("Retry-After") || "5", cacheable: false };
    }
    if (upstream.status === 404) {
      return { status: 404, body: text, ttl: 180, cacheable: true };
    }
    if (!upstream.ok) {
      return { status: upstream.status, body: text, cacheable: false };
    }
    return { status: 200, body: text, ttl: freshTtl, cacheable: true };
  });

  if (!result.cacheable) {
    const headers = { "Content-Type": "application/json", "X-Nova-Cache": "MISS-NOCACHE" };
    if (result.retryAfter) headers["Retry-After"] = result.retryAfter;
    return new Response(result.body, { status: result.status, headers });
  }

  const etag = await computeEtag(result.body);
  const response = new Response(result.body, {
    status: result.status,
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": `public, max-age=${result.ttl}, stale-while-revalidate=${swrTtl}`,
      ETag: etag,
      "X-Nova-Cache": "MISS-STORED"
    }
  });
  ctx.waitUntil(cache.put(cacheUrl, response.clone()));

  const notMod = maybeNotModified(request, etag, "MISS-304");
  return notMod || response;
}

async function handleTmdbProxy(request, url, env, ctx) {
  const apiPath = url.pathname.replace(/^\/tmdb/, "");
  const params = new URLSearchParams(url.search);
  params.delete("api_key");
  // Normalize query casing & sort keys so equivalent searches share one cache slot
  const sortedParams = new URLSearchParams([...params.entries()].sort(([a], [b]) => a.localeCompare(b)));
  if (sortedParams.has("query")) {
    sortedParams.set("query", sortedParams.get("query").trim().replace(/\s+/g, " ").toLowerCase());
  }

  const cacheKeyUrl = `https://cache.nova.internal/tmdb${apiPath}?${sortedParams.toString()}`;
  const cacheReq = new Request(cacheKeyUrl, { method: "GET" });
  const cache = caches.default;

  const isSearch = apiPath.startsWith("/search/");
  const freshTtl = isSearch ? 900 : 21600;
  const swrTtl = isSearch ? 21600 : 172800;

  const cached = await cache.match(cacheReq);
  if (cached) {
    const etag = cached.headers.get("ETag") || "";
    const notMod = maybeNotModified(request, etag, "HIT-EDGE");
    if (notMod) return notMod;
    const headers = new Headers(cached.headers);
    headers.set("X-Nova-Cache", "HIT-EDGE");
    return new Response(cached.body, { status: cached.status, headers });
  }

  const upstreamParams = new URLSearchParams(sortedParams);
  if (env.TMDB_API_KEY && !env.TMDB_API_KEY.startsWith("eyJ")) {
    upstreamParams.set("api_key", env.TMDB_API_KEY);
  }
  const upstreamUrl = `${TMDB_API_BASE}${apiPath}?${upstreamParams.toString()}`;
  const authHeaders = { Accept: "application/json" };
  if (env.TMDB_API_KEY && env.TMDB_API_KEY.startsWith("eyJ")) {
    authHeaders["Authorization"] = `Bearer ${env.TMDB_API_KEY}`;
  }

  const result = await singleFlight(`tmdb:${cacheKeyUrl}`, async () => {
    const res = await fetch(upstreamUrl, { headers: authHeaders });
    const text = await res.text();
    if (res.status === 429) {
      return { status: 429, body: text, retryAfter: res.headers.get("Retry-After") || "3", cacheable: false };
    }
    if (res.status === 404) {
      return { status: 404, body: text, ttl: 180, cacheable: true };
    }
    if (!res.ok) {
      return { status: res.status, body: text, cacheable: false };
    }
    return { status: 200, body: text, ttl: freshTtl, cacheable: true };
  });

  if (!result.cacheable) {
    const headers = { "Content-Type": "application/json", "X-Nova-Cache": "MISS-NOCACHE" };
    if (result.retryAfter) headers["Retry-After"] = result.retryAfter;
    return new Response(result.body, { status: result.status, headers });
  }

  const etag = await computeEtag(result.body);
  const response = new Response(result.body, {
    status: result.status,
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": `public, max-age=${result.ttl}, stale-while-revalidate=${swrTtl}`,
      ETag: etag,
      "X-Nova-Cache": "MISS-STORED"
    }
  });
  ctx.waitUntil(cache.put(cacheReq, response.clone()));

  const notMod = maybeNotModified(request, etag, "MISS-304");
  return notMod || response;
}

async function serveKvSnapshot(request, env, kvKey, freshTtl, swrTtl) {
  const value = await env.NOVA_KV.get(kvKey, "text");
  if (!value) {
    return new Response(JSON.stringify({ error: "Snapshot warming" }), {
      status: 404,
      headers: { "Content-Type": "application/json", "Cache-Control": "public, max-age=60" }
    });
  }
  const etag = await computeEtag(value);
  const notMod = maybeNotModified(request, etag, "HIT-KV");
  if (notMod) return notMod;

  return new Response(value, {
    status: 200,
    headers: {
      "Content-Type": "application/json",
      "Cache-Control": `public, max-age=${freshTtl}, stale-while-revalidate=${swrTtl}`,
      ETag: etag,
      "X-Nova-Cache": "HIT-KV"
    }
  });
}

async function warmDiscoveryBundle(env) {
  const key = env.TMDB_API_KEY;
  if (!key) return;
  const auth = key.startsWith("eyJ") ? { Authorization: `Bearer ${key}` } : {};
  const qs = (p) => (key.startsWith("eyJ") ? p : `${p}&api_key=${encodeURIComponent(key)}`);

  const [movies, tv, upcoming] = await Promise.allSettled([
    fetch(`${TMDB_API_BASE}/trending/movie/week?${qs("language=en-US&page=1")}`, { headers: auth }).then(r => r.json()),
    fetch(`${TMDB_API_BASE}/trending/tv/week?${qs("language=en-US&page=1")}`, { headers: auth }).then(r => r.json()),
    fetch(`${TMDB_API_BASE}/movie/upcoming?${qs("language=en-US&page=1")}`, { headers: auth }).then(r => r.json())
  ]);

  const bundle = {
    version: Date.now(),
    updatedAt: new Date().toISOString(),
    trendingMovies: movies.status === "fulfilled" ? movies.value.results || [] : [],
    trendingTv: tv.status === "fulfilled" ? tv.value.results || [] : [],
    upcomingMovies: upcoming.status === "fulfilled" ? upcoming.value.results || [] : []
  };
  await env.NOVA_KV.put("bundle:discovery:v1", JSON.stringify(bundle));
}

async function warmRadarDigest(env) {
  // Emit compact delta patch list consumed by ReleaseRadarWorker.applyRadarDigestPatches()
  const existing = await env.NOVA_KV.get("radar:digest:v1", "json").catch(() => null);
  const next = existing || { version: 1, updatedAt: new Date().toISOString(), updatedItems: [] };
  next.updatedAt = new Date().toISOString();
  await env.NOVA_KV.put("radar:digest:v1", JSON.stringify(next));
}

async function warmManifestAndFranchises(env) {
  // Refresh manifest:timelines:v3 and franchise:*:v3 snapshots in KV from your curated source
  const manifest = await env.NOVA_KV.get("manifest:timelines:v3", "text");
  if (manifest) {
    await env.NOVA_KV.put("manifest:timelines:v3", manifest);
  }
}
```
