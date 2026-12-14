/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches/pull/4135
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.patches.youtube.layout.theme

import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.misc.playservice.is_21_30_or_greater
import app.morphe.patches.youtube.misc.playservice.versionCheckPatch
import app.morphe.util.ResourceGroup
import app.morphe.util.copyResources

/**
 * Adds the animations of the Morphe Glow 1 and 2 splash screen styles: the Morphe logo comes into
 * focus out of a glow. Each has a dark and a light theme animation.
 */
internal val glowMorpheAnimationResourcePatch = patch {
    // Legacy Morphe Rive artwork is intentionally not copied into Ibrahim builds.
    // The legacy splash choices are routed through the Ibrahim Lottie artwork.
    execute { }
}
