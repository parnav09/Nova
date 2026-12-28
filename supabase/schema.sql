-- =============================================================================
-- Anime Tracker Nova — Shared Recap Backend Schema & Atomic RPCs (Idempotent)
-- Target: Supabase PostgreSQL (run once in Supabase SQL Editor)
--
-- Security & Privacy Guarantees:
-- - Stores ONLY public recap work metadata and episode recap page JSON.
-- - NEVER stores My Ep Memory, Manual notes, progress_log, USER_OVERRIDDEN
--   flags, or any GEMINI_API_KEY / BYOK credentials.
-- - Row Level Security (RLS) enabled on all 3 tables.
-- - Zero blind UPDATE or open DELETE policies for anon/authenticated clients.
-- - shared_recap_pages writes are strictly INSERT ... ON CONFLICT DO NOTHING.
-- - All SECURITY DEFINER RPCs pin search_path = public, pg_temp and revoke
--   PUBLIC execute rights.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Tables
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS public.recap_works (
    work_key          TEXT PRIMARY KEY,
    provider          TEXT NOT NULL,
    provider_work_id  TEXT NOT NULL,
    media_type        TEXT NOT NULL,
    canonical_title   TEXT NOT NULL,
    folder_slug       TEXT NOT NULL,
    metadata_json     JSONB NOT NULL DEFAULT '{}'::jsonb,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_recap_works_key
        CHECK (work_key ~ '^[a-z0-9_-]+:[a-zA-Z0-9_-]{1,64}$'),
    CONSTRAINT chk_recap_works_media
        CHECK (media_type IN ('anime', 'movies', 'series', 'kdrama', 'manga')),
    CONSTRAINT chk_recap_works_slug
        CHECK (folder_slug ~ '^[a-z0-9_-]{1,120}$'),
    CONSTRAINT chk_recap_works_meta_size
        CHECK (octet_length(metadata_json::text) <= 32768)
);

CREATE TABLE IF NOT EXISTS public.shared_recap_pages (
    id                    BIGSERIAL PRIMARY KEY,
    work_key              TEXT NOT NULL,
    unit_key              TEXT NOT NULL,
    stream_key            TEXT NOT NULL,
    page_unit_number      INT NOT NULL,
    episode_page_json     JSONB NOT NULL,
    recap_format_version  INT NOT NULL DEFAULT 3,
    content_hash          TEXT NOT NULL DEFAULT '',
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_shared_recap_page
        UNIQUE (work_key, unit_key, stream_key, page_unit_number),
    CONSTRAINT chk_shared_pages_work_key
        CHECK (work_key ~ '^[a-z0-9_-]+:[a-zA-Z0-9_-]{1,64}$'),
    CONSTRAINT chk_shared_pages_unit_key
        CHECK (unit_key ~ '^[a-z0-9_-]{1,64}$'),
    CONSTRAINT chk_shared_pages_stream_key
        CHECK (stream_key IN ('en', 'hing', 'en_sf', 'hing_sf')),
    CONSTRAINT chk_shared_pages_num
        CHECK (page_unit_number >= 0 AND page_unit_number <= 5000),
    CONSTRAINT chk_shared_pages_json_size
        CHECK (octet_length(episode_page_json::text) <= 131072)
);

CREATE INDEX IF NOT EXISTS idx_shared_recap_pages_lookup
    ON public.shared_recap_pages (work_key, unit_key, stream_key, page_unit_number);

CREATE INDEX IF NOT EXISTS idx_shared_recap_pages_created
    ON public.shared_recap_pages (created_at, id);

CREATE TABLE IF NOT EXISTS public.recap_generation_locks (
    work_key          TEXT NOT NULL,
    unit_key          TEXT NOT NULL,
    stream_key        TEXT NOT NULL,
    page_unit_number  INT NOT NULL,
    request_id        TEXT NOT NULL,
    owner_client_id   TEXT NOT NULL,
    status            TEXT NOT NULL DEFAULT 'running',
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    lease_expires_at  TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '95 seconds'),
    PRIMARY KEY (work_key, unit_key, stream_key, page_unit_number),
    CONSTRAINT chk_locks_work_key
        CHECK (work_key ~ '^[a-z0-9_-]+:[a-zA-Z0-9_-]{1,64}$'),
    CONSTRAINT chk_locks_unit_key
        CHECK (unit_key ~ '^[a-z0-9_-]{1,64}$'),
    CONSTRAINT chk_locks_stream_key
        CHECK (stream_key IN ('en', 'hing', 'en_sf', 'hing_sf')),
    CONSTRAINT chk_locks_page_num
        CHECK (page_unit_number >= 0 AND page_unit_number <= 5000),
    CONSTRAINT chk_locks_status
        CHECK (status IN ('queued', 'running', 'done', 'failed'))
);

CREATE INDEX IF NOT EXISTS idx_recap_locks_fifo
    ON public.recap_generation_locks (status, created_at);

CREATE INDEX IF NOT EXISTS idx_recap_locks_expiry
    ON public.recap_generation_locks (lease_expires_at)
    WHERE status IN ('queued', 'running');

-- -----------------------------------------------------------------------------
-- 2. Row Level Security (strict read-only public tables + RPC-only mutations)
-- -----------------------------------------------------------------------------

ALTER TABLE public.recap_works ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.shared_recap_pages ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.recap_generation_locks ENABLE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS "Public read recap_works" ON public.recap_works;
CREATE POLICY "Public read recap_works"
    ON public.recap_works
    FOR SELECT
    TO anon, authenticated
    USING (true);

DROP POLICY IF EXISTS "Public read shared_recap_pages" ON public.shared_recap_pages;
CREATE POLICY "Public read shared_recap_pages"
    ON public.shared_recap_pages
    FOR SELECT
    TO anon, authenticated
    USING (true);

-- Explicit schema & table-level privilege tightening (no direct client INSERT/UPDATE/DELETE)
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON public.recap_works FROM anon, authenticated;
REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON public.shared_recap_pages FROM anon, authenticated;
REVOKE ALL ON public.recap_generation_locks FROM anon, authenticated;

GRANT USAGE ON SCHEMA public TO anon, authenticated, service_role;
GRANT SELECT ON TABLE public.recap_works, public.shared_recap_pages TO anon, authenticated;
GRANT SELECT ON TABLE public.recap_works, public.shared_recap_pages TO service_role;

-- -----------------------------------------------------------------------------
-- 3. Atomic RPC: claim_recap_pages
--    Cleans expired leases, returns per-episode status in one transaction:
--      - cached (with episode_page_json, recap_format_version, content_hash)
--      - locked_by_other (with lease_expires_at & status)
--      - claimed_by_you (first-come lock acquired for p_lease_seconds)
-- -----------------------------------------------------------------------------

CREATE OR REPLACE FUNCTION public.claim_recap_pages(
    p_work_key        TEXT,
    p_unit_key        TEXT,
    p_stream_key      TEXT,
    p_page_numbers    INT[],
    p_owner_client_id TEXT,
    p_request_id      TEXT,
    p_lease_seconds   INT DEFAULT 95
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_now      TIMESTAMPTZ := now();
    v_lease    INT := LEAST(GREATEST(COALESCE(p_lease_seconds, 95), 30), 180);
    v_expires  TIMESTAMPTZ := v_now + make_interval(secs => v_lease);
    v_page     INT;
    v_cached   RECORD;
    v_lock     RECORD;
    v_results  JSONB := '[]'::jsonb;
BEGIN
    -- Strict input validation
    IF p_work_key IS NULL OR p_work_key !~ '^[a-z0-9_-]+:[a-zA-Z0-9_-]{1,64}$' THEN
        RAISE EXCEPTION 'Invalid work_key';
    END IF;
    IF p_unit_key IS NULL OR p_unit_key !~ '^[a-z0-9_-]{1,64}$' THEN
        RAISE EXCEPTION 'Invalid unit_key';
    END IF;
    IF p_stream_key IS NULL OR p_stream_key NOT IN ('en', 'hing', 'en_sf', 'hing_sf') THEN
        RAISE EXCEPTION 'Invalid stream_key';
    END IF;
    IF p_owner_client_id IS NULL OR length(trim(p_owner_client_id)) < 8 OR length(p_owner_client_id) > 128 THEN
        RAISE EXCEPTION 'Invalid owner_client_id';
    END IF;
    IF p_request_id IS NULL OR length(trim(p_request_id)) < 8 OR length(p_request_id) > 128 THEN
        RAISE EXCEPTION 'Invalid request_id';
    END IF;
    IF p_page_numbers IS NULL OR array_length(p_page_numbers, 1) IS NULL THEN
        RETURN '[]'::jsonb;
    END IF;
    IF array_length(p_page_numbers, 1) > 25 THEN
        RAISE EXCEPTION 'Too many page_numbers requested (max 25 per claim)';
    END IF;

    -- Clean up expired running/queued locks for this exact composite target
    DELETE FROM public.recap_generation_locks
    WHERE work_key = p_work_key
      AND unit_key = p_unit_key
      AND stream_key = p_stream_key
      AND page_unit_number = ANY(p_page_numbers)
      AND status IN ('queued', 'running', 'failed')
      AND lease_expires_at <= v_now;

    FOR v_page IN
        SELECT DISTINCT pn FROM unnest(p_page_numbers) AS pn ORDER BY pn ASC
    LOOP
        IF v_page < 0 OR v_page > 5000 THEN
            RAISE EXCEPTION 'Invalid page_unit_number: %', v_page;
        END IF;

        -- 1. Check shared_recap_pages first (instant cache hit)
        SELECT sp.episode_page_json, sp.recap_format_version, sp.content_hash
        INTO v_cached
        FROM public.shared_recap_pages sp
        WHERE sp.work_key = p_work_key
          AND sp.unit_key = p_unit_key
          AND sp.stream_key = p_stream_key
          AND sp.page_unit_number = v_page;

        IF FOUND THEN
            v_results := v_results || jsonb_build_array(
                jsonb_build_object(
                    'page_unit_number', v_page,
                    'status', 'cached',
                    'recap_format_version', v_cached.recap_format_version,
                    'content_hash', v_cached.content_hash,
                    'episode_page_json', v_cached.episode_page_json
                )
            );
            CONTINUE;
        END IF;

        -- 2. Attempt atomic first-come lock insert
        INSERT INTO public.recap_generation_locks (
            work_key, unit_key, stream_key, page_unit_number,
            request_id, owner_client_id, status, created_at, lease_expires_at
        )
        VALUES (
            p_work_key, p_unit_key, p_stream_key, v_page,
            p_request_id, p_owner_client_id, 'running', v_now, v_expires
        )
        ON CONFLICT (work_key, unit_key, stream_key, page_unit_number) DO NOTHING;

        IF FOUND THEN
            v_results := v_results || jsonb_build_array(
                jsonb_build_object(
                    'page_unit_number', v_page,
                    'status', 'claimed_by_you',
                    'lease_expires_at', v_expires
                )
            );
            CONTINUE;
        END IF;

        -- 3. Inspect existing lock holder
        SELECT gl.owner_client_id, gl.request_id, gl.status, gl.lease_expires_at
        INTO v_lock
        FROM public.recap_generation_locks gl
        WHERE gl.work_key = p_work_key
          AND gl.unit_key = p_unit_key
          AND gl.stream_key = p_stream_key
          AND gl.page_unit_number = v_page
        FOR UPDATE;

        IF v_lock.status IN ('queued', 'running', 'failed') AND v_lock.lease_expires_at <= v_now THEN
            -- Lease expired right during race: take over cleanly
            UPDATE public.recap_generation_locks
            SET owner_client_id = p_owner_client_id,
                request_id = p_request_id,
                status = 'running',
                created_at = v_now,
                lease_expires_at = v_expires
            WHERE work_key = p_work_key
              AND unit_key = p_unit_key
              AND stream_key = p_stream_key
              AND page_unit_number = v_page;

            v_results := v_results || jsonb_build_array(
                jsonb_build_object(
                    'page_unit_number', v_page,
                    'status', 'claimed_by_you',
                    'lease_expires_at', v_expires
                )
            );
        ELSIF v_lock.owner_client_id = p_owner_client_id THEN
            -- Same client refreshing its own active claim
            UPDATE public.recap_generation_locks
            SET request_id = p_request_id,
                status = 'running',
                lease_expires_at = v_expires
            WHERE work_key = p_work_key
              AND unit_key = p_unit_key
              AND stream_key = p_stream_key
              AND page_unit_number = v_page
              AND owner_client_id = p_owner_client_id;

            v_results := v_results || jsonb_build_array(
                jsonb_build_object(
                    'page_unit_number', v_page,
                    'status', 'claimed_by_you',
                    'lease_expires_at', v_expires
                )
            );
        ELSE
            v_results := v_results || jsonb_build_array(
                jsonb_build_object(
                    'page_unit_number', v_page,
                    'status', 'locked_by_other',
                    'lock_status', v_lock.status,
                    'lease_expires_at', v_lock.lease_expires_at
                )
            );
        END IF;
    END LOOP;

    RETURN v_results;
END;
$$;

REVOKE ALL ON FUNCTION public.claim_recap_pages(TEXT, TEXT, TEXT, INT[], TEXT, TEXT, INT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.claim_recap_pages(TEXT, TEXT, TEXT, INT[], TEXT, TEXT, INT) TO anon, authenticated;

-- -----------------------------------------------------------------------------
-- 4. Atomic RPC: commit_shared_recap_pages
--    - Upserts public work metadata in recap_works.
--    - Inserts missing pages into shared_recap_pages (ON CONFLICT DO NOTHING).
--    - Marks locks 'done' ONLY for matching owner_client_id (+ request_id).
--    - Optionally renews lease on remaining pages owned by this exact client.
-- -----------------------------------------------------------------------------

CREATE OR REPLACE FUNCTION public.commit_shared_recap_pages(
    p_work_key        TEXT,
    p_unit_key        TEXT,
    p_stream_key      TEXT,
    p_pages_json      JSONB,
    p_owner_client_id TEXT,
    p_metadata_json   JSONB DEFAULT '{}'::jsonb,
    p_request_id      TEXT DEFAULT NULL,
    p_renew_pages     INT[] DEFAULT NULL,
    p_lease_seconds   INT DEFAULT 95
)
RETURNS JSONB
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_now          TIMESTAMPTZ := now();
    v_lease        INT := LEAST(GREATEST(COALESCE(p_lease_seconds, 95), 30), 180);
    v_expires      TIMESTAMPTZ := v_now + make_interval(secs => v_lease);
    v_provider     TEXT;
    v_provider_id  TEXT;
    v_media_type   TEXT;
    v_title        TEXT;
    v_slug         TEXT;
    v_elem         JSONB;
    v_page_num     INT;
    v_page_body    JSONB;
    v_fmt_ver      INT;
    v_hash         TEXT;
    v_inserted     INT := 0;
    v_skipped      INT := 0;
    v_row_count    INT := 0;
BEGIN
    -- Strict input validation
    IF p_work_key IS NULL OR p_work_key !~ '^[a-z0-9_-]+:[a-zA-Z0-9_-]{1,64}$' THEN
        RAISE EXCEPTION 'Invalid work_key';
    END IF;
    IF p_unit_key IS NULL OR p_unit_key !~ '^[a-z0-9_-]{1,64}$' THEN
        RAISE EXCEPTION 'Invalid unit_key';
    END IF;
    IF p_stream_key IS NULL OR p_stream_key NOT IN ('en', 'hing', 'en_sf', 'hing_sf') THEN
        RAISE EXCEPTION 'Invalid stream_key';
    END IF;
    IF p_owner_client_id IS NULL OR length(trim(p_owner_client_id)) < 8 OR length(p_owner_client_id) > 128 THEN
        RAISE EXCEPTION 'Invalid owner_client_id';
    END IF;
    IF p_pages_json IS NULL OR jsonb_typeof(p_pages_json) <> 'array' THEN
        RAISE EXCEPTION 'pages_json must be a JSON array';
    END IF;
    IF jsonb_array_length(p_pages_json) > 25 THEN
        RAISE EXCEPTION 'Too many pages in commit (max 25)';
    END IF;
    IF octet_length(p_pages_json::text) > 524288 THEN
        RAISE EXCEPTION 'pages_json exceeds 512KB limit';
    END IF;
    IF p_metadata_json IS NOT NULL AND octet_length(p_metadata_json::text) > 32768 THEN
        RAISE EXCEPTION 'metadata_json exceeds 32KB limit';
    END IF;

    -- Derive & validate public work metadata
    v_provider := lower(COALESCE(NULLIF(trim(p_metadata_json->>'provider'), ''), split_part(p_work_key, ':', 1)));
    v_provider_id := COALESCE(NULLIF(trim(p_metadata_json->>'provider_work_id'), ''), split_part(p_work_key, ':', 2));
    v_media_type := lower(COALESCE(NULLIF(trim(p_metadata_json->>'media_type'), ''), 'anime'));
    IF v_media_type NOT IN ('anime', 'movies', 'series', 'kdrama', 'manga') THEN
        v_media_type := 'anime';
    END IF;
    v_title := left(COALESCE(NULLIF(trim(p_metadata_json->>'canonical_title'), ''), p_work_key), 240);
    v_slug := lower(COALESCE(NULLIF(trim(p_metadata_json->>'folder_slug'), ''), regexp_replace(p_work_key, '[^a-zA-Z0-9_-]', '-', 'g')));
    v_slug := regexp_replace(v_slug, '[^a-z0-9_-]', '-', 'g');
    v_slug := left(NULLIF(v_slug, ''), 120);
    IF v_slug IS NULL THEN
        v_slug := 'work-' || md5(p_work_key);
    END IF;

    INSERT INTO public.recap_works (
        work_key, provider, provider_work_id, media_type,
        canonical_title, folder_slug, metadata_json, updated_at
    )
    VALUES (
        p_work_key, v_provider, v_provider_id, v_media_type,
        v_title, v_slug, COALESCE(p_metadata_json, '{}'::jsonb), v_now
    )
    ON CONFLICT (work_key) DO UPDATE SET
        canonical_title = EXCLUDED.canonical_title,
        media_type = EXCLUDED.media_type,
        metadata_json = recap_works.metadata_json || EXCLUDED.metadata_json,
        updated_at = v_now;

    -- Strictly insert-only commit per page (ON CONFLICT DO NOTHING)
    FOR v_elem IN SELECT * FROM jsonb_array_elements(p_pages_json)
    LOOP
        v_page_num := (v_elem->>'page_unit_number')::INT;
        IF v_page_num IS NULL OR v_page_num < 0 OR v_page_num > 5000 THEN
            RAISE EXCEPTION 'Invalid page_unit_number in pages_json';
        END IF;

        v_page_body := COALESCE(v_elem->'episode_page_json', '{}'::jsonb);
        v_fmt_ver := GREATEST(COALESCE((v_elem->>'recap_format_version')::INT, 3), 1);
        v_hash := left(COALESCE(NULLIF(trim(v_elem->>'content_hash'), ''), md5(v_page_body::text)), 128);

        INSERT INTO public.shared_recap_pages (
            work_key, unit_key, stream_key, page_unit_number,
            episode_page_json, recap_format_version, content_hash, created_at
        )
        VALUES (
            p_work_key, p_unit_key, p_stream_key, v_page_num,
            v_page_body, v_fmt_ver, v_hash, v_now
        )
        ON CONFLICT (work_key, unit_key, stream_key, page_unit_number) DO NOTHING;

        GET DIAGNOSTICS v_row_count = ROW_COUNT;
        IF v_row_count > 0 THEN
            v_inserted := v_inserted + 1;
        ELSE
            v_skipped := v_skipped + 1;
        END IF;

        -- Strictly scoped lock completion (expired/delayed former owner cannot alter a newer peer's lock)
        UPDATE public.recap_generation_locks
        SET status = 'done',
            lease_expires_at = v_now
        WHERE work_key = p_work_key
          AND unit_key = p_unit_key
          AND stream_key = p_stream_key
          AND page_unit_number = v_page_num
          AND owner_client_id = p_owner_client_id
          AND (p_request_id IS NULL OR request_id = p_request_id);
    END LOOP;

    -- Optional lease renewal for remaining claimed pages of the same owner + request
    IF p_renew_pages IS NOT NULL AND array_length(p_renew_pages, 1) IS NOT NULL THEN
        UPDATE public.recap_generation_locks
        SET lease_expires_at = v_expires
        WHERE work_key = p_work_key
          AND unit_key = p_unit_key
          AND stream_key = p_stream_key
          AND page_unit_number = ANY(p_renew_pages)
          AND owner_client_id = p_owner_client_id
          AND (p_request_id IS NULL OR request_id = p_request_id)
          AND status = 'running';
    END IF;

    RETURN jsonb_build_object(
        'inserted', v_inserted,
        'skipped_existing', v_skipped
    );
END;
$$;

REVOKE ALL ON FUNCTION public.commit_shared_recap_pages(TEXT, TEXT, TEXT, JSONB, TEXT, JSONB, TEXT, INT[], INT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.commit_shared_recap_pages(TEXT, TEXT, TEXT, JSONB, TEXT, JSONB, TEXT, INT[], INT) TO anon, authenticated;

-- -----------------------------------------------------------------------------
-- 5. Atomic RPC: release_recap_locks
--    Releases active locks immediately on cancel/offline/DAILY_QUOTA/auth error.
--    Enforces strict owner_client_id (+ optional request_id) ownership check so
--    a delayed former owner can never wipe out a newer peer's lock.
-- -----------------------------------------------------------------------------

CREATE OR REPLACE FUNCTION public.release_recap_locks(
    p_work_key        TEXT,
    p_unit_key        TEXT,
    p_stream_key      TEXT,
    p_page_numbers    INT[],
    p_owner_client_id TEXT,
    p_request_id      TEXT DEFAULT NULL
)
RETURNS INT
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path = public, pg_temp
AS $$
DECLARE
    v_deleted INT := 0;
BEGIN
    IF p_work_key IS NULL OR p_work_key !~ '^[a-z0-9_-]+:[a-zA-Z0-9_-]{1,64}$' THEN
        RETURN 0;
    END IF;
    IF p_unit_key IS NULL OR p_unit_key !~ '^[a-z0-9_-]{1,64}$' THEN
        RETURN 0;
    END IF;
    IF p_stream_key IS NULL OR p_stream_key NOT IN ('en', 'hing', 'en_sf', 'hing_sf') THEN
        RETURN 0;
    END IF;
    IF p_owner_client_id IS NULL OR length(trim(p_owner_client_id)) < 8 THEN
        RETURN 0;
    END IF;
    IF p_page_numbers IS NULL OR array_length(p_page_numbers, 1) IS NULL THEN
        RETURN 0;
    END IF;

    DELETE FROM public.recap_generation_locks
    WHERE work_key = p_work_key
      AND unit_key = p_unit_key
      AND stream_key = p_stream_key
      AND page_unit_number = ANY(p_page_numbers)
      AND owner_client_id = p_owner_client_id
      AND (p_request_id IS NULL OR request_id = p_request_id)
      AND status IN ('queued', 'running', 'failed');

    GET DIAGNOSTICS v_deleted = ROW_COUNT;
    RETURN v_deleted;
END;
$$;

REVOKE ALL ON FUNCTION public.release_recap_locks(TEXT, TEXT, TEXT, INT[], TEXT, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION public.release_recap_locks(TEXT, TEXT, TEXT, INT[], TEXT, TEXT) TO anon, authenticated;
