/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.patches.youtube.misc.ibrahim

import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.loadvideo.loadVideoHookPatch
import app.morphe.patches.youtube.misc.navigation.EXTENSION_BROWSE_PAGE_INTERFACE
import app.morphe.patches.youtube.misc.navigation.addBrowseViewHook
import app.morphe.patches.youtube.misc.navigation.browseIdHookPatch
import app.morphe.patches.youtube.misc.navigation.navigationBarHookPatch
import app.morphe.patches.youtube.misc.spoof.spoofVideoStreamsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE

private const val EXTENSION_CLASS =
    "Lapp/morphe/extension/youtube/patches/IbrahimUnifiedHomeFeed;"

/**
 * Replaces the regular YouTube Home content with the unified external video catalog.
 *
 * The first implementation uses a native Android view hosted by the existing Home browse
 * fragment. It keeps the normal YouTube navigation and player, and deliberately does not
 * modify non-Home browse pages or ordinary YouTube playback responses.
 */
val ibrahimUnifiedHomeFeedPatch = patch(
    name = "Ibrahim: Unified external Home feed",
    description = "Shows approved external video sources in the regular YouTube Home tab.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)

    dependsOn(
        sharedExtensionPatch,
        navigationBarHookPatch,
        browseIdHookPatch,
        spoofVideoStreamsPatch,
        loadVideoHookPatch,
    )

    execute {
        addBrowseViewHook(
            "$EXTENSION_CLASS->onBrowseView(" +
                    "$EXTENSION_BROWSE_PAGE_INTERFACE" +
                    "Landroid/view/View;)V"
        )
    }
}
