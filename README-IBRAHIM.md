# Ibrahim Morphe Patches

A clean fork of the official Morphe Patches **2.8.0** source, with one additional patch:
**Ibrahim Buffer**.

## Scope
- Official Morphe patches are retained from the 2.8.0 upstream commit.
- The old Morphe `Playback buffer` patch and its runtime class are removed to avoid a second, conflicting buffer controller.
- A new Ibrahim patch adds one compact text button to the native YouTube player controls.
- The button displays the measured forward buffer in seconds (for example `8ث`).
- Tapping it opens only two sliders: forward-buffer target and resume threshold.
- The implementation intercepts only YouTube's measured buffered-ahead duration. It does not modify codecs, stream formats, audio, player implementation, byte limits, memory limits or cache storage.
- The MPP bundle metadata is branded **Ibrahim Morphe Patches**.

## Buffer behavior
The controller uses a per-load-control hysteresis state:
- Pause requesting additional media at the configured forward-buffer target.
- Keep requesting paused while the buffer drains.
- Resume requesting media at or below the configured resume threshold.

The initial values are 12 seconds forward and 6 seconds resume. The available ranges are 1–120 seconds and 0–(forward target minus 1) seconds.

## Build
The GitHub Actions workflow builds the MPP from this branch and runs policy tests. It verifies the MPP archive and manifest before uploading the artifact.

## Compatibility
The patch inherits the current YouTube compatibility targets declared by Morphe 2.8.0. Fingerprint matching still must be verified against each exact YouTube APK before using the corresponding target. A successful MPP build does not prove that patch application or on-device behavior passed.
