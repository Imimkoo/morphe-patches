# Ibrahim Unified Video Platform — engineering roadmap

## Product definition

Replace the YouTube content catalog in the Morphe-based app with a unified catalog of videos from independently operated video sites. The normal experience should remain YouTube-like: a mixed home feed, search, video cards, watch pages, queues/navigation and the existing YouTube player shell. External sites are content providers, not destinations the user has to browse manually.

Pornhub is only the first source-resolution proof of concept. It is not the product scope and it is not a separate final tab. The end state is not a mixed YouTube-plus-external feed: external catalog entries are the primary content returned by the unified app.

## Repository baseline

- Work branch: `ibrahim-unified-platform`
- Parent: latest Pornhub POC commit `829622bc8dc0f8bd483e9a0342739f107570a9be`
- The current POC resolves one public progressive MP4 URL and hands a synthetic player response to the YouTube player. It does not yet replace the home feed or search.
- The separate `ibrahim/multisource-product-foundation` branch contains a standalone-app prototype. Its provider registry and product notes are useful reference material, but the standalone app is not the target product.

## Reuse strategy

Do not write hundreds of site parsers from scratch. Reuse source implementations where their licenses and runtime contracts allow it, and adapt them to one provider-neutral contract.

### Candidate projects

| Project | Reuse value | Integration decision |
|---|---|---|
| CloudStream core and extensions | Kotlin provider contract for home pages, search, video details and link resolution; many independently maintained site providers | Use as the main source-code/reference pool. Port selected provider implementations into Morphe adapters. Do not assume compiled `.cs3` packages can be loaded directly: they expect CloudStream's `MainAPI`, plugin classloader, app helpers and dependency versions, none of which are automatically present in Morphe. |
| CloudStream mega-repositories | Broad catalog of candidate provider IDs and upstream repositories | Use as a discovery index, then audit each provider's source, activity, dependencies, license and playback method. A catalog count or downloadable package is not proof that a provider works. |
| NewPipe Extractor | Native Java extraction interfaces and maintained service implementations for a smaller list of services | Consider as a dependency for supported services after checking its GPL-3.0 obligations and runtime compatibility. It is not a universal 1000-site provider. |
| yt-dlp / Android wrappers | Broad URL-to-media resolver for many supported public sites | Keep as an optional resolver fallback, not the home/search catalog engine. The Android wrapper reviewed bundles CPython and yt-dlp into a large AAR (roughly 60–80 MB) and targets arm64-v8a/x86_64; benchmark size, memory and startup before adding it. Do not enable cookie login, TLS fingerprint impersonation or other access-control workarounds as a way to force blocked sites. |
| Grayjay community sources | Additional provider ideas and independently authored integrations | Treat as a discovery list only. Community source entries are not automatically reviewed, and Grayjay client licensing is not a blanket license to copy source code. Audit each source and its own license before adapting it. |

### CloudStream compatibility boundary

CloudStream loads compiled plugins using `PathClassLoader`, reads a `manifest.json`, instantiates a class extending its `BasePlugin`, and registers implementations of `MainAPI` / `ExtractorApi`. These interfaces and supporting classes are app-runtime contracts. A compiled CloudStream plugin is not a generic Android library that can simply be dropped into Morphe. The first integration should therefore reuse readable provider source code and port it to the Ibrahim adapter contract, preserving attribution/license files. A later compatibility runtime is a separate decision requiring a dependency and security audit.

## Normalized source contract added in this branch

Package: `app.morphe.extension.shared.sources`

- `ExternalVideo`: stable provider ID + provider item ID, normalized title/creator/thumbnail/duration/publish time/tags and canonical source URL.
- `ExternalVideoPage`: normalized results plus an opaque source-owned continuation token.
- `PlaybackCandidate`: explicit playback kind (progressive, HLS, DASH, official embed or external-only), HTTPS URL, MIME type, request headers, dimensions, bitrate and expiry.
- `ExternalVideoSource`: source adapter interface for home discovery, search and playback resolution.
- `ExternalSourceRegistry`: registration and approval states. New providers begin as `PENDING_REVIEW`; only `APPROVED` providers can enter discovery/search aggregation.

The provider contract intentionally separates discovery from playability. A public listing may show metadata but should not receive a play action unless the source supplies a permitted playback capability. Embedded players remain provider-owned and must not be falsely represented as native Media3/YouTube streams.

## Target runtime architecture

```
CloudStream / NewPipe / Grayjay / yt-dlp reference implementations
                         |
              audited provider adapters
                         |
              ExternalSourceRegistry
                (approved sources only)
                         |
             normalized ExternalVideoPage
                         |
          aggregator + pagination + deduplication
                         |
       YouTube home/search browse response injection
                         |
           YouTube native video card + watch flow
                         |
             Ibrahim playback bridge
                         |
       native stream (MP4/HLS/DASH) or official embed
```

### YouTube integration boundary

The existing player-response hook and LoadVideo hook establish a route into the native player, but they do not solve catalog injection. The next YouTube-side milestone is a request/response interception point for the regular YouTube Browse/Home/Search flow that can supply a synthetic YouTube-compatible response containing external video cards. YouTube Music already has an analogous in-app custom browse page in this repository: `BrowseClientPatch` plus `SubscriptionsFeedPatch` intercepts browse IDs/continuations and returns generated protobuf rows. Adapt that pattern for the regular YouTube app; do not merely create a launcher tab or an Android VIEW handler.

The native UI card must point to an internal external-item identifier, not reuse a real YouTube video ID. At watch time the player-response hook resolves that identifier to the selected provider candidate. Ordinary YouTube responses must remain unchanged during development until the replacement feed can be enabled safely.

## Source admission and safety gates

Before a provider is enabled:
1. Confirm a source code license that permits the intended adaptation/distribution, preserve notices and required source offer.
2. Confirm the site's terms and documented playback mechanism allow this exact client use. Public metadata access alone is not a redistribution/playback license.
3. Classify playback as authorized direct stream, official embed, external-only or unavailable.
4. Reject DRM, paywall and authentication circumvention; do not solve anti-bot challenges or impersonate a browser to defeat access controls.
5. Check content moderation/takedown handling and whether removals can be propagated.
6. Add adapter contract tests, source fixtures, pagination tests and a live smoke test for public samples.
7. Keep unreviewed or failed sources disabled; don't silently promote every item in an imported plugin catalog.

## Milestones

### M0 — provider-neutral foundation (this branch)
- [x] Start from the latest Pornhub POC without altering its current build result.
- [x] Add provider-neutral video/page/playback models.
- [x] Add a source adapter contract.
- [x] Add an approval-gated registry.
- [x] Add concurrent multi-source home/search aggregation, per-provider cursors, bounded waits and partial-failure reporting.
- [ ] Run the shared-library unit tests and MPP build.

### M1 — one non-adult reference adapter
- Port one official/rights-clear source adapter (Dailymotion or PeerTube is the initial candidate) to validate metadata, paging and playback capability mapping.
- Add one more source from NewPipe where possible.
- Keep Pornhub isolated as a separate extractor experiment, not the architecture template.

### M2 — harden the multi-source aggregator
- Add source-specific rate limits, backoff, health status and metadata caching.
- Add cross-source duplicate detection only when a stable shared content ID can be verified; never merge on title alone.
- Add source filters, ranking preferences and resilient continuation recovery.

### M3 — regular YouTube feed/search integration
- Identify the regular YouTube Browse/Home/Search request and response hook.
- Build valid protobuf video-card rows using the current target APK's schema and renderer shapes.
- Replace the normal home/search catalog with the unified catalog behind an Ibrahim setting/feature flag.
- Keep source-native IDs in a side map so card clicks resolve to the right external item.

### M4 — playback compatibility
- Expand the bridge from one progressive MP4 lease to per-item playback sessions.
- Map progressive MP4, HLS and DASH only when the target YouTube player accepts the corresponding schema and headers.
- Handle signed URL expiry, referer/user-agent headers, audio/video formats, duration, seek and lifecycle cleanup.
- Route official embeds to their official embedded player where they cannot be represented as native streams; never claim these are controlled by the YouTube player.

### M5 — broad source import and release
- Generate a source inventory from CloudStream/Grayjay/NewPipe/yt-dlp indexes.
- Audit and classify candidates; port compatible source logic in batches.
- Add contract tests, source-disable switches and update monitoring.
- Publish APK only after device playback and UI tests; MPP/CI success alone is not runtime validation.

## Immediate next engineering action

Finish M0 CI validation, then add a small official Dailymotion/PeerTube adapter as the first end-to-end source. In parallel, inspect the regular YouTube Browse path and implement feed/search response injection before importing a large batch of site providers. That sequencing prevents building a large catalog that the YouTube UI cannot yet display.
