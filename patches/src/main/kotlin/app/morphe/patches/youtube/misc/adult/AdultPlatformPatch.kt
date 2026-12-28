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
import app.morphe.patches.youtube.video.playerresponse.Hook
import app.morphe.patches.youtube.video.playerresponse.addPlayerResponseMethodHook
import app.morphe.patches.youtube.video.playerresponse.playerResponseMethodHookPatch

private const val MEDIA_REQUEST_BRIDGE =
    "Lapp/morphe/extension/shared/adult/AdultMediaRequestBridge;->rewrite"

private const val PLAYER_RESPONSE_BRIDGE =
    "Lapp/morphe/extension/youtube/patches/adult/AdultWatchResponseBridge;->rewrite"

val ibrahimAdultPlatformPatch = patch(
    name = "Ibrahim Adult: multi-source player foundation",
    description = "Adds the provider session bridge and native progressive/HLS/DASH stream mapping.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)
    // The response hook is validated against YouTube 21.35.448's real 16-parameter layout.
    // Its temporary-register allocator preserves p-registers and handles both static and
    // instance methods, avoiding the old fixed-v-register VerifyError.
    dependsOn(spoofVideoStreamsPatch, mediaRequestPatch, playerResponseMethodHookPatch)
    execute {
        addPlayerResponseMethodHook(
            Hook.ProtoBufferParameterBeforeVideoId(
                "$PLAYER_RESPONSE_BRIDGE([BLjava/lang/String;Z)[B"
            )
        )
        hookMediaRequest(MEDIA_REQUEST_BRIDGE, replacesRequest = true)
    }
}
