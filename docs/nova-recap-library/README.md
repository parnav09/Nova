# Setup Guide — `parnav09/nova-recap-library` Backup Mirror

This folder stages the automated backup archive workflow **outside** `.github/workflows/` of `parnav09/AnimeTrackerNova` so it never runs inside the main Android app repo or triggers APK builds.

## 1. Copy Workflow File
Copy:
- From: `docs/nova-recap-library/backup-recaps.yml` (in `parnav09/AnimeTrackerNova`)
- To: `.github/workflows/backup-recaps.yml` (in **`parnav09/nova-recap-library`**)

## 2. Configure Secrets in `parnav09/nova-recap-library`
Open **GitHub → `parnav09/nova-recap-library` → Settings → Secrets and variables → Actions**, and add:
- `SUPABASE_URL` — your Supabase project URL (`https://<project-ref>.supabase.co`)
- `SUPABASE_SERVICE_ROLE_KEY` — Supabase **service_role** key (server-side only; **never** add this to the Android app, `.env`, or `AnimeTrackerNova` APK builds)

No personal access token (PAT) is needed: the workflow uses the built-in `GITHUB_TOKEN` of `parnav09/nova-recap-library` with `permissions: contents: write`.

## 3. Archive Folder Layout
The workflow paginates all rows from `recap_works` and `shared_recap_pages` (safe past PostgREST's 1,000-row limit) and emits deterministic sorted JSON only when content actually changes:

```text
recaps/<media>/<slug>/metadata.json
recaps/<media>/<slug>/<unit_key>/<stream_key>.json
```
- `<media>`: `anime`, `movies`, `series`, `kdrama`, `manga`
- `<slug>`: deterministic ID-based slug derived from `work_key` (`{provider}:{provider_work_id}`)
- `<stream_key>`: strictly isolated `en`, `hing`, `en_sf`, `hing_sf`

Only public recap text and metadata are archived. `My Ep Memory`, `Manual` notes, `progress_log`, `USER_OVERRIDDEN` flags, and `GEMINI_API_KEY` are never stored in Supabase or this repository.
