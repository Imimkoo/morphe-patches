# Ibrahim Adult Feed — clean implementation roadmap

## Product
A dedicated adult-video catalog that replaces YouTube Home, Search, related items and next-video navigation. It is not a browser tab or an external link launcher. The existing YouTube watch/player shell is retained where the stream type is supported by the target player's real request pipeline.

The product is intended for lawful adult content only. It must not bypass DRM, paywalls, account authentication, age checks, regional restrictions or anti-bot challenges. It must not index content where age, consent or rights are uncertain. Provider disable and takedown controls are required.

## Clean baseline
- Branch: ibrahim-adult-feed
- Base: official Morphe 2.8.0 source at 99002f12e624a9003d5379faf25a22adb9d04aa1
- The earlier general-video adapters and prototype adult branch are not included.

## Reuse and format strategy
- Use yt-dlp's maintained extractor list as a source-coverage and parser-behavior reference, not as proof that every listed provider works. Individual extractors change as sites change.
- Audit and port only provider-specific public metadata and stream parsing allowed by each site's terms and the source code's license.
- Native player response mapping covers direct progressive streams plus the manifest fields used for HLS and DASH. Audio-only and video-only progressive formats remain separate adaptive formats.
- Progressive container candidates include MP4, M4V, WebM, Matroska, FLV, MPEG-TS, MPEG-PS, MP3, Ogg, WAV and AAC. Actual native support still depends on the target YouTube player and the device decoders.
- SmoothStreaming, RTMP, DRM streams, unsupported containers and provider-controlled embeds are not falsely advertised as native streams. They require a separately verified fallback decision.
- Provider-specific Referer headers may be attached to registered media requests; cookies, credentials and browser-session export are not accepted.

## Implemented in this clean branch
- Normalized AdultVideo, AdultStreamCandidate, AdultVideoPage and provider interface.
- Review-gated provider registry, independent cursors, bounded parallel aggregator and per-source failure isolation.
- Initial HTML adapter profiles for Pornhub, XVideos, XNXX, xHamster, SpankBang and Eporner. They remain PENDING_REVIEW until live listing, pagination and playback tests pass.
- Candidate backlog includes YouPorn, RedTube, Tube8, Thumbzilla, 91porn, 91porna, HQPorner, Porntrex, YouJizz, Beeg, Jable, MissAV, Bellesa, RedGifs, ThisVid, Motherless, TNAFlix and EMPFlix.
- Player-response protobuf includes expiry, HLS manifest and DASH manifest fields.
- Player-response bridge creates short-lived internal video IDs, maps progressive files into standard and adaptive formats, and maps HLS/DASH manifests.
- Media request bridge adds only a source Referer for URLs belonging to an active registered playback session.
- Dedicated GitHub Actions workflow runs shared-extension and YouTube-extension tests and builds an MPP.

## Outstanding milestones
1. Verify each provider against permitted public sample pages and correct its search routes, selectors, pagination and CDN allowlists.
2. Add page fixtures and regression tests per provider for cards, next pages and every media format the provider actually exposes.
3. Add listing adapters for remaining candidates and only enable them after verification.
4. Hook the regular YouTube Browse/Home/Search/related response renderers. This branch does not yet replace the visible feed.
5. Bind tapped feed cards to the internal external-video IDs and verify cross-provider next-video navigation.
6. Device-test MP4/WebM, HLS, DASH, segmented audio/video, Referer requirements, quality switching, seeking, rotation and lifecycle.
7. Publish a release only after CI and device checks pass.

## Provider candidate inventory
Pornhub, XVideos, XNXX, xHamster, SpankBang, Eporner, YouPorn, RedTube, Tube8, Thumbzilla, 91porn, 91porna, HQPorner, Porntrex, YouJizz, Beeg, Jable, MissAV, Bellesa, RedGifs, ThisVid, Motherless, TNAFlix and EMPFlix.

This is a discovery backlog, not a promise that every provider exposes the same searchable catalog, native playback formats or current availability.
