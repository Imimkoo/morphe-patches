# Ibrahim Adult Feed — implementation status

## Product
A dedicated multi-provider video catalog rendered through native YouTube Home/Search card structures and the existing YouTube watch player. It is not a browser tab or an external-link launcher.

The product is intended for lawful adult content only. It must not bypass DRM, paywalls, authentication, age checks, regional restrictions or anti-bot challenges. It must not index content where age, consent or rights are uncertain. Provider disable and takedown controls are required.

## Current baseline
- Branch: `ibrahim-adult-feed`
- Target YouTube: `21.35.448`
- Morphe patch source: `2.8.0`
- Last verified CI commit: `03240c934ff0103ab07a2b171e7d7416da04dc37`
- Build #30: tests, patch index generation, MPP packaging, archive verification, artifact upload and prerelease publication all passed.
- Latest verified MPP SHA-256: `4e94974291550222608d0168796872967c10529fad36936da10ab1a5c48c45c0`
- Release: `https://github.com/Imimkoo/morphe-patches/releases/tag/ibrahim-adult-feed-30`

## Implemented
- Normalized `AdultVideo`, `AdultStreamCandidate`, `AdultVideoPage` and provider interface.
- Provider registry with explicit states, per-source failure isolation and automatic quarantine/disable behavior.
- Bounded parallel aggregator with a shared page deadline, independent continuation tokens and duplicate filtering.
- Experimental public-page adapters for Pornhub, XVideos, XNXX, xHamster, SpankBang and Eporner. These are best-effort adapters, not live-certified integrations.
- Browse response hook that attempts to replace the selected native YouTube Home section with native Lockup cards.
- Search response hook that attempts to replace native Search results while preserving the native card renderer shape.
- Internal carrier IDs link tapped feed cards to the player-response bridge.
- Player-response bridge maps recognized progressive formats plus HLS/DASH manifest URLs into YouTube's player protobuf.
- Media request hook adds provider Referer/Origin information only for active registered playback sessions.
- Provider requests are HTTPS-only, bounded by response/time/redirect limits, and do not submit cookies or credentials or solve access challenges.
- Internal video ID registry now uses synchronized, stable entries to avoid duplicate IDs under concurrent Home/Search responses.
- Home pagination is serialized only within its own token session; unrelated searches no longer wait behind a global monitor during network requests.
- Player-response hook injection now uses Morphe Patcher temporary registers (`t0`, `t1`, `t2`) instead of borrowing fixed `v0`–`v3` registers that can overlap live locals or `p0` in the target method.
- Player-response regression tests assemble a DEX method with the same 16-argument shape as YouTube 21.35.448, assert the actual emitted hook register sources, preserve the original `p0` receiver, validate the video ID / byte-array / playlist ID / playback-state parameter types, and inject all four hook forms together to check their order.
- Provider stream resolution now enforces its timeout and cancels the request when the deadline expires.
- Regression tests cover player-response emitted registers and combined hook order, internal ID stability/concurrency, parsers, stream mapping, registry states and aggregation.

## Known gaps — not yet final
1. **Home/Search runtime validation:** the hooks compile and package, but their response shapes and card appearance have not yet been validated in an actual YouTube 21.35.448 process.
2. **Related videos and next-video navigation:** no complete external-video replacement hook is implemented yet. Cross-provider next-item navigation is not proven.
3. **Provider validation:** all six current adapters are still `EXPERIMENTAL`. Search routes, card selectors, pagination and CDN allowlists require live permitted-page fixtures and playback tests per provider. A generic regex extraction is not proof that a source works.
4. **Provider coverage:** YouPorn, RedTube, Tube8, Thumbzilla, 91porn, 91porna, HQPorner, Porntrex, YouJizz, Beeg, Jable, MissAV, Bellesa, RedGifs, ThisVid, Motherless, TNAFlix and EMPFlix remain backlog/reference candidates, not integrated providers.
5. **Playback compatibility:** MP4/WebM, HLS, DASH, seeking, quality switching, segmented audio/video, Referer requirements, rotation and lifecycle need testing on the target app/device. Unsupported containers or DRM must never be presented as working native streams.
6. **Settings and controls:** a complete in-app provider manager, provider enable/disable UI, source categories and a unified settings experience remain to be finished and tested.
7. **Crash regressions:** the 27 Dec 2026 `VerifyError` at application startup showed a `byte[]` value reaching a register position the verifier expected to be a `String`. The earlier fix only checked declared parameter types and did not detect the bad emitted register mapping. Build #30 replaces the fixed-register copy logic with the Patcher temporary-register allocator and adds DEX-level emitted-instruction tests for the exact target signature and combined hook order. This materially addresses the identified cause, but only a fresh install and launch of the patched YouTube 21.35.448 on the target OPPO device can confirm the runtime crash is gone.

## Verification policy
- Build #30 passed the configured CI suite, DEX-level hook-instruction regression tests, patch-index generation, MPP packaging, archive integrity verification and GitHub publication.
- A successful MPP build proves source compilation, configured tests and packaging checks only.
- It does not prove that YouTube starts, cards render, external videos play or next-video navigation works.
- Do not mark a provider ENABLED or publish a final release until its allowed public fixtures, listing, pagination and supported playback formats are verified.
- Do not label the project final until Home, Search, related/next navigation, player playback and lifecycle have passed on-device tests for the target YouTube build.

## Provider candidate inventory
Pornhub, XVideos, XNXX, xHamster, SpankBang, Eporner, YouPorn, RedTube, Tube8, Thumbzilla, 91porn, 91porna, HQPorner, Porntrex, YouJizz, Beeg, Jable, MissAV, Bellesa, RedGifs, ThisVid, Motherless, TNAFlix and EMPFlix.

This is a discovery backlog, not a promise that every provider exposes the same searchable catalog, native playback formats or current availability.
