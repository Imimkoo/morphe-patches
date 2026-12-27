/*
 * Replaces the native YouTube Home feed section list with Ibrahim adult-provider cards.
 */
package app.morphe.patches.youtube.misc.adult

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addPatchInterface
import app.morphe.patches.youtube.misc.adult.ibrahimAdultPlatformPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.patches.youtube.video.series.NativeBrowseResponsePayloadFingerprint

private const val RESPONSE_INTERFACE =
    "Lapp/morphe/extension/youtube/patches/adult/AdultResponsePayloadInterface;"
private const val RESPONSE_BRIDGE =
    "Lapp/morphe/extension/youtube/patches/adult/AdultBrowseResponseBridge;->rewriteBrowse($RESPONSE_INTERFACE)V"

val ibrahimAdultBrowseFeedPatch = patch(
    name = "Ibrahim Adult: replace Home feed",
    description = "Replaces the selected native YouTube Home section with adult-provider video cards.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)
    dependsOn(ibrahimAdultPlatformPatch)

    execute {
        val fingerprint = NativeBrowseResponsePayloadFingerprint
        val payloadField = fingerprint.instructionMatches.first().fieldReference
        val writeMethod = fingerprint.method
        val responseClass = writeMethod.definingClass
        val mutableClass = mutableClassDefBy(responseClass)

        mutableClass.addPatchInterface(
            RESPONSE_INTERFACE,
            "patch_getAdultResponsePayload",
            """
                iget-object v0, p0, $payloadField
                return-object v0
            """
        )
        mutableClass.addPatchInterface(
            RESPONSE_INTERFACE,
            "patch_setAdultResponsePayload",
            """
                iput-object p1, p0, $payloadField
                return-void
            """
        )
        writeMethod.addInstructions(0, "invoke-static { p0 }, $RESPONSE_BRIDGE")
    }
}
