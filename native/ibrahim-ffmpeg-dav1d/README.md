# Ibrahim Player FFmpeg-backed Media3 AV1 decoder

The JNI source in this directory implements the native methods already exposed by
YouTube 21.35.448's built-in androidx.media3.decoder.av1.Dav1dDecoder class.

The build workflow links this adapter against the exact ARM64 FFmpeg 9.0 ABI
libraries extracted from Ibrahim Player MPV 1.2.0 Build 85. The decoder is
selected explicitly by FFmpeg decoder name `libdav1d`. The patch replaces the
stock `libdav1dJNI.so` while retaining YouTube's own renderer and playback
pipeline.

No claim of successful playback should be made until the final patched app is
tested on a physical ARM64 device and the renderer reports frames successfully
rendered to its Surface.
