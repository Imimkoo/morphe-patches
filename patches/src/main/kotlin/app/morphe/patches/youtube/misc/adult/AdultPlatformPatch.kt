/*
 * Ibrahim adult-only external provider bridge.
 * Provider discovery and YouTube-native stream handoff are deliberately separate.
 */
package app.morphe.patches.youtube.misc.adult
import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.misc.spoof.spoofVideoStreamsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.patches.youtube.video.playerresponse.Hook
import app.morphe.patches.youtube.video.playerresponse.addPlayerResponseMethodHook
import app.morphe.patches.youtube.video.playerresponse.playerResponseMethodHookPatch
import app.morphe.patches.shared.misc.request.hookMediaRequest
import app.morphe.patches.youtube.misc.request.mediaRequestPatch

private const val PLAYER_BRIDGE =
    "Lapp/morphe/extension/youtube/patches/adult/AdultWatchResponseBridge;->rewrite([BLjava/lang/String;Z)[B"
private const val MEDIA_REQUEST_BRIDGE =
    "Lapp/morphe/extension/shared/adult/AdultMediaRequestBridge;->rewrite(Lapp/morphe/extension/shared/patches/MediaHttpRequest;Ljava/lang/Object;)Lapp/morphe/extension/shared/patches/MediaHttpRequest;"

val ibrahimAdultPlatformPatch = patch(
    name = "Ibrahim Adult: multi-source player foundation",
    description = "Adds the provider session bridge and native progressive/HLS/DASH stream mapping.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)
    dependsOn(spoofVideoStreamsPatch, mediaRequestPatch, playerResponseMethodHookPatch)
    execute {
        addPlayerResponseMethodHook(Hook.ProtoBufferParameterBeforeVideoId(PLAYER_BRIDGE))
        hookMediaRequest(MEDIA_REQUEST_BRIDGE, replacesRequest = true)
    }
}
