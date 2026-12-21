/**
 * Ligh awtweight Cloudflare Worker Proxy for TMDB API & Images.
 *
 * Allows apps on networks where api.themoviedb.org / image.tmdb.org are ISP-blocked
 * (e.g., Jio, Airtel) to access TMDB reliably without requiring a VPN or Private DNS.
 *
 * Supported routes:
 *   GET /health         -> Quick JSON health check
 *   GET /3/...          -> Proxies to https://api.themoviedb.org/3/...   (cached 5-10 min)
 *   GET /t/p/...        -> Proxies to https://image.tmdb.org/t/p/...     (cached 30 days)
 *
 * Optional Worker Environment Secret:
 *   TMDB_API_KEY        -> If set in Cloudflare Worker Variables/Secrets, automatically
 *                          injects api_key (v3) or Authorization Bearer (v4) when the
 *                          client request omits credentials.
 *
 * App Secrets / .env configuration after deploying:
 *   TMDB_BASE_URL=https://<your-worker>.workers.dev/3
 *   TMDB_IMAGE_BASE_URL=https://<your-worker>.workers.dev/t/p
 */

const TMDB_API_ORIGIN = "https://api.themoviedb.org";
const TMDB_IMAGE_ORIGIN = "https://image.tmdb.org";

const API_CACHE_SECONDS = 300;        // 5 min browser/app cache, 10 min edge cache
const API_EDGE_CACHE_SECONDS = 600;
const IMAGE_CACHE_SECONDS = 2592000;  // 30 days immutable poster/backdrop cache

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, HEAD, OPTIONS",
  "Access-Control-Allow-Headers": "Authorization, Accept, Content-Type",
  "Access-Control-Max-Age": "86400",
};

function withCors(headers = new Headers()) {
  const out = new Headers(headers);
  for (const [k, v] of Object.entries(CORS_HEADERS)) {
    out.set(k, v);
  }
  return out;
}

function isBearerToken(value) {
  return typeof value === "string" && (value.startsWith("eyJ") || (value.split(".").length === 3 && value.length > 60));
}

export default {
  async fetch(request, env, ctx) {
    // Handle CORS preflight cleanly
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    // Read-only proxy: reject mutating verbs
    if (request.method !== "GET" && request.method !== "HEAD") {
      return new Response(JSON.stringify({ error: "Method not allowed" }), {
        status: 405,
        headers: withCors({ "Content-Type": "application/json" }),
      });
    }

    const incomingUrl = new URL(request.url);
    const pathname = incomingUrl.pathname;

    // Simple health endpoint to verify Worker deployment
    if (pathname === "/" || pathname === "/health") {
      return new Response(
        JSON.stringify({ ok: true, service: "tmdb-proxy", routes: ["/3/*", "/t/p/*"] }),
        {
          status: 200,
          headers: withCors({
            "Content-Type": "application/json",
            "Cache-Control": "no-store",
          }),
        }
      );
    }

    let upstreamUrl;
    let isImage = false;

    if (pathname.startsWith("/3/")) {
      // Guard against accidental double /3/3/ prefix
      const cleanPath = pathname.replace(/^\/3\/3\//, "/3/");
      upstreamUrl = new URL(cleanPath + incomingUrl.search, TMDB_API_ORIGIN);
    } else if (pathname.startsWith("/t/p/")) {
      isImage = true;
      upstreamUrl = new URL(pathname + incomingUrl.search, TMDB_IMAGE_ORIGIN);
    } else {
      return new Response(JSON.stringify({ error: "Route not allowed. Use /3/* or /t/p/*" }), {
        status: 404,
        headers: withCors({ "Content-Type": "application/json" }),
      });
    }

    // Check Cloudflare Edge Cache first (fast path)
    const cache = caches.default;
    const cacheKey = new Request(upstreamUrl.toString(), {
      method: "GET",
      headers: isImage ? {} : { Accept: "application/json" },
    });

    if (request.method === "GET") {
      const cached = await cache.match(cacheKey);
      if (cached) {
        const hitHeaders = withCors(cached.headers);
        hitHeaders.set("X-Proxy-Cache", "HIT");
        return new Response(cached.body, {
          status: cached.status,
          statusText: cached.statusText,
          headers: hitHeaders,
        });
      }
    }

    // Forward minimal safe headers upstream
    const upstreamHeaders = new Headers();
    if (isImage) {
      upstreamHeaders.set("Accept", request.headers.get("Accept") || "image/*");
    } else {
      upstreamHeaders.set("Accept", "application/json");
      const authHeader = request.headers.get("Authorization");
      if (authHeader) {
        upstreamHeaders.set("Authorization", authHeader);
      } else if (!upstreamUrl.searchParams.has("api_key") && env?.TMDB_API_KEY) {
        // Optional server-side key fallback when client omits credentials
        const key = String(env.TMDB_API_KEY).trim();
        if (isBearerToken(key)) {
          upstreamHeaders.set("Authorization", `Bearer ${key}`);
        } else if (key.length >= 16) {
          upstreamUrl.searchParams.set("api_key", key);
        }
      }
    }

    try {
      const upstreamRes = await fetch(upstreamUrl.toString(), {
        method: request.method,
        headers: upstreamHeaders,
        cf: {
          cacheEverything: true,
          cacheTtl: isImage ? IMAGE_CACHE_SECONDS : API_EDGE_CACHE_SECONDS,
        },
      });

      const responseHeaders = withCors(upstreamRes.headers);
      responseHeaders.set("X-Proxy-Cache", "MISS");
      responseHeaders.delete("Set-Cookie");

      if (upstreamRes.ok) {
        responseHeaders.set(
          "Cache-Control",
          isImage
            ? `public, max-age=${IMAGE_CACHE_SECONDS}, immutable`
            : `public, max-age=${API_CACHE_SECONDS}, s-maxage=${API_EDGE_CACHE_SECONDS}`
        );
      } else {
        // Do not cache 4xx/5xx error responses
        responseHeaders.set("Cache-Control", "no-store");
      }

      const clientResponse = new Response(upstreamRes.body, {
        status: upstreamRes.status,
        statusText: upstreamRes.statusText,
        headers: responseHeaders,
      });

      if (request.method === "GET" && upstreamRes.ok) {
        ctx.waitUntil(cache.put(cacheKey, clientResponse.clone()));
      }

      return clientResponse;
    } catch (err) {
      return new Response(
        JSON.stringify({ error: "Upstream TMDB request failed", detail: String(err?.message || err) }),
        {
          status: 502,
          headers: withCors({ "Content-Type": "application/json", "Cache-Control": "no-store" }),
        }
      );
    }
  },
};
