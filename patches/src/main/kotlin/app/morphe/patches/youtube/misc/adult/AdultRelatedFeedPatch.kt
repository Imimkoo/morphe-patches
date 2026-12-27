/*
 * Replaces only the related-items list in the native YouTube watch-next response.
 */
package app.morphe.patches.youtube.misc.adult

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.youtube.misc.adult.ibrahimAdultPlatformPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.patches.youtube.shared.WatchNextResponseParserFingerprint
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val RELATED_RESPONSE_BRIDGE =
    "Lapp/morphe/extension/youtube/patches/adult/AdultNextResponseBridge;->rewrite(Ljava/util/List;)Ljava/util/List;"

/**
 * Routes the parsed list through a temporary register so high-numbered DEX return registers
 * never appear directly in the compact invoke-static register list.
 */
internal fun relatedResponseHookInstructions(resultRegister: Int) = """
    move-object t0, v$resultRegister
    invoke-static { t0 }, $RELATED_RESPONSE_BRIDGE
    move-result-object t0
    move-object v$resultRegister, t0
"""

val ibrahimAdultRelatedFeedPatch = patch(
    name = "Ibrahim Adult: replace related videos",
    description = "Replaces the watch page related-items section with native YouTube cards from Ibrahim providers.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)
    dependsOn(ibrahimAdultPlatformPatch)

    execute {
        // Other patches inspect this shared fingerprint. Re-resolve it before changing the method.
        val fingerprint = WatchNextResponseParserFingerprint
        fingerprint.clearMatch()
        val method = fingerprint.method

        val returnIndexes = method.instructions.withIndex()
            .filter { it.value.opcode == Opcode.RETURN_OBJECT }
            .map { it.index }
            .asReversed()

        if (returnIndexes.isEmpty()) {
            throw PatchException("Could not find a return-object instruction in the watch-next response parser.")
        }

        // Work backwards because each insertion shifts instructions after the current index.
        returnIndexes.forEach { index ->
            val resultRegister = (method.instructions[index] as OneRegisterInstruction).registerA
            method.addInstructions(
                index,
                relatedResponseHookInstructions(resultRegister)
            )
        }
    }
}
