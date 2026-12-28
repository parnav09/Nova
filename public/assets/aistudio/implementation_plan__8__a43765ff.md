# Backend Metadata Integrity, Release Eligibility & Calm Reading Space

Fix phantom upcoming counts (`S2 · 0/3`), cross-media airing-eligibility gaps, duplicate episode stills, stalled `0 / 3` artwork restores, duplicated offline AI errors, and cramped reading space across Anime, TV Series, K-Drama, Movies, Manga, Manhwa, and Manhua — while keeping the 3-Layer vault model, `V4` zero-image backups, `ApiConfigProvider` self-healing, `System Health Inbox`, and the `EPISODE 6` glassmorphic journal identity intact.

---

## User Review & Critical Decisions

> [!IMPORTANT]
> **Confirmed Decision (Phase 1)** — Season Switcher handling for announced/unreleased units is locked to **Option 1: Muted Read-Only "UPCOMING" Section**. All other product defaults below are recommended to maximize calm reading space and prevent misleading placeholders.

- **Confirmed — Season Switcher Unreleased Units (Option 1)**:
  - **Active section (top)**: Displays only released or airing units with at least 1 verified aired episode/chapter (e.g., `S1 · Cour 1 of 3 · 4/10` or `4 / 10 Aired`). Compact switcher pill keeps reading space uncluttered.
  - **Muted "UPCOMING" section (bottom, hidden when empty)**: Separated by a hairline divider. Displays `plannedReleaseLabel` and structural count metadata (e.g., `Cour 2 of 3 · TBA`, `Cour 3 of 3 · TBA`, `S2 · Announced · TBA`) — **never** fake `0/3` or `0/X` episode counters for unknown/TBA counts.
  - **Read-only behavior**: No navigation to empty recap pages, no `+1`, no Recap button, and no queued recap jobs. Tapping a muted row shows only a subtle 1-line hint (`"Not aired yet — unlocks automatically when Ep 1 releases"`).
  - **Automatic promotion**: Once sync confirms `air_date <= today` (UTC-safe) and verified aired count is `>= 1`, the unit promotes smoothly into the active section without disturbing saved pages or `My Ep Memory` on earlier units.
  - **Cross-media parity**: Applies consistently across all 7 media types. Upcoming movies remain blocked from `1/1` tracking and full breakdowns, with an optional spoiler-free **Pre-Watch Franchise Briefing** sourced exclusively from already-released earlier films in the same franchise group.
- **Recommended Default — Notification Placement & Reading Canvas**:
  - Replace stacked inline multi-line error boxes and persistent artwork banners inside the journal with **at most one** thin single-line dismissible pill (`~32–34.dp`, priority order: `Error/Paused > Active Recap > Artwork Restore`).
  - **Unambiguous `System Health Inbox` Access**: Add a slim Inbox icon with a subtle status dot in the Recap toolbar **and** a prominent 1-tap `Open System Health Inbox` row at the top of the existing Tune popover (showing live paused/error badge) so removing inline error boxes never hides recovery controls.
  - Full diagnostic messages, retry details, and model fallback history live exclusively inside `System Health Inbox`. Artwork restore stays completely silent on the journal canvas when offline or stalled.
- **Recommended Default — Missing Episode Still Fallback**:
  - Remove fallback to the series hero backdrop for episode gallery tiles and episode banners. When an episode lacks its own unique provider still, render a **bespoke obsidian editorial numeral tile** (`EP 03` + episode hook/title on a layered dark-glass gradient) so every tile looks distinct and intentional.

> [!NOTE]
> **Schema & `V4` Backup Parity (`v7 → v8`)**: Existing `v6 → v7` tables remain untouched and `MIGRATION_7_8` is registered alongside `MIGRATION_6_7` in `NovaDatabase`. `SeasonUnitEntity` reuses its existing `part_number` (`partNumber`) column and adds nullable columns: `cour_number` (`courNumber`), `episode_count_status`, `announced_total_cours`, `planned_release_label`, `verified_aired_count`, `scheduled_upcoming_count`, and `release_eligibility_state`. `V4` zero-image backup exports persist these optional fields in `seasonUnits` JSON; restoring older V1–V4 backups without them defaults cleanly to `null` / inferred state and queues safe background metadata re-sync without blocking offline reading.

---

## 1. Overview & Core Concept

- **What It Does**: Eliminates phantom upcoming seasons and misleading `0/3` counters observed on live titles like **PSYREN** (airing S1 with 10 aired episodes, broadcast breaks, a Nov 23 cast special, and an un-aired S2), prevents AI recaps and progress increments on unreleased content across every media format, fixes offline retry duplication and stalled artwork queues, and reclaims **80%+** of the screen height for distraction-free reading.
- **Who It Serves**: Collectors and active viewers/readers tracking ongoing simulcasts, split-cour anime, seasonal dramas, upcoming theatrical sequels, and serialized manga/manhwa/manhua who want accurate progress counters and a calm, museum-grade journal.
- **Key Value**: Every episode number, still image, status line, and season badge reflects verified release reality. Offline and error states degrade quietly with one clear sentence instead of flooding the reading screen with stacked diagnostic boxes.

---

## 2. User Experience & Visual Design

### Key User Flows

1. **Opening an Airing Series (`PSYREN`)**:
   - The top header displays `AI RECAP · COVER` on the cover spread and updates live (`AI RECAP · EP 01`, `AI RECAP · EP 02`, …) as the user swipes — always matching the visible page rather than global watched progress.
   - The control row fuses the compact `S1 ▾` selector and `Jump` button onto a single slim strip, reclaiming vertical height so **80%+** of the viewport belongs to the glassmorphic episode page.
2. **Inspecting the Season Switcher**:
   - Top active section shows released/airing units only (`S1 · 4 / 10 Aired`).
   - Hairline divider reveals the muted, read-only `UPCOMING` section (`S2 · Announced · TBA` or `Cour 2 of 3 · TBA`). Tapping an upcoming row displays a 1-line hint without creating an empty page or queuing work.
3. **Browsing Episode Gallery & Unaired Artwork**:
   - Episodes with verified unique provider stills display crisp high-resolution thumbnails.
   - Episodes without a unique still yet show a distinctive obsidian editorial numeral tile (`EP 03` with short episode hook/title over a subtle dark-glass vignette) instead of repeating the show's lightning/crack hero backdrop.
4. **Offline or Paused Recap Attempt**:
   - When the device has no internet connection, recap generation pauses immediately with **one** clean sentence (`"No internet connection. Auto-resumes when back online."`).
   - On the journal screen, at most one thin dismissible status pill appears at the top (`~32–34.dp`), and a small dot lights up on the top-bar Inbox/Tune icon. Opening `System Health Inbox` reveals full controls (`Continue` / `Dismiss`) and grouped artwork restore status.
5. **Polished `IN PLAY RIGHT NOW` & Legacy Batch Recaps**:
   - The horizontal cast strip keeps the gold `+N` overflow chip completely unclipped inside the viewport with clean right-edge breathing room and subtle fade.
   - Inline entity highlights inside beat text shift to restrained matte obsidian pills with crisp muted borders and legible foreground text — removing clashing pink, teal, and bright grey blocks.
   - Legacy multi-episode batch recaps (`EPISODE 1–3`) keep their `Out of sync` note quiet and unobtrusive, offering the manual **Upgrade to 1-Ep Pages** action when back online.

### Visual Identity & Theme

- **Aesthetic Direction**: Dark-luxury glassmorphic editorial journal — spacious, hushed, collector-grade, preserving the signature `EPISODE 6` card rhythm (header + prior context bridge + `10-SECOND PULSE` + beat/twist reveal + `IN PLAY RIGHT NOW` strip + `NEXT-UP HOOK`).
- **Color Palette & Mood**: Deep obsidian canvas and layered translucent glass surfaces from the existing Material 3 theme tokens, subtle champagne-gold accents strictly reserved for active anchors and the `+N` cast chip, hairline neutral dividers, and cohesive matte charcoal entity pills (no hardcoded hex values in UI composables).
- **Typography & Hierarchy**: Display serif/geometric numerals for `EP 03` editorial tiles and page titles, crisp tracked uppercase micro-labels for section headers (`UPCOMING`, `10-SECOND PULSE`), and generous line height for beat prose so long reading sessions stay effortless.
- **Density & Touch Targets**: At least `80%` vertical reading canvas on handheld screens; slim fused toolbar controls with preserved `48.dp` minimum accessible touch targets on every icon, switcher pill, dismiss control, and overflow chip.
- **Motion & Feedback**: Smooth page-linked header transitions, quiet animated pulse only when an active recap or live online artwork worker is genuinely progressing, and calm static states when paused or offline.

---

## 3. Key Product Decisions & Trade-Offs

- **Separate Structural Counts from Episode/Chapter Totals**
  - *Chosen Approach*: Add explicit nullable fields for `episodeCountStatus` (`CONFIRMED`, `AIRING_ONGOING`, `ESTIMATED`, `TBA_UNKNOWN`), `announcedTotalCours`, `plannedReleaseLabel`, `verifiedAiredCount`, `scheduledUpcomingCount`, and `releaseEligibilityState`. Parse `"3 cours"`, `"3 parts"`, `"trilogy"`, and TBA markers strictly into structural metadata — never into `totalEpisodes` or `totalChapters`.
  - *Why*: Eliminates phantom `0/3` counters when a provider lists an announced sequel or multi-cour plan with undated placeholder rows.
  - *Alternatives Considered*: Keeping a single `totalEpisodes` integer with UI heuristics — rejected because heuristics break across split-cours, K-dramas, and ongoing manhwa.

- **Single Cross-Media `ReleaseEligibilityResolver` & Timezone Precision**
  - *Chosen Approach*: Centralize all release-state rules (`RELEASED_COMPLETE`, `AIRING_ONGOING`, `UPCOMING_UNRELEASED`, `HIATUS_TBA`, `SPECIALS_ONLY`) in one pure resolver shared by sync, Season Switcher, `+1` stepper, Recap Queue, and Vault rollups. Compare exact UTC `airingAt` epoch timestamps (`airingAtUtcMs <= nowUtcMs`) whenever provided (e.g., AniList simulcasts) before falling back to UTC ISO `air_date <= todayUtc` (fixing the `>=` off-by-one bug and preventing early/late unlock shifts across JST, IST, and UTC).
  - *Why*: Guarantees identical eligibility rules everywhere — preventing leaks where the UI hides an upcoming unit while the background queue still accepts a job for it.

- **Non-Destructive Reconciliation of Existing Phantom Rows**
  - *Chosen Approach*: On metadata refresh and migration boot, clear bogus `totalEpisodes` to `null` / `TBA_UNKNOWN` and mark a unit `UPCOMING_UNRELEASED` **only** when all three hold: (1) `verifiedAiredCount == 0`, (2) entries are undated/future-dated (or unit status is unreleased/TBA), **and** (3) user progress, notes, and recaps on that unit are completely empty. Legitimately released 2–3 episode OVAs and short anime are never touched.
  - *Why*: Repairs already-cached entries like `PSYREN S2 · 0/3` immediately without risking user data loss or corrupting real short-run titles.

- **Pre-Flight Connectivity Gate & Single Offline Message**
  - *Chosen Approach*: Check real `ConnectivityManager` capabilities before invoking the primary Gemini model. When offline, fail fast directly into `PAUSED_OFFLINE` with one clean sentence and skip the fallback model retry and `700ms` delay.
  - *Why*: Eliminates duplicate `"Primary (...): No internet... | Fallback (...): No internet..."` strings, saves latency and battery, and ensures immediate clean recovery when connectivity returns.

- **Strict Per-Episode Still Uniqueness & Active Queue Transition**
  - *Chosen Approach*: Bind gallery tiles strictly to `(provider, providerWorkId, seasonNumber, episodeNumber)` `still_path` with zero fallback to the show hero backdrop. Trigger the background artwork rehydration worker whenever new episode still refs are queued after recap commit, and report `isActive = false` whenever the device is offline or no worker is actively running.
  - *Why*: Stops repeated hero backdrops across `Ep 1`/`Ep 2` and fixes the perpetual `"Restoring HD artwork · 0 / 3"` stall.

- **Priority-Merged Single Status Pill**
  - *Chosen Approach*: Collapse all transient status strips on the journal screen into one dismissible `~32–34.dp` pill ordered by severity (`Error/Paused > Active Recap > Artwork Restore`), moving multi-line diagnostics strictly into `System Health Inbox`.
  - *Why*: Prevents stacked banners from stealing 50–60% of vertical reading space on mobile viewports.

---

## 4. Technical Architecture & Data Strategy

### System Data Flow Diagram

```text
┌─────────────────────────────────────────────────────────────────────────┐
│  REMOTE PROVIDERS (TMDB / AniList / Metadata Feeds)                     │
│  Seasons[], episode air_date, still_path, relation nodes, synopses      │
└────────────────────────────────┬────────────────────────────────────────┘
                                 ▼
┌─────────────────────────────────────────────────────────────────────────┐
│  STRUCTURAL PARSER & TBA GUARD                                          │
│  • Splits "3 cours / 3 parts / trilogy" -> announcedTotalCours/Label    │
│  • Rejects undated/TBA placeholder counts from totalEpisodes/Chapters   │
│  • Isolates seasonNumber == 0, cast specials & recap specials           │
│  • UTC-safe date check: air_date <= todayUtc (fixes >= off-by-one bug)  │
└────────────────────────────────┬────────────────────────────────────────┘
                                 ▼
┌─────────────────────────────────────────────────────────────────────────┐
│  RELEASE ELIGIBILITY RESOLVER (Single Source of Truth — All 7 Formats)  │
│  States: RELEASED_COMPLETE | AIRING_ONGOING | UPCOMING_UNRELEASED       │
│          HIATUS_TBA | SPECIALS_ONLY                                     │
│  • Computes verifiedAiredCount & scheduledUpcomingCount                 │
│  • Blocks +1, recap pages & job queues on unreleased units/future eps   │
│  • Allows Pre-Watch Franchise Briefing for upcoming movies only         │
└────────────────────────────────┬────────────────────────────────────────┘
                                 ▼
┌─────────────────────────────────────────────────────────────────────────┐
│  3-LAYER ROOM VAULT (Additive v7 -> v8 Migration, V4 Backup Safe)       │
│  FranchiseGroup ──► VaultWork ──► SeasonUnit (+ nullable status fields) │
│  • Non-destructive reconciliation clears phantom 0/3 with zero loss     │
│  • Episode Still Refs keyed strictly by (provider, work, season, ep)    │
└───────────┬─────────────────────────────────────────┬───────────────────┘
            ▼                                         ▼
┌──────────────────────────────┐        ┌─────────────────────────────────┐
│  RECAP ENGINE & OFFLINE GATE │        │  ARTWORK REHYDRATION PIPELINE   │
│  • ConnectivityManager check │        │  • Triggered immediately after  │
│    before Primary model call │        │    episode still refs queue     │
│  • Offline -> PAUSED_OFFLINE │        │  • Offline/404 settle cleanly   │
│    (1 sentence, no fallback) │        │  • isActive true ONLY while     │
│  • Keeps gemini-3.6-flash /  │        │    online & actively executing  │
│    gemini-3.5-flash-lite     │        │  • Single grouped Health card   │
└───────────┬──────────────────┘        └─────────────┬───────────────────┘
            └────────────────────┬────────────────────┘
                                 ▼
┌─────────────────────────────────────────────────────────────────────────┐
│  CALM GLASSMORPHIC JOURNAL UI (80%+ Reading Viewport)                   │
│  • Dynamic Header: tracks active pager page (COVER / EP 01 / EP 05)     │
│  • Top-Bar Inbox Icon: subtle status dot -> full System Health Inbox    │
│  • Single Priority Pill (~32-34.dp, dismissible, silent when stalled)   │
│  • Compact Fused Row: S1 ▾ (Active + muted UPCOMING) | Jump             │
│  • Episode Tiles: unique still OR bespoke obsidian numeral tile (EP 03) │
│  • In-Play Cast Strip: unclipped gold +N chip with right-edge fade      │
│  • Beat Prose: restrained matte obsidian entity highlight pills         │
└─────────────────────────────────────────────────────────────────────────┘
```

### Cross-Media Eligibility Matrix

| Media Type | Structural Parsing | Active Switcher Rule | Upcoming / Unreleased Handling | Artwork Tile Fallback |
| --- | --- | --- | --- | --- |
| **Anime** | Split-cour (`COUR_PART` + `episodeOffset`), isolate `seasonNumber == 0`, cast/recap specials | `verifiedAiredCount >= 1` (e.g., `S1 · 4 / 10 Aired`) | Muted `UPCOMING` section (`Cour 2 of 3 · TBA`, `S2 · Announced · TBA`) | Unique `still_path` or `EP XX` obsidian tile |
| **TV Series** | Multi-season TBA placeholder guard, specials excluded from main progress | `verifiedAiredCount >= 1` | Muted `UPCOMING` row with release label; no `0/X` | Unique `still_path` or `EP XX` obsidian tile |
| **K-Drama** | Fixed-run & split-part detection (`Part 1` / `Part 2`), pre-air rows guarded | `verifiedAiredCount >= 1` | Muted `UPCOMING` row until Ep 1 `air_date <= todayUtc` | Unique `still_path` or `EP XX` obsidian tile |
| **Movies** | Trilogy/part labels stored as structural metadata, never `totalEpisodes = 3` | Released UTC timestamp / date `<= todayUtc` | Blocks `1/1` & full breakdown; **cancels premature queued jobs if release date is pushed back on sync**; allows optional spoiler-free **Pre-Watch Franchise Briefing** from released earlier films | Unique movie still/backdrop or bespoke film numeral tile |
| **Manga** | `"3-volume arc"` / `"3 parts"` kept out of `totalChapters`; ongoing unknown totals show `CH X · Ongoing` | Released chapters `>= 1` | Announced spin-offs/sequels muted in `UPCOMING`; no fake `0/X` | Volume cover if unique, else `CH XX` obsidian tile |
| **Manhwa** | `"3-volume arc"` / `"3 parts"` kept out of `totalChapters`; omit empty Volume labels; hiatus -> `HIATUS_TBA` | Released chapters `>= 1` (`CH X · Ongoing` when `chapters = null`) | Next announced season stays muted until Ch 1 releases | Unique cover/panel ref or `CH XX` obsidian tile |
| **Manhua** | `"3-volume arc"` / `"3 parts"` kept out of `totalChapters`; omit empty Volume labels; guard TBA caps | Released chapters `>= 1` (`CH X · Ongoing` when `chapters = null`) | Unreleased sequels muted in `UPCOMING` | Unique cover/panel ref or `CH XX` obsidian tile |

### Collision & Edge-Case Audit

| Edge Case | Safeguard |
| --- | --- |
| **TBA season with placeholder `episode_count`** (e.g., `PSYREN S2 · 0/3`) | Parser rejects counts on undated/future rows; stores `TBA_UNKNOWN` + `plannedReleaseLabel`. Reconciliation repairs cached phantom rows non-destructively. |
| **Broadcast date equals today in JST / IST / UTC** | Checks UTC `airingAt` epoch timestamp first (`airingAtUtcMs <= nowUtcMs`), falling back to UTC ISO `air_date <= todayUtc` (replacing `>=`). |
| **Manual progress bumped past aired count** | Clamps auto-recap target to `min(watchedCount, verifiedAiredCount)` with a calm tooltip (`"Ep X hasn't aired yet"`). |
| **Upcoming movie release date pushed back on sync** | Immediately cancels any premature queued `recap_job_queue` jobs for that unit and returns it to read-only `UPCOMING_UNRELEASED`. |
| **Legitimate 2–3 episode OVA / short anime** | Reconciliation strictly requires `verifiedAiredCount == 0`, undated/future/TBA state, **and** zero user progress/notes/recaps before clearing `totalEpisodes`. |
| **Cast special / recap special mid-season** (e.g., Nov 23 special) | Classified as `SPECIALS_ONLY` / excluded from main `verifiedAiredCount` so episode numbering stays aligned. |
| **Split-cour continuation** (`Cour 1 of 3`, `Cour 2 of 3`) | Keeps `episodeOffset`, existing `partNumber`, and new `courNumber`/`announcedTotalCours` separate so Cour 2 stays read-only until its first air date passes. |
| **Legacy batch recap (`EPISODE 1–3`)** | Keeps `Out of sync` note calm and quiet; manual `Upgrade to 1-Ep Pages` re-runs safely only when online and eligible. |
| **Artwork queue created without active worker** | Recap commit immediately dispatches the background artwork worker; offline/unconfigured/404 entries transition out of `QUEUED` so progress never freezes at `0 / 3`. |
| **Multiple missing stills in one batch** | Never mirrors `heroBackdropUrl` across tiles; each missing tile renders its own numbered obsidian editorial card with episode hook/title. |

### Interactive Component & State Mapping

| Component | Trigger / Event | State Transition & Safeguard |
| --- | --- | --- |
| **Notes Header** | User swipes journal pager | Updates subtitle immediately to active page label (`COVER`, `EP 01`, …) via live pager callback. |
| **Top-Bar Inbox / Tune Icon** | Recap paused, offline, error, or grouped artwork paused | Shows subtle indicator dot; opens `System Health Inbox` with full details, `Continue`, `Resume`, and `Dismiss`. |
| **Single Priority Status Pill** | Status changes (`Error/Paused`, `Active Recap`, `Artwork Restore`) | Renders top-priority 1-line pill only (`~32–34.dp`). Dismissing hides current pill until a higher-priority or new event arrives; stays hidden when artwork restore is offline/stalled. |
| **Season Switcher Sheet** | User opens `S1 ▾` | Lists active units above hairline divider and muted `UPCOMING` units below (hidden when empty). Tapping an upcoming row triggers a 1-line hint toast with zero navigation or queue writes. |
| **Fused Jump Control** | User taps `Jump` | Jumps only among active, eligible pages within `1..verifiedAiredCount` (or saved legacy pages). |
| **Recap Engine Pre-Flight** | User requests or resumes recap | Queries `ConnectivityManager` first; if offline, commits `PAUSED_OFFLINE` with 1 clean sentence and skips fallback call. Preserves `gemini-3.6-flash` / `gemini-3.5-flash-lite` + `/models` self-healing when online. |
| **Episode Gallery Tile** | Image ref resolved or missing | Renders unique `(provider, work, season, ep)` still when present; otherwise renders bespoke `EP XX` obsidian editorial numeral tile (never show hero backdrop). |
| **`IN PLAY RIGHT NOW` Strip** | Many cast portraits exceed row width | Gold `+N` chip pinned/padded cleanly inside viewport bounds with subtle trailing edge fade; opens full Cast sheet. |
| **Beat Prose Highlight Chips** | Rendering entities inside beat text | Applies unified restrained matte obsidian pill style across all entity categories for calm typographic hierarchy. |

### Exact `PSYREN S2 · 0/3` Root-Cause Code Paths

- `app/src/main/java/com/example/data/remote/ProviderClients.kt` (lines 2022–2061): TMDB `seasons[]` parser reads raw `s.optInt("episode_count", 0)` unconditionally even when `air_date` is blank/future (`isUpcoming == true`), uses off-by-one `airDate >= today` (line 2031), and keeps upcoming placeholder seasons in `rawRegularSeasons`.
- `app/src/main/java/com/example/domain/FranchiseTimelineResolver.kt` (lines 425–459): Passes AniList upcoming relation nodes' `harmonized.totalEpisodes` straight into `UnifiedSeasonInfo(episodeCount = ..., isUpcoming = upcoming)`.
- `app/src/main/java/com/example/data/NovaRepository.kt` (`mergeRemoteSeasonUnits`, lines 974–1046): Persists `s.episodeCount` into `SeasonUnitEntity.totalEpisodes` regardless of `s.isUpcoming` or zero verified aired episodes, producing `S2 · 0/3`.

### Exact File List (Add / Modify for `v7 → v8`)

- **Add**:
  - `app/src/main/java/com/example/domain/ReleaseEligibilityResolver.kt` — Unified eligibility resolver, UTC `airingAt` epoch -> UTC ISO `air_date <= todayUtc` check, structural phrase parser (`"3 cours"`, `"3 parts"`, `"3-volume arc"`, `"trilogy"`), `CH X · Ongoing` rules, and `min(watchedCount, verifiedAiredCount)` clamp.
- **Modify**:
  - `app/src/main/java/com/example/data/local/Entities.kt` — Add nullable `courNumber`, `episodeCountStatus`, `announcedTotalCours`, `plannedReleaseLabel`, `verifiedAiredCount`, `scheduledUpcomingCount`, `releaseEligibilityState` to `SeasonUnitEntity` (reusing existing `partNumber`).
  - `app/src/main/java/com/example/data/local/NovaDatabase.kt` — Bump `version = 7 → 8`, add additive `MIGRATION_7_8`, and register it in `.addMigrations(..., MIGRATION_6_7, MIGRATION_7_8)` without touching `v6 → v7` data.
  - `app/src/main/java/com/example/data/local/BackupEngine.kt` — Keep `CURRENT_SCHEMA_VERSION = 4`; export/restore the new optional `seasonUnits` fields with full backward compatibility for older V1–V4 payloads and background metadata re-sync.
  - `app/src/main/java/com/example/data/remote/MediaModels.kt` — Carry structural/eligibility fields and UTC `nextAiringAtUtcMs` / `airDate` on `UnifiedSeasonInfo`.
  - `app/src/main/java/com/example/data/remote/ProviderClients.kt` — Fix `>=` date check, isolate specials, guard TBA counts, and forward AniList `airingAt` UTC epoch timestamps.
  - `app/src/main/java/com/example/domain/FranchiseTimelineResolver.kt` — Guard AniList upcoming relation node counts from leaking into `episodeCount`.
  - `app/src/main/java/com/example/domain/VaultRollupEngine.kt` — Active/upcoming rollup guards, `CH X · Ongoing` formatting, and omit empty Volume labels for Manhwa/Manhua.
  - `app/src/main/java/com/example/data/NovaRepository.kt` — Update `mergeRemoteSeasonUnits`, run safe OVA-preserving phantom-row reconciliation, and cancel premature queued jobs on movie release-date pushback.
  - `app/src/main/java/com/example/ai/AiRecapEngine.kt` — Pre-flight `ConnectivityManager` gate in `callWithPrimaryAndFallback` (fail fast to `PAUSED_OFFLINE`, 1 sentence, skip fallback & `700ms` delay). *Leaves `ApiConfigProvider.kt` (`gemini-3.6-flash` / `gemini-3.5-flash-lite` + `/models` self-healing) untouched.*
  - `app/src/main/java/com/example/ai/RecapQueueCoordinator.kt` — Block unreleased units/future episodes, clamp target to `min(watchedCount, verifiedAiredCount)`, cancel pushed-back movie jobs, and dispatch `MediaRehydrationWorker.enqueue(...)` after `ensureEpisodeStillRef` (line 484).
  - `app/src/main/java/com/example/ai/RecapPromptConfig.kt` — Restyle `HighlightCategory` (lines 86–99) to cohesive matte obsidian entity pills.
  - `app/src/main/java/com/example/data/media/MediaRehydrationCoordinator.kt` — Fix `MediaRehydrationSummary.isActive` so offline/idle queued work never reports active indefinitely and cleanly settles to `FAILED_404` / `PAUSED_OFFLINE`.
  - `app/src/main/java/com/example/ui/screens/SecondaryScreens.kt` — Bind `computedSubtitle` (lines 234–243) to active pager page, add slim Inbox icon with status dot (alongside Tune popover row), and fuse `S1 ▾` / `Jump`.
  - `app/src/main/java/com/example/ui/components/EpisodeJournalBook.kt` — Remove `heroBackdropUrl` fallback in `resolveMediaUrl` (lines 251–266), render bespoke obsidian `EP XX` numeral tiles, single `~32–34.dp` dismissible priority pill, report active pager page label upward, and render muted read-only `UPCOMING` switcher section.
  - `app/src/main/java/com/example/ui/components/AiRecapViews.kt` — Remove tall inline error box & stacked banners, add prominent 1-tap `Open System Health Inbox` row at top of Tune popover, calm legacy batch `Out of sync`, and show calm `"Ep X hasn't aired yet"` clamp tooltip.
  - `app/src/main/java/com/example/ui/components/InPlayCharacterCard.kt` — Fix clipped gold `more_cast_chip` (lines 264–270) with clean trailing edge padding/fade.
  - `app/src/main/java/com/example/ui/NovaViewModel.kt` — Wire eligibility resolver state, Inbox dot count, upcoming tap hint, clamped tooltip, and pushed-back movie job cancellation.

### Verification Checklist (Post-Implementation)

- [ ] Additive `v7 → v8` migration (`MIGRATION_7_8`) compiles and preserves all existing 3-Layer tables, released 2–3 ep OVAs, saved notes, `My Ep Memory`, and `V4` zero-image backup import/export.
- [ ] Structural parser strips `"3 cours"`, `"3 parts"`, `"3-volume arc"`, `"trilogy"`, and undated/future TMDB/AniList counts out of `totalEpisodes`/`totalChapters`; Manga/Manhwa/Manhua show `CH X · Ongoing` when totals are unknown.
- [ ] `ReleaseEligibilityResolver` checks UTC `airingAt` epoch before UTC ISO `air_date <= todayUtc`, clamps auto-recaps to `min(watchedCount, verifiedAiredCount)`, cancels pushed-back movie jobs, and supports `Pre-Watch Franchise Briefing`.
- [ ] Season Switcher displays active units above hairline divider and muted read-only `UPCOMING` units below with zero `0/3` counters and safe 1-line tap hint.
- [ ] Offline pre-flight check short-circuits before primary model call with 1 sentence and zero duplicate `Primary | Fallback` strings; `gemini-3.6-flash` / `gemini-3.5-flash-lite` + `/models` self-healing remain intact.
- [ ] Episode gallery never repeats the show hero backdrop; missing stills show distinct obsidian editorial numeral tiles; artwork queue dispatches worker and exits `QUEUED` cleanly without sticking at `0 / 3`.
- [ ] Reading viewport reaches `80%+` with single `~32–34.dp` priority pill, unmistakable `System Health Inbox` access (toolbar dot + Tune popover top row), live pager-linked header subtitle, unclipped `+N` cast chip, matte obsidian inline highlights, and clean `compile_applet` success.
