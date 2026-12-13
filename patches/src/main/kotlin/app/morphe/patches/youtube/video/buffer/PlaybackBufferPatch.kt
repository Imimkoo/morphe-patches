/*
 * Copyright 2026 Morphe.
 * See the included NOTICE file for license and attribution details.
 */
package app.morphe.patches.youtube.video.buffer

import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE

/**
 * Legacy compatibility entry. The custom buffer override is intentionally disabled.
 * YouTube/ExoPlayer retain their native load-control and buffering behavior.
 */
val playbackBufferPatch = patch(
    name = "Ibrahim smart playback buffer (native mode)",
    description = "Disabled. Uses YouTube's native load-control and buffer policy."
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)
    execute { }
}
