# Ibrahim YouTube

**Project name:** Ibrahim YouTube  
**Project recognition phrase:** كلمة سر  
**Patch format:** Morphe patch bundle (.mpp)  
**Target YouTube version:** 21.35.448

This branch is the active development line for the Ibrahim YouTube project. Do not confuse it with earlier prototype projects, browser scripts, standalone APK experiments, or unrelated video hubs.

## Device reference

Primary test device: OPPO Reno 8 Z (CPH2457), Android 14, Qualcomm Snapdragon 695 / SM6375.

The full codec-capability inventory supplied for this device is stored at:
- `project-reference/Codec Info shared text.txt`

The inventory is the source of truth for the device's advertised Android MediaCodec capabilities. Do not assume a decoder is faster merely because it uses dav1d, has a particular name, or reports a larger generic frame-rate maximum. Compare the resolution-specific maximum frame rate, maximum bitrate, supported profile/level, software/hardware classification, and whether it successfully configures and decodes the requested stream.

## Current AV1 selection policy

The device inventory reports two software-only AV1 decoders:

| Decoder | Advertised maximum | Advertised frame-rate capability | Maximum bitrate |
|---|---:|---:|---:|
| `c2.android.av1.decoder` | 1920x1080 | up to 60 fps | 60 Mbps |
| `c2.android.av1-dav1d.decoder` | 1280x1280 (wide video: 720p in the listing) | 30 fps at 720p wide | 5 Mbps |

For 1080p video, especially at 2x playback speed, `c2.android.av1.decoder` is the preferred software AV1 decoder because its advertised profile is the one that covers 1080p and has substantially greater bitrate/frame-rate headroom. `c2.android.av1-dav1d.decoder` remains a secondary software-only fallback only when the requested stream is within its reported capabilities and it successfully initializes/configures. Hardware AV1 must never be selected as a fallback.

Advertised capabilities are not proof of real-time playback. Validation must use the actual stream resolution/frame rate/bitrate and dropped-frame observations on the device.

## Required player behavior

1. Prefer AV1 streams only when a software-only AV1 decoder supports the requested format. Never force hardware AV1.
2. Choose the software decoder by actual requested-format capability and real initialization/configuration success, not codec-name preference.
3. Preserve the active video's selected video codec when playback temporarily moves to audio-only/background mode, then restore video with the same codec when the player returns. Re-negotiate only if the original codec/format is unavailable or cannot be configured; retain safe fallback behavior.
4. Keep VP9/AVC fallback paths; do not remove formats in a way that can break playback.
5. The Ibrahim player badge is text-only over the live video (no circle or opaque background). It shows a moving buffered-ahead value and the active video codec. Tapping it opens the compact buffer-only controls.
6. The password prompt must be laid out cleanly and labelled: **كلمة سر الإعدادات من صنع إبراهيم**. The password values must not be stored in this project reference or printed in logs.
7. Preserve the Ibrahim identity and avoid reintroducing Morphe branding where the project has explicitly replaced it.

## How to identify this project in later work

When the user says **Ibrahim YouTube** or **كلمة سر** in the context of the MPP work, it refers to this project and this branch. Continue from the existing branch and history instead of starting another prototype or asking the user to restate the target version or device.

## Build and release rule

Only call an MPP final when the GitHub Actions workflow has completed successfully for the exact latest branch commit, an artifact is present, and its downloaded file has been verified.

Latest maintenance note (2026-12-12): live ExoPlayer buffered-duration telemetry is used for the player HUD, same-video buffer sessions are preserved across background audio-only recreation, and the last successful AV1 client/codec profile is preferred when that same video is requested again. A commit being pushed or a workflow still running is not a release.
