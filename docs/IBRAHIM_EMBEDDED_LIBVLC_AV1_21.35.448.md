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


## Completed binary audit (2026-12-15)

The exact Maven artifact used by Ibrahim Player was downloaded and inspected in GitHub Actions:

- Coordinate: `org.videolan.android:libvlc-all:3.7.8`
- AAR size: 92,582,960 bytes.
- AAR SHA-256: `ee3392ee90b8dc36bee683191aed1c77a250e8329b8688630d05f8f9486ed726`.
- ARM64 `libvlc.so`: 45,875,392 bytes.
- ARM64 `libvlcjni.so`: 101,104 bytes.
- ARM64 `libc++_shared.so`: 9,290,184 bytes.
- The AAR does **not** ship a separate `libdav1d.so`. The dav1d implementation is linked into `libvlc.so`.
- ELF symbol inspection confirms that `libvlc.so` exports `dav1d_open`, `dav1d_send_data`, `dav1d_get_picture`, and `dav1d_version` as global functions.
- `libvlcjni.so` has a dynamic dependency on `libvlc.so`; `libvlc.so` depends on Android system libraries and `libc++_shared.so`.

The audit workflow succeeded:
https://github.com/Imimkoo/morphe-patches/actions/runs/49643642572

The complete audit artifact is named `Ibrahim-LibVLC-3.7.8-ARM64-Audit`.

## Packaging work started

- Added LibVLC 3.7.8 Java API dependency to the YouTube extension.
- Added an ARM64-only extraction task for the three native libraries.
- Added a patch-time resource copier that injects those libraries into the target APK only when the target contains ARM64 native code.
- Removed the previous hook that reordered the phone's MediaCodec decoders in the AV1 path.


## Extension packaging verification (2026-12-15)

The release extension APK initially omitted LibVLC Java classes even though the dependency resolved, because the global extension ProGuard rules retain only the Morphe namespace. Added an explicit keep rule for `org.videolan.**`.

A subsequent release APK inspection passed:

- `org.videolan.libvlc.LibVLC` and its related Java API classes are present in `classes.dex`.
- Native `.so` files are intentionally absent from the extension APK; they are injected into the patched YouTube host by the MPP resource bundle.
- The extension release APK assembles successfully.
- Diagnostic build: https://github.com/Imimkoo/morphe-patches/actions/runs/49650231709
- Diagnostic artifact: `Ibrahim-YouTube-Extension-Diagnostic`.

This closes the Java API packaging gap only. It does not yet initialize LibVLC in the playback path or decode YouTube AV1 streams.

## Remaining integration gate

The next implementation must establish a safe way to pass the selected YouTube AV1 media to LibVLC or to a dav1d-backed Media3 renderer. Do not call LibVLC's native loader automatically during player initialization until the process-level native library path and lifecycle are tested; LibVLC 3.7.8's loader can terminate the process if a required native library fails to load.

A real playback implementation must also preserve YouTube's authenticated request headers, selected adaptive format, audio track, SABR/DASH behavior, seek, playback rate, surface lifecycle, and the existing buffer UI. No decoder-active label is valid until runtime telemetry confirms the actual VideoLAN dav1d decoder.


## Source-level playback-path audit (2026-12-15, continued)

A source audit of the 21.35.448 patch branch confirms the current implementation has **not** replaced or extended the video renderer:

- `ExoPlayerImplConstructorFingerprint` matches the constructor of the existing Media3 player. The current `initializeExoPlayer` hook stores an `ExoPlayerInterface` used for playback-parameter/speed control; it does not expose or replace the renderer list.
- `PlayerResponseMethodHookPatch` receives the player-response protobuf and video/playlist identifiers. It is not itself a callback for decoded video samples or a Media3 `SampleStream`.
- The stream-spoofing implementation separately handles Innertube player responses and `googlevideo.com/videoplayback` request/response processing, including range transfers and SABR/UMP handling. This is useful for diagnostics, but bypassing that transport would risk breaking the existing stream session.
- The Ibrahim Player reference creates a standalone `LibVLC` + `MediaPlayer` and attaches a `VLCVideoLayout`. It is a complete independent playback pipeline, not a drop-in ExoPlayer decoder. Its `--avcodec-hw=any` option allows VLC's own hardware/software selection; the user's observed dav1d report is the evidence that the software AV1 path was active in that tested playback.

### Architecture decision

The audited `libvlc-all:3.7.8` ARM64 binary exports the public dav1d C API functions used by AndroidX Media3's JNI adapter. Its embedded dav1d reports version `1.5.4` and API major `7`; these match the headers pinned from the VideoLAN dav1d `1.5.4` source tag. The JNI integration therefore uses the public, version-matched API rather than guessing internal struct layouts.

The selected design is a custom Media3 AV1 renderer backed by the upstream AndroidX JNI adapter, dynamically linked against the exact `libvlc.so` already packaged from Ibrahim Player. The JNI adapter consumes AV1 elementary samples delivered by Media3; it does not download or independently open YouTube URLs. ExoPlayer remains responsible for the selected video stream, audio renderer, timeline, seek position, playback controls and LoadControl/buffer policy.

The native build must fail unless every dav1d symbol required by the JNI adapter is exported by that AAR, the headers report API major 7, and the resulting `libdav1dJNI.so` has a dynamic dependency on `libvlc.so`. A full LibVLC player handoff is not used.

### Concrete next implementation gates

1. Pin the dav1d source revision/version used by the VideoLAN 3.7.8 Android build from the matching VLC Android build metadata. Build it as ARM64 `libdav1d.so` with NDK and retain the upstream license/notices.
2. Add a JNI decoder module with explicit create/decode/flush/close calls. Feed it AV1 access units from a test vector first; verify timestamps, output pixel format, 8/10-bit output, and repeated flush/seek cycles.
3. Add instrumentation tests on API 34/ARM64 for decode throughput and memory. A software AV1 decoder must sustain the user's target resolution/frame rate and 2x speed before it is selected.
4. Only then patch Media3 renderer creation in YouTube 21.35.448 to route AV1 samples to the custom decoder, leaving audio and buffer/load control untouched.
5. Add runtime evidence from the JNI decoder itself (decoder build/version, decoded frame count, output size, elapsed decode time). Do not infer decoder identity from codec MIME type or the mere presence of libraries.

### Build status clarification

The MPP artifact from verification run 49650231755 was built successfully from the user's exact base digest, and the source tests passed. It contains the packaging work and branding changes, but **it is not an AV1-decoder-enabled release**. It must not be installed as the promised decoder integration.

## Renderer integration state

The patch now hooks the actual ExoPlayer renderer-array creation call instead of searching for an unobfuscated `DefaultRenderersFactory` class. It inserts the custom dav1d renderer immediately before YouTube's existing platform video renderer and leaves the existing audio renderer and buffer/load-control path in place.

The Java bridge returns the original renderer array when the JNI library is unavailable or the host Media3 ABI cannot be used. Runtime counters are advanced only after a dav1d decoder is created and a decoded frame is successfully rendered to the player's output Surface. This separates a renderer that is merely packaged or loadable from one actually processing video.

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


## Direct VideoLAN linkage build (2026-12-16)

The verification workflow extracts the exact ARM64 `libvlc.so` from `org.videolan.android:libvlc-all:3.7.8`, checks the AAR SHA-256 against the prior binary audit, and verifies the public dav1d API exports used by the AndroidX Media3 JNI source. It obtains the matching VideoLAN dav1d 1.5.4 headers and links `libdav1dJNI.so` against the packaged `libvlc.so` instead of statically building a second dav1d copy.

The build is required to produce a `DT_NEEDED` entry for `libvlc.so` and reject unresolved native symbols. This links Media3's decoder adapter to the same embedded VideoLAN dav1d binary that Ibrahim Player ships. CI success validates the native link and MPP packaging; actual YouTube playback still requires a device test showing the `DAV1D ACTIVE` status and a rising rendered-frame counter on an AV1 stream.
