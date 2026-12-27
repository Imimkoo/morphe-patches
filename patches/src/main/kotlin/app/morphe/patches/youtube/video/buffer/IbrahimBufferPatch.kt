/*
 * Ibrahim Buffer is a clean implementation for Morphe Patches 2.8.0.
 * It intentionally does not reuse Morphe's old Playback buffer patch.
 */

package app.morphe.patches.youtube.video.buffer

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.layout.player.buttons.addPlayerBottomButton
import app.morphe.patches.youtube.layout.player.buttons.playerOverlayButtonsHookPatch
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.util.findInstructionIndicesReversedOrThrow
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val BUFFER_CONTROLLER_CLASS =
    "Lapp/morphe/extension/youtube/videoplayer/IbrahimBufferController;"
private const val BUFFER_BUTTON_CLASS =
    "Lapp/morphe/extension/youtube/videoplayer/IbrahimBufferButton;"

/**
 * The current YouTube load-control method. Only the measured forward-buffer duration is intercepted.
 * There is deliberately no onTracksSelected or byte-limit hook.
 */
internal object IbrahimShouldContinueLoadingFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "Z",
    parameters = listOf("L"),
    filters = listOf(
        fieldAccess(opcode = Opcode.IGET_WIDE, type = "J"),
        opcode(Opcode.CMP_LONG, location = MatchAfterWithin(3)),
        literal(120000),
        literal(15000L)
    )
)

val ibrahimBufferPatch = patch(
    name = "Ibrahim Buffer",
    description = "Adds a compact live buffer readout and two controls for forward buffer and resume thresholds."
) {
    dependsOn(
        sharedExtensionPatch,
        playerOverlayButtonsHookPatch
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        IbrahimShouldContinueLoadingFingerprint.let { fingerprint ->
            fingerprint.method.apply {
                findInstructionIndicesReversedOrThrow(
                    fieldAccess(fingerprint.instructionMatches.first().fieldReference)
                ).forEach { bufferedIndex ->
                    val register = getInstruction<TwoRegisterInstruction>(bufferedIndex).registerA
                    addInstructions(
                        bufferedIndex + 1,
                        """
                            invoke-static { p0, v$register, v${register + 1} }, $BUFFER_CONTROLLER_CLASS->apply(Ljava/lang/Object;J)J
                            move-result-wide v$register
                        """
                    )
                }
            }
        }

        // The button uses Morphe's own bottom-player-button host to inherit its exact size and style.
        addPlayerBottomButton(BUFFER_BUTTON_CLASS)
    }
}
