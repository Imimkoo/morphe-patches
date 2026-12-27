# Ibrahim Buffer MPP

A separate Morphe-compatible patch bundle for **one feature only**: Ibrahim's native YouTube forward-buffer controller.

## Included
- Ibrahim Buffer Control patch.
- A compact in-player Ibrahim entry point.
- Target and resume thresholds with hysteresis.
- Preference persistence across app restarts.
- The existing YouTube player and selected video format remain in use.

## Not included
- No ad-blocking patch.
- No AV1 decoder, codec forcing, stream spoofing, or audio/video player replacement.
- No extra YouTube UI patches beyond the buffer entry point.

## Compatibility
- Package: `com.google.android.youtube`
- Declared experimental target: YouTube `21.35.448`
- Minimum Android API: 29

The 21.35.448 fingerprint target is marked experimental because it has not yet been applied to and exercised against that exact APK in an on-device test.
- Patcher dependency: 2.6.0

The CI workflow validates that the MPP is a readable archive and checks its manifest. This is a build check, not a substitute for applying the patch to the exact APK and testing playback on a device. Do not assume compatibility with other YouTube versions until their fingerprints have been verified.

## Install alongside Morphe
1. Keep the official Morphe Patches source for all the official features.
2. Add this MPP as a separate local patch source in Morphe Manager.
3. Select **Ibrahim Buffer Control** from this bundle.
4. Disable the official **Playback buffer** patch in the official bundle. Both modify YouTube's load-control method; applying both together is not supported.
5. Keep the remaining official patches enabled as needed.

A newer official Morphe MPP can be added without rebuilding this bundle, as long as the YouTube version and the buffer patch fingerprints remain compatible.
