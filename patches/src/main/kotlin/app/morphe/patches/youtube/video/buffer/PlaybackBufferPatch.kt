/*
 * Copyright 2026 Morphe.
 * Read-only telemetry for Ibrahim's player overlay.
 */

package app.morphe.patches.youtube.video.buffer

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.layout.player.buttons.addPlayerBottomButton
import app.morphe.patches.youtube.layout.player.buttons.playerOverlayButtonsHookPatch
import app.morphe.patches.youtube.video.information.videoInformationPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.util.findInstructionIndicesReversedOrThrow
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val PLAYBACK_BUFFER_CLASS_DESCRIPTOR =
    "Lapp/morphe/extension/youtube/patches/PlaybackBufferPatch;"

val playbackBufferPatch = patch(
    name = "Ibrahim player HUD",
    description = "Displays read-only codec and buffer telemetry in the player; YouTube retains full playback control."
) {
    dependsOn(sharedExtensionPatch, videoInformationPatch, playerOverlayButtonsHookPatch)

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        addPlayerBottomButton("Lapp/morphe/extension/youtube/videoplayer/IbrahimVideoControlButton;")

        ShouldContinueLoadingFingerprint.let {
            it.method.apply {
                findInstructionIndicesReversedOrThrow(
                    fieldAccess(it.instructionMatches.first().fieldReference)
                ).forEach { bufferedIndex ->
                    val register = getInstruction<TwoRegisterInstruction>(bufferedIndex).registerA

                    addInstructions(
                        bufferedIndex + 1,
                        """
                            invoke-static/range { v$register .. v${register + 1} }, $PLAYBACK_BUFFER_CLASS_DESCRIPTOR->observeBufferedDurationUs(J)J
                            move-result-wide v$register
                        """
                    )
                }
            }
        }
    }
}
