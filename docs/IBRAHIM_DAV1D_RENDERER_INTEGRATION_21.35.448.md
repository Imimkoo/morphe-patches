# Ibrahim AV1 Software Renderer Integration (YouTube 21.35.448)

This integration adds the AndroidX Media3 1.11.0 dav1d video renderer to the YouTube extension.

## Playback path

- `Libdav1dVideoRenderer` is compiled into the YouTube extension from the Apache-2.0 AndroidX Media source at tag `1.11.0`.
- The renderer accepts AV1 video formats when the native dav1d library is available and the format is not DRM-encrypted.
- `DefaultRenderersFactory.buildVideoRenderers` is patched to use `EXTENSION_RENDERER_MODE_PREFER` (2), placing the software AV1 renderer ahead of the platform MediaCodec video renderer.
- The native `dav1dJNI` bridge is built for ARM64 from the same AndroidX Media 1.11.0 JNI sources, against VideoLAN dav1d 1.5.4, and packaged as `lib/arm64-v8a/libdav1dJNI.so` in the target APK.
- The original Ibrahim LibVLC ARM64 payload remains packaged as before. The Media3 renderer uses the bundled `dav1dJNI` entry point directly; it does not call undocumented internal LibVLC symbols.

## Build requirements

The official GitHub Actions workflow installs Android NDK r27.2.12479018, builds dav1d 1.5.4 with the Media3 1.11.0 cross-build script, compiles `dav1dJNI`, and places the ARM64 library under the generated patch resources before building the MPP.

The extension compiles against Media3 1.11.0 APIs as compile-only dependencies. This avoids bundling duplicate copies of Media3 classes already supplied by the YouTube host.

## Verification limits

A successful MPP build verifies that Java renderer classes and the native ARM64 library are packaged. It does not prove a particular YouTube response actually contains AV1 or that playback is selecting the renderer on a device. Runtime confirmation requires an AV1 stream and a player/decoder trace showing `Libdav1dVideoRenderer` / `libdav1d` active. DRM-encrypted AV1 streams are not supported by this renderer.
