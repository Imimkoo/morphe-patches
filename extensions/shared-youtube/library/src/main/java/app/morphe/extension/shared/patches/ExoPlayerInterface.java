package app.morphe.extension.shared.patches;

/**
 * Interface to use obfuscated methods.
 */
public interface ExoPlayerInterface {
    // Method is added during patching.
    void patch_setPlaybackParameters(float speed, float pitch);

    /** Disables only video track selection; audio selection remains unchanged. */
    void patch_setVideoTrackDisabled(boolean disabled);

    /** Reads the native ExoPlayer play intent without inspecting stale UI state. */
    boolean patch_getPlayWhenReady();
}
