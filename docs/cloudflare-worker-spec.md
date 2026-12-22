# Cloudflare Worker Spec — `nova-tmdb-proxy.thirdpartywavsite.workers.dev`

This document defines the low-load, edge-cached proxy & digest routes consumed by **Anime Tracker Nova** so user devices never spam TMDB or AniList directly.

## 1. Bindings & Secrets
- **Secret:** `TMDB_BEARER_TOKEN` (never embedded in Android APKs)
- **KV Namespace:** `NOVA_CACHE` (stores versioned manifests, franchise bundles, and radar digest)
- **Cron Trigger:** `0 */6 * * *` (runs once every 6 hours globally, regardless of how many devices use the app)

## 2. Public Edge Routes

### `GET /nova/timelines/manifest.json`
- **Source:** `NOVA_CACHE.get("timelines:manifest:v2")`
- **Headers:** `Cache-Control: public, max-age=86400, stale-while-revalidate=604800`, strong `ETag`
- **Conditional:** Returns `304 Not Modified` when `If-None-Match` matches `ETag`.
- **Payload shape:** `{ version, blueprints: [{ key, name, scope, version, logoUrl, accentHex, matchKeys, matchCollections, matchTitles, nodes[] }], aliases[] }`

### `GET /nova/franchise/{key}.json`
- **Source:** `NOVA_CACHE.get("franchise:{key}")`
- **Headers:** `Cache-Control: public, max-age=604800, stale-while-revalidate=1209600`, `ETag`
- **Includes:** Full ordered phases/sagas, `logoUrl` (transparent PNG/SVG from TMDB `/images` or AniList), `posterUrl`, `releaseDate`, `airingStatus`, `totalSeasons`, and per-season `seasonCounts`.

### `GET /nova/radar/digest.json?since={version}`
- **Source:** `NOVA_CACHE.get("radar:digest:latest")`
- **Headers:** `Cache-Control: public, max-age=21600, stale-while-revalidate=86400`, `ETag`
- **Purpose:** Lets every Android device check ALL popular franchises & saved titles in **1 HTTP request per 12h cycle**.
- **Payload shape:**
```json
{
  "version": 12,
  "generatedAt": 1766390000000,
  "titles": [
    {
      "source": "tmdb",
      "providerId": "84958",
      "mediaType": "series",
      "title": "Loki",
      "airingStatus": "finished",
      "isOngoing": false,
      "totalSeasons": 2,
      "totalEpisodes": 12,
      "seasonCounts": { "1": 6, "2": 6 },
      "nextAiringAt": null,
      "nextAiringEp": null,
      "posterUrl": "https://image.tmdb.org/t/p/w780/..."
    }
  ],
  "franchiseUpdates": [
    {
      "key": "mcu",
      "version": 3,
      "logoUrl": "https://image.tmdb.org/t/p/w500/...",
      "addedNodes": []
    }
  ]
}
```

### `GET /tmdb/{path}`
- Injects `Authorization: Bearer ${env.TMDB_BEARER_TOKEN}` server-side.
- Uses Cloudflare Cache API (`caches.default`) with TTL:
  - `/images` & `/collection/*`: **30 days**
  - Finished `/movie/*` & `/tv/*`: **7 days**
  - Airing `/tv/*` & `/search/*`: **12 hours**
- Passes through `Retry-After` on HTTP `429` without hammering origin.

### `POST /anilist/batch`
- Accepts `{ ids: number[] }`, serves cached entries from `NOVA_CACHE`, queries AniList GraphQL only for cache misses using aliased fields (`m0: Media(id: ...)`) to stay well under AniList's 90 req/min limit globally.
