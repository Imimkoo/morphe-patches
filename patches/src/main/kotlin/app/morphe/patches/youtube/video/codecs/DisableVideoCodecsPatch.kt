/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * Original hard forked code:
 * https://github.com/ReVanced/revanced-patches/commit/724e6d61b2ecd868c1a9a37d465a688e83a74799
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.patches.youtube.video.codecs

import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.matchAllMethodIndicesForEach
import app.morphe.patches.shared.misc.settings.preference.SwitchPreference
import app.morphe.patches.shared.misc.settings.preference.noTitleUnsortedPreferenceCategory
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.settings.PreferenceScreen
import app.morphe.patches.youtube.misc.settings.settingsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

private const val EXTENSION_CLASS =
    "Lapp/morphe/extension/youtube/patches/DisableVideoCodecsPatch;"


val disableVideoCodecsPatch = patch(
    name = "HDR controls and software AV1 decoder preference",
    description = "Redirects AV1 MediaCodec creation to a software-only Android decoder when available. Other codecs retain their normal decoder path.",
) {
    dependsOn(
        sharedExtensionPatch,
        settingsPatch
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        PreferenceScreen.VIDEO.addPreferences(
            noTitleUnsortedPreferenceCategory(
                SwitchPreference("morphe_disable_hdr_video"),
                SwitchPreference("morphe_force_hdr_video", summary = true),
            )
        )

        CodecSupportCheckFingerprint.method.addInstructionsWithLabels(
            0,
            """
                invoke-static { p2 }, $EXTENSION_CLASS->getCodecSupportOverride(Ljava/lang/String;)I
                move-result v0
                if-ltz v0, :default
                return v0
                :default
                nop
            """
        )

        // Intercept the actual MediaCodec construction calls. For AV1, the extension
        // creates the exact software-only decoder by name and refuses hardware fallback.
        var mediaCodecCreationHookCount = 0
        MediaCodecCreateByCodecNameFingerprint.matchAllMethodIndicesForEach { index ->
            val register = when (val instruction = getInstruction<Instruction>(index)) {
                is FiveRegisterInstruction -> instruction.registerC
                is RegisterRangeInstruction -> instruction.startRegister
                else -> throw IllegalStateException("Unsupported MediaCodec call instruction: ${instruction.opcode}")
            }
            mediaCodecCreationHookCount++
            replaceInstruction(
                index,
                "invoke-static/range { v$register .. v$register }, $EXTENSION_CLASS->createByCodecName(Ljava/lang/String;)Landroid/media/MediaCodec;"
            )
        }

        MediaCodecCreateDecoderByTypeFingerprint.matchAllMethodIndicesForEach { index ->
            val register = when (val instruction = getInstruction<Instruction>(index)) {
                is FiveRegisterInstruction -> instruction.registerC
                is RegisterRangeInstruction -> instruction.startRegister
                else -> throw IllegalStateException("Unsupported MediaCodec call instruction: ${instruction.opcode}")
            }
            mediaCodecCreationHookCount++
            replaceInstruction(
                index,
                "invoke-static/range { v$register .. v$register }, $EXTENSION_CLASS->createDecoderByType(Ljava/lang/String;)Landroid/media/MediaCodec;"
            )
        }

        check(mediaCodecCreationHookCount > 0) {
            "Could not locate a MediaCodec decoder creation call in this YouTube version; refusing an AV1 patch without a real decoder hook."
        }

        // Capture the codec/MIME Android actually accepts during configure().
        // This is diagnostic-only: if a target player uses a wrapper with no direct call,
        // decoder creation redirection remains active and playback is not blocked.
        var mediaCodecConfigureHookCount = 0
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
                else -> throw IllegalStateException("Unsupported MediaCodec configure instruction: ${instruction.opcode}")
            }
            mediaCodecConfigureHookCount++
            replaceInstruction(index, replacement)
        }
        check(mediaCodecConfigureHookCount > 0) {
            "Could not locate a direct MediaCodec.configure() call; background video codec isolation cannot be guaranteed."
        }

        // Move the entire MediaCodecAdapter.release() call off ExoPlayer's playback thread.
        // AsyncMediaCodecAdapter.release() also shuts down its queueing and callback threads
        // and may call MediaCodec.stop() before release(); moving only MediaCodec.release()
        // does not protect the audio renderer from those earlier blocking operations.
        var mediaCodecAdapterReleaseHookCount = 0
        fun hookAdapterRelease(fingerprint: app.morphe.patcher.Fingerprint) {
            // YouTube 21.35.448 may bundle a relocated/obfuscated ExoPlayer adapter
            // rather than either public Media3 or legacy descriptor. A missing optional
            // adapter call site must not abort the whole patch: the direct MediaCodec
            // release hook below remains the compatibility fallback.
            runCatching {
                fingerprint.matchAllMethodIndicesForEach { index ->
                    val register = when (val instruction = getInstruction<Instruction>(index)) {
                        is FiveRegisterInstruction -> instruction.registerC
                        is RegisterRangeInstruction -> instruction.startRegister
                        else -> throw IllegalStateException(
                            "Unsupported MediaCodecAdapter.release instruction: ${instruction.opcode}"
                        )
                    }
                    mediaCodecAdapterReleaseHookCount++
                    replaceInstruction(
                        index,
                        "invoke-static/range { v$register .. v$register }, " +
                                "$EXTENSION_CLASS->releaseAdapter(Ljava/lang/Object;)V"
                    )
                }
            }
        }
        hookAdapterRelease(Media3MediaCodecAdapterReleaseFingerprint)
        hookAdapterRelease(LegacyMediaCodecAdapterReleaseFingerprint)
        // If neither public adapter signature exists, continue with the direct codec-release
        // hook below. It still moves AV1 codec teardown off the playback thread when foreground
        // shutdown is detected, without guessing at obfuscated adapter internals.

        // Release software AV1 decoders away from YouTube's playback thread when leaving foreground.
        var mediaCodecReleaseHookCount = 0
        MediaCodecReleaseFingerprint.matchAllMethodIndicesForEach { index ->
            val register = when (val instruction = getInstruction<Instruction>(index)) {
                is FiveRegisterInstruction -> instruction.registerC
                is RegisterRangeInstruction -> instruction.startRegister
                else -> return@matchAllMethodIndicesForEach
            }
            mediaCodecReleaseHookCount++
            replaceInstruction(
                index,
                "invoke-static/range { v$register .. v$register }, $EXTENSION_CLASS->release(Landroid/media/MediaCodec;)V"
            )
        }
        check(mediaCodecReleaseHookCount > 0) {
            "Could not locate a direct MediaCodec.release() call; asynchronous AV1 release cannot be guaranteed."
        }

        // Keep HDR capability handling independent of codec selection.
        HDRCapabilityFingerprint.matchAllMethodIndicesForEach { index ->
            val instruction = getInstruction<FiveRegisterInstruction>(index)
            val register = instruction.registerC

            replaceInstruction(
                index,
                "invoke-static/range { v$register .. v$register }, $EXTENSION_CLASS->" +
                        $$"overrideSupportedHdrTypes(Landroid/view/Display$HdrCapabilities;)[I"
            )
        }
    }
}
