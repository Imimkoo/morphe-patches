/*
 * Copyright 2026 Morphe.
 * Read-only codec observation for Ibrahim's player HUD.
 */

package app.morphe.patches.youtube.video.codecs

import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.matchAllMethodIndicesForEach
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

private const val EXTENSION_CLASS =
    "Lapp/morphe/extension/youtube/patches/DisableVideoCodecsPatch;"

/**
 * Observes the MIME type and decoder YouTube actually configures.
 * Decoder choice, format availability, HDR capability and release remain native.
 */
val disableVideoCodecsPatch = patch(
    name = "Ibrahim codec information",
    description = "Reads the active codec for the player HUD without changing YouTube's codec selection."
) {
    dependsOn(sharedExtensionPatch)

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        var configureHookCount = 0
        MediaCodecConfigureFingerprint.matchAllMethodIndicesForEach { index ->
            val instruction = getInstruction<Instruction>(index)
            val replacement = when (instruction) {
                is FiveRegisterInstruction ->
                    "invoke-static { v${instruction.registerC}, v${instruction.registerD}, " +
                            "v${instruction.registerE}, v${instruction.registerF}, v${instruction.registerG} }, " +
                            "$EXTENSION_CLASS->configure(Landroid/media/MediaCodec;Landroid/media/MediaFormat;" +
                            "Landroid/view/Surface;Landroid/media/MediaCrypto;I)V"
                is RegisterRangeInstruction -> {
                    val startRegister = instruction.startRegister
                    "invoke-static/range { v$startRegister .. v${startRegister + 4} }, " +
                            "$EXTENSION_CLASS->configure(Landroid/media/MediaCodec;Landroid/media/MediaFormat;" +
                            "Landroid/view/Surface;Landroid/media/MediaCrypto;I)V"
                }
                else -> throw IllegalStateException(
                    "Unsupported MediaCodec.configure instruction: ${instruction.opcode}"
                )
            }
            configureHookCount++
            replaceInstruction(index, replacement)
        }

        check(configureHookCount > 0) {
            "Could not locate MediaCodec.configure(); refusing to build a codec HUD without real codec telemetry."
        }
    }
}
