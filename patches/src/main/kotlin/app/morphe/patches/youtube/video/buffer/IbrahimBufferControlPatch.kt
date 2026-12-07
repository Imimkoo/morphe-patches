/*
 * Copyright 2026.
 * Minimal Ibrahim buffer-only patch.
 */
package app.morphe.patches.youtube.video.buffer

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.layout.player.buttons.addPlayerBottomButton
import app.morphe.patches.youtube.layout.player.buttons.playerOverlayButtonsHookPatch
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.util.findInstructionIndicesReversedOrThrow
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val IBRAHIM_BUFFER_CLASS =
    "Lapp/morphe/extension/youtube/videoplayer/IbrahimBufferOnlyButton;"

val ibrahimBufferControlPatch = patch(
    name = "Ibrahim: Buffer control",
    description = "Adds a minimal player buffer button and target/resume hysteresis controller."
) {
    dependsOn(
        sharedExtensionPatch,
        playerOverlayButtonsHookPatch
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        addPlayerBottomButton(IBRAHIM_BUFFER_CLASS)

        ShouldContinueLoadingFingerprint.let { fingerprint ->
            fingerprint.method.apply {
                findInstructionIndicesReversedOrThrow(
                    fieldAccess(fingerprint.instructionMatches.first().fieldReference)
                ).forEach { bufferedIndex ->
                    val register = getInstruction<TwoRegisterInstruction>(bufferedIndex).registerA
                    addInstructions(
                        bufferedIndex + 1,
                        """
                            invoke-static/range { v$register .. v${register + 1} }, $IBRAHIM_BUFFER_CLASS->applyBufferPolicy(J)J
                            move-result-wide v$register
                        """
                    )
                }
            }
        }
    }
}
