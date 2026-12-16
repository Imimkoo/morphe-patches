# Ibrahim AV1 Decoder Integration (YouTube 21.35.448)

YouTube 21.35.448 already ships the Media3 1.11.0 software AV1 path:

- androidx.media3.decoder.av1.Libdav1dVideoRenderer
- androidx.media3.decoder.av1.Dav1dDecoder
- androidx.media3.decoder.av1.Dav1dLibrary
- lib/arm64-v8a/libdav1dJNI.so

The stock renderer and decoder classes are reused. The patch does not add a second renderer, duplicate Media3 decoder classes, or search for an obfuscated RenderersFactory.createRenderers() method. This avoids duplicate class definitions and avoids relying on a factory signature that is not present in the target DEX.

## Playback path

1. YouTube's existing Libdav1dVideoRenderer recognizes AV1 when Dav1dLibrary.isAvailable() returns true.
2. The existing Dav1dDecoder loads the native library named dav1dJNI.
3. The patch replaces the ARM64 libdav1dJNI.so with the Media3 1.11.0 JNI adapter built against VideoLAN dav1d 1.5.4.
4. The adapter resolves the VideoLAN dav1d API symbols from Ibrahim Player's bundled libvlc.so, which is packaged alongside the JNI library.

The decode path is therefore YouTube's app-bundled Media3 dav1d software decoder backed by Ibrahim Player's VideoLAN runtime. It does not use Android's MediaCodec AV1 decoder.

## Build requirements

The GitHub Actions workflow downloads the exact Ibrahim LibVLC 3.7.8 ARM64 runtime from a pinned, previously verified build artifact. It verifies the artifact SHA-256, checks that libvlc.so exports the required dav1d 1.5.4 API symbols (API major 7), builds the Media3 1.11.0 JNI adapter for ARM64, and verifies that libdav1dJNI.so has a dynamic dependency on libvlc.so.

The patch packages the generated libdav1dJNI.so and Ibrahim's native LibVLC payload into the MPP. The stock Java renderer classes remain owned by YouTube and are not copied into the extension.

## Verification limits

A successful MPP build verifies the native binary architecture, required shared-library dependency, patch bundle contents, and project tests. It does not prove that a particular playback session received an AV1 stream or that the decoder rendered frames on a device. Runtime confirmation requires an AV1 stream and a decoder trace showing libdav1d active. DRM-encrypted AV1 streams remain unsupported by the Media3 dav1d renderer.
