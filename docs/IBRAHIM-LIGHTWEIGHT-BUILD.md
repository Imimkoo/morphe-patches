# Ibrahim lightweight YouTube build

## Target
A lightweight ARM64 YouTube APK for Android 14 with a single in-player buffer control.

## Included
- Ibrahim buffer button inside the existing player controls row.
- Adjustable forward-buffer target and resume threshold.
- Default target/resume: 3 seconds / 2 seconds.
- GmsCore compatibility so MicroG RE can provide Google account services.
- Background playback restriction patch, where compatible with the chosen YouTube version.

## Excluded
- Ibrahim universal codec menu and codec spoofing.
- AV1/dav1d-specific custom patches and injected decoder libraries.
- Device inventory, diagnostic reports, clipboard collection, periodic monitoring.
- Custom analytics, telemetry, ad SDKs, remote config, proxy, or VPN components.

## Important limits
MicroG RE is an Android package with its own package identity. A single downloadable ZIP may contain YouTube and MicroG, but that does not merge MicroG into the YouTube APK. Audio-only background stream switching is not implemented by the ordinary background-playback patch; do not claim data savings until the selected stream is proven to be audio-only and measured.

## Release checks
- Run repository tests and build the MPP.
- Patch a verified stock ARM64 YouTube APK and verify its SHA-256 before patching.
- Verify only the buffer UI is injected and no Ibrahim codec/diagnostic classes are present.
- Verify GmsCore sign-in and background playback.
- Inspect manifest permissions, bundled native libraries, dependencies, and added network endpoints.
- Publish APK and archive SHA-256 values.
- Do not label the APK complete until it installs and passes playback tests on Android 14 ARM64.
