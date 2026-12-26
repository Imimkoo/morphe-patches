# Ibrahim Unified Sources — Feasibility Spike

## Objective

Test whether external video sources can be surfaced and played through the existing YouTube Android UI/player, while retaining YouTube navigation and player behavior. This is a feasibility spike, not a claim that arbitrary sites are already supported.

## Repository baseline

- Fork: https://github.com/Imimkoo/morphe-patches
- Base commit: f3a49203a0fb0e7a9184c056d59fb8b60900b911
- Existing YouTube target remains the Morphe-supported YouTube APK; do not replace the app UI or player in this spike.

## Confirmed integration points in the current source tree

1. `patches/.../youtube/video/playerresponse/PlayerResponseMethodHookPatch.kt`
   - Exposes hook types for the player-response protobuf buffer, video ID, and playlist ID.
   - The protobuf-buffer hook can replace the response buffer before YouTube continues processing it.
2. `extensions/youtube/.../patches/VideoInformation.java`
   - Tracks the active regular-video and Shorts player state, video identity, formats, quality, and playback controls.
3. `patches/.../youtube/video/format/VideoFormatPatch.kt`
   - Hooks adaptive format data and exposes width, height, MIME type, and itag information to the extension.
4. `extensions/youtube/.../patches/LoadVideoPatch.java`
   - Opens videos through YouTube's own internal activity/watch-intent path.

These are real hooks in the user's current Morphe fork. They establish that the patch system can reach the native player-response and playback layers; they do **not** yet prove that a foreign site's stream can be represented by YouTube's player-response schema without incompatibilities.

## First experiment

Build a narrowly scoped proof of concept with one controlled, direct, non-DRM test stream from a source that permits embedding/direct playback.

- Add a dedicated Ibrahim external-source route/identifier that cannot collide with normal YouTube video IDs.
- Resolve that identifier to a normalized media descriptor outside the YouTube UI layer.
- At the player-response hook, construct the smallest valid YouTube player-response protobuf containing the external stream URL and essential format metadata.
- Let YouTube's existing player consume it.
- Verify regular playback, seek, pause/resume, fullscreen, rotation, and return-to-feed.
- Do not modify YouTube's normal response path. For every ordinary YouTube video, return the original response unchanged.
- If the native player rejects the synthetic response or requires too much YouTube-specific state, stop the APK-injection path and move the source adapter/player boundary into an open-source client rather than accumulating brittle patches.

## Success criteria

The experiment succeeds only if the original YouTube player renders the external stream and its core controls work. A video appearing in a list, opening a browser, or launching another player does not count.

## Non-goals for this spike

- No broad site scraping implementation.
- No bulk import of provider repositories yet.
- No redesign or reimplementation of YouTube's home/search/player UI.
- No DRM circumvention.
- No downloading or copying media to a central server.

## Expected architecture if the spike succeeds

`Provider adapters -> normalized media descriptor -> Ibrahim source resolver -> YouTube player-response bridge -> native YouTube player`

The media remains hosted by its original provider. The app only aggregates discovery and playback entry points; it does not become a video-storage server.
