# Ibrahim Adult Unified — product and engineering plan

## Product goal

Replace the YouTube content experience with an adult-video-only unified catalog. This is not a browser tab, link launcher, or mixed YouTube feed.

The target experience is:
- Home feed populated by approved adult-video providers.
- One search box querying all providers that expose search.
- Unified video cards with title, thumbnail, duration, creator/channel, source badge, and stable provider identity.
- Related videos and next-video navigation across providers.
- Provider pages/channels and categories where a source exposes them.
- Video playback routed into YouTube's native player when the provider exposes a compatible, permitted stream.
- Source-specific fallback only when native playback is technically unavailable and the provider permits an official embed.
- No ordinary YouTube catalog results in the primary feed once the replacement is enabled.

## Starting point

This branch is intentionally based on the previous Pornhub proof-of-concept commit:
`829622bc8dc0f8bd483e9a0342739f107570a9be`.

The previous generic Dailymotion / PeerTube / Internet Archive work is not part of this product branch. The Pornhub resolver is retained only as the first source adapter prototype; it is not the final architecture.

## Source coverage strategy

Build a maintained provider inventory rather than claiming that every website will work forever. Each provider gets an explicit capability record:

- Home/trending discovery
- Search
- Categories/tags
- Creator/channel pages
- Related videos
- Pagination
- Metadata extraction
- Native-player-compatible stream
- Official embed fallback
- Status, last verification date, and failure reason

Initial adult-provider candidates to audit from public extractor/provider projects:

- Pornhub
- XVideos
- XNXX
- xHamster
- RedTube
- YouPorn
- Eporner
- SpankBang
- Tube8
- Thumbzilla
- TNAFlix
- EMPFlix
- Motherless
- ThisVid
- Beeg
- Porntrex
- XFreeHD
- YouJizz
- Bellesa
- Erome
- RedGifs
- Hanime / other hentai providers

This is a candidate inventory, not a claim that all providers currently work. Search, feed, and playback capabilities vary by provider and must be tested separately. Import provider implementations only after checking their code license, source terms, dependencies, maintenance state, and permitted playback method.

## Architecture

```
Audited adult-provider implementations
          |
Provider adapters (one module per source)
          |
Capability registry + enable/disable + health status
          |
Normalized adult video / creator / category models
          |
Parallel home/search/related aggregation
          |
Deduplication + ranking + pagination
          |
YouTube Browse / Search / Watch response integration
          |
Native YouTube player bridge for permitted compatible streams
```

### Core rules

1. Adult providers only: no Dailymotion, PeerTube, Archive.org, or ordinary general-video sources in this product.
2. The provider adapter must distinguish discovery from playback. A result may be visible without a native play action.
3. Preserve each provider's original ID and canonical URL. Never use a real YouTube ID as an external identity.
4. Keep per-provider pagination cursors independent.
5. Isolate timeouts, rate limits, parsing errors, and outages per provider.
6. Do not treat a source catalog or plugin binary as trusted executable code. Port readable source implementations and preserve required attribution/license notices.
7. Do not bypass DRM, paywalls, account authentication, age gates, anti-bot challenges, or regional restrictions. Do not use private cookies or browser-session export to defeat access controls.
8. Only index public metadata and play streams through methods the source permits. Provide takedown/disable controls.
9. No download feature is in the initial scope. First make home, search, related, navigation, and playback reliable.
10. Do not enable a provider until contract tests and a public live smoke test pass.

## Reuse candidates

- yt-dlp extractor registry: broad site-coverage reference and possible optional resolver after Android size/runtime review. Do not assume it provides a ready-made home/search catalog for every extractor.
- CloudStream provider source: useful Kotlin reference pool for search, listings, details, and link resolution. Compiled CloudStream plugins are not drop-in Morphe modules.
- Lustpress: investigate as a possible metadata/search aggregation reference; audit API stability, dependencies, source behavior, license, and service reliability before adoption.
- Magic-PH / Porn_Fetch: use as provider coverage and extraction-behavior references only; audit each implementation and license before porting.
- NewPipe Extractor: use only where a supported service actually overlaps the adult provider inventory; it is not assumed to cover adult sites broadly.

## Milestones

### A — clean adult-only baseline
- [x] Create a dedicated branch from the Pornhub POC.
- [ ] Remove general-video provider work from this branch.
- [x] Define normalized video, page, playback, and provider-capability contracts (creator/category expansion remains pending).
- [ ] Move the Pornhub resolver behind the provider adapter interface.

### B — source inventory and adapters
- [ ] Audit candidate providers and licenses.
- [ ] Build a capability matrix with verified timestamps.
- [ ] Port adapters in batches, beginning with sources that support public search and public progressive streams.
- [ ] Add fixture tests and pagination tests per provider.

### C — full YouTube catalog replacement
- [ ] Identify regular YouTube Browse/Home/Search request and response hooks for the target version.
- [ ] Generate valid native video-card renderer rows from normalized provider results.
- [ ] Replace home, search, related, and next-video feeds behind one Ibrahim setting.
- [ ] Preserve normal YouTube responses only as an explicit off-switch, not as mixed primary results.

### D — playback
- [ ] Resolve each provider item to a playback session.
- [ ] Pass compatible, permitted stream URLs and required public request headers to the YouTube player.
- [ ] Keep signed URL expiry, seek, audio/video formats, and lifecycle handling source-aware.
- [ ] Clearly classify official embeds and external-only items; do not misrepresent them as native playback.

### E — quality and release
- [ ] Source health checks, disable switches, caching, rate limits, backoff, and deduplication.
- [ ] Unit tests, integration tests, and live public samples.
- [ ] Build MPP, then verify actual device behavior. CI success is not device validation.
- [ ] Publish only after home/search/navigation/playback have been tested on-device.

## Current state

The branch now contains the provider-neutral adult-only contract (`AdultVideo`, `AdultVideoPage`, `AdultPlayback`, `AdultVideoSource`) and an approval-gated `AdultSourceRegistry`. The previous Pornhub URL-to-player proof of concept remains the only wired provider. Full home/search replacement has not been implemented. Next: adapt Pornhub to the new contract, add contract tests, then inspect and hook the regular YouTube Browse/Search renderer path before importing provider batches.
