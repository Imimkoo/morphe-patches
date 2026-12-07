# Ibrahim Lightweight YouTube — implementation requirements

Target branch: `ibrahim/lightweight-buffer-audio`

## Product scope
- Base app: ARM64 YouTube, based on a stock APK whose SHA-256 is verified before patching.
- Keep the app lean: do not inject AV1/dav1d/libvpx decoder libraries, do not enable codec spoofing, and do not include the Ibrahim universal codec panel or diagnostic/codec inventory features.
- Keep only a minimal Ibrahim player control for forward-buffer target/resume hysteresis. The panel must contain buffer controls only.
- Enable background audio playback. The desired data-saving behavior is audio-only while the app is backgrounded or the screen is locked, then restore normal video playback/quality when foregrounded. Do not claim this is implemented until the patch demonstrably switches to an audio-only stream and restores video on resume; ordinary background-playback permission alone is not proof.
- Preserve standard YouTube quality selection in foreground.

## Privacy and supply-chain requirements
- No analytics, telemetry, crash-upload, ad SDK, remote configuration, proxy, VPN, or custom data collection added by this fork.
- No diagnostic report collection, device inventory, clipboard access, or periodic polling in the Ibrahim buffer control.
- Any external network destinations added by the fork must be documented and limited to services necessary for YouTube/GmsCore functionality.
- Pin build-tool dependencies to immutable release tags or commit SHAs; verify downloaded APKs and build tools with SHA-256.
- Use least-privilege GitHub Actions permissions. Never expose signing keys or credentials in logs or artifacts.
- Publish APK SHA-256, source APK SHA-256, patch selection manifest, and signing-certificate fingerprint with every build.

## Acceptance checks
1. APK is ARM64 and installs on Android 14 / OPPO Reno 8 Z.
2. APK contains no injected `libdav1dJNI.so`, `libvpxV2JNI.so`, or `libvpx.so` beyond anything already present in the verified stock APK.
3. No Ibrahim codec menu, AV1 probe, codec scan, or diagnostic-report feature is present.
4. The only Ibrahim player UI is the buffer control.
5. Buffer target/resume behavior is tested at several thresholds and does not permanently stall playback.
6. Screen-off/background mode is verified to use audio-only media (or a measured lowest-data stream) and returns to the prior video quality on foreground; if that cannot be verified, the feature must be labelled as background audio only, not as a guaranteed bandwidth-saving mode.
7. Review manifest permissions, embedded SDKs, strings, network endpoints, and generated APK contents before release.
8. No release is called complete until the build succeeds and the APK passes static checks and device installation/playback tests.
