/*
 * Ibrahim adult-only external provider bridge.
 * Provider discovery and YouTube-native stream handoff are deliberately separate.
 */
package app.morphe.patches.youtube.misc.adult
import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.misc.spoof.spoofVideoStreamsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.patches.shared.misc.request.hookMediaRequest
import app.morphe.patches.youtube.misc.request.mediaRequestPatch

private const val MEDIA_REQUEST_BRIDGE =
    "Lapp/morphe/extension/shared/adult/AdultMediaRequestBridge;->rewrite"

val ibrahimAdultPlatformPatch = patch(
    name = "Ibrahim Adult: multi-source player foundation",
    description = "Adds the provider session bridge and native progressive/HLS/DASH stream mapping.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)
    // Keep the player-response rewrite detached until its DEX parameter/register mapping is
    // verified on the exact YouTube 21.35.448 target. The previous injected hook caused a
    // startup VerifyError on real ARM64 devices before MainActivity could finish launching.
    dependsOn(spoofVideoStreamsPatch, mediaRequestPatch)
    execute {
        hookMediaRequest(MEDIA_REQUEST_BRIDGE, replacesRequest = true)
    }
}
