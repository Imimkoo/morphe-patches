# Ibrahim embedded AV1 decoder integration — YouTube 21.35.448

## Goal

Use the same app-bundled VideoLAN decoder stack used by Ibrahim Player, not Android's registered MediaCodec decoders. Keep YouTube's original audio, controls, playback state, and Ibrahim buffer UI. The decoder must be verifiably active, not merely listed or preferred.

## Source audit (2026-12-15)

The Ibrahim Player source in `Imimkoo/ibrahim-android-apps` identifies the player dependency as:

- `org.videolan.android:libvlc-all:3.7.8`
- `PlayerActivity.kt` creates `org.videolan.libvlc.LibVLC` and `MediaPlayer`.
- The player config currently passes `--avcodec-hw=any`, `--file-caching=450`, and `--network-caching=900`.
- The user's screenshot reports the active AV1 decoder as `dav1d AV1 decoder by VideoLAN`, with software decode.

This is the authoritative engine reference for the requested port. The prior Build 38 MediaCodec ordering experiment is not the requested solution.

## Important integration constraint

YouTube's current playback stack is ExoPlayer/Media3 and receives adaptive video/audio formats. LibVLC is a separate playback engine with its own demux, decoder, audio output, clock, and surface. Simply bundling the AAR or calling LibVLC beside ExoPlayer does not make ExoPlayer decode AV1 with dav1d.

The implementation must bridge the selected YouTube stream into the embedded VideoLAN runtime and preserve audio/video synchronization, seek, playback speed, buffering, subtitles, lifecycle, and the existing player UI. A direct handoff to LibVLC is only acceptable if it can retain YouTube's selected format, request headers, live/DASH/SABR behavior, and separate audio/video tracks; otherwise it must be rejected rather than silently degrading playback.

## Build and packaging constraints

- The upstream `libvlc-all:3.7.8` AAR is approximately 92.6 MB before ABI filtering. ARM64-only packaging and plugin/runtime dependencies must be measured before adding it to the MPP.
- Morphe extension APK packaging currently excludes `*.so`; the existing libass native-library resource task is a reference for how native payloads are separately carried in the patches bundle.
- Native loading must be tested in the final patched YouTube process. Merely compiling Java bindings or placing native files in the MPP is not sufficient.
- Preserve applicable VideoLAN/LibVLC and bundled codec notices and license terms.

## Required implementation stages

1. Inventory the exact ARM64 AAR contents: JNI libraries, VLC plugin modules, assets, transitive Java dependencies, and decoder identity. Record hashes and total compressed/uncompressed sizes.
2. Prove LibVLC can initialize from the patched app's private storage and decode a known AV1 sample to an Android Surface, without using the phone's MediaCodec AV1 decoder.
3. Capture the actual selected YouTube media source and determine whether the selected stream is a direct URL, DASH manifest, or SABR session, including required headers and audio/video separation.
4. Implement a controlled player handoff/bridge only for compatible AV1 sources; retain native YouTube playback for unsupported cases until full synchronization and feature parity are demonstrated.
5. Integrate play/pause, seek, speed, audio, subtitles, fullscreen, lifecycle, and Ibrahim buffer telemetry.
6. Add runtime telemetry that reports the actual LibVLC decoder module and confirms the active AV1 path is VideoLAN dav1d.
7. Build against the exact user-specified base MPP SHA-256 `23088557b306ea9197073f0976316b85d9cd7f88e48e948f48f839b9ff8f522f`, then run ARM64 packaging and playback tests. Do not label a build final until a real AV1 playback test passes.

## Non-goals

- Do not reorder or spoof Android MediaCodec decoders as a substitute.
- Do not display a hardcoded dav1d label.
- Do not remove YouTube's audio renderer or buffer controls.
- Do not silently fall back to the phone's AV1 decoder while reporting the embedded decoder as active.
