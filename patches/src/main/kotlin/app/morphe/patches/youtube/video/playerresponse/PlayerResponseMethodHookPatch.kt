/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * Original hard forked code:
 * https://github.com/ReVanced/revanced-patches/commit/724e6d61b2ecd868c1a9a37d465a688e83a74799
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to Morphe contributions.
 */

package app.morphe.patches.youtube.video.playerresponse

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.playservice.is_20_46_or_greater
import app.morphe.patches.youtube.misc.playservice.versionCheckPatch
import java.lang.ref.WeakReference

private val hooks = mutableSetOf<Hook>()

fun addPlayerResponseMethodHook(hook: Hook) {
    hooks += hook
}

// Parameter registers include p0 for the receiver; the first declared argument is p1.
private const val PARAMETER_VIDEO_ID = 1
private const val PARAMETER_PROTO_BUFFER = 2
private const val PARAMETER_PLAYLIST_ID = 4
private var parameterIsShortAndOpeningOrPlaying = -1

private lateinit var playerResponseMethodRef : WeakReference<MutableMethod>

/*
 * Never borrow v0-v3 for hook arguments. In methods with a large parameter list those registers
 * can be live locals (or overlap the receiver when the method has few locals). The patcher's
 * temporary-register allocator chooses registers that are free at the insertion point and adds
 * registers when needed, while preserving the types of each argument.
 */
internal fun protoBufferHookInstructions(methodDescriptor: String, playbackStateParameter: Int) = """
    move-object t0, p$PARAMETER_PROTO_BUFFER
    move-object t1, p$PARAMETER_VIDEO_ID
    move t2, p$playbackStateParameter
    invoke-static { t0, t1, t2 }, $methodDescriptor
    move-result-object t0
    move-object p$PARAMETER_PROTO_BUFFER, t0
"""

internal fun videoIdHookInstructions(methodDescriptor: String, playbackStateParameter: Int) = """
    move-object t0, p$PARAMETER_VIDEO_ID
    move t1, p$playbackStateParameter
    invoke-static { t0, t1 }, $methodDescriptor
"""

internal fun playlistIdHookInstructions(methodDescriptor: String, playbackStateParameter: Int) = """
    move-object t0, p$PARAMETER_PLAYLIST_ID
    move t1, p$playbackStateParameter
    invoke-static { t0, t1 }, $methodDescriptor
"""

/**
 * Validates the 1-based argument positions used by the injected player-response hook.
 * The receiver is not part of parameterTypes. Keeping this check pure makes the
 * String/byte[] register mapping regression-testable without an APK fixture.
 */
internal fun validatePlayerResponseParameters(
    parameterTypes: List<String>,
    videoIdParameter: Int,
    protoBufferParameter: Int,
    playlistIdParameter: Int,
    playbackStateParameter: Int
) {
    if (parameterTypes.getOrNull(videoIdParameter - 1) != "Ljava/lang/String;") {
        throw PatchException("Unexpected video ID parameter in player response method.")
    }
    if (parameterTypes.getOrNull(protoBufferParameter - 1) != "[B") {
        throw PatchException("Unexpected protobuf byte-array parameter in player response method.")
    }
    if (parameterTypes.getOrNull(playlistIdParameter - 1) != "Ljava/lang/String;") {
        throw PatchException("Unexpected playlist ID parameter in player response method.")
    }
    if (parameterTypes.getOrNull(playbackStateParameter - 1) != "Z") {
        throw PatchException("Unexpected playback-state parameter in player response method.")
    }
}

val playerResponseMethodHookPatch = patch {
    dependsOn(
        sharedExtensionPatch,
        versionCheckPatch,
    )

    execute {
        val fingerprint: Fingerprint
        if (is_20_46_or_greater) {
            parameterIsShortAndOpeningOrPlaying = 13
            fingerprint = PlayerParameterBuilderFingerprint
        } else {
            parameterIsShortAndOpeningOrPlaying = 13
            fingerprint = PlayerParameterBuilder2026Fingerprint
        }

        val playerResponseMethod = fingerprint.method
        val parameterTypes = playerResponseMethod.parameterTypes.map(CharSequence::toString)

        validatePlayerResponseParameters(
            parameterTypes,
            PARAMETER_VIDEO_ID,
            PARAMETER_PROTO_BUFFER,
            PARAMETER_PLAYLIST_ID,
            parameterIsShortAndOpeningOrPlaying
        )

        playerResponseMethodRef = WeakReference(playerResponseMethod)
    }

    finalize {
        fun hookProtoBufferParameter(hook: Hook) {
            playerResponseMethodRef.get()!!.addInstructions(
                0,
                protoBufferHookInstructions(hook.toString(), parameterIsShortAndOpeningOrPlaying)
            )
        }

        // Reverse the order in order to preserve insertion order of the hooks.
        val beforeVideoIdHooks = hooks.filterIsInstance<Hook.ProtoBufferParameterBeforeVideoId>().asReversed()
        val playlistIdHooks = hooks.filterIsInstance<Hook.PlaylistId>().asReversed()
        val videoIdHooks = hooks.filterIsInstance<Hook.VideoId>().asReversed()
        val afterVideoIdHooks = hooks.filterIsInstance<Hook.ProtoBufferParameter>().asReversed()

        // Add the hooks in this specific order as they insert instructions at the beginning of the method.
        afterVideoIdHooks.forEach(::hookProtoBufferParameter)
        playlistIdHooks.forEach { hook ->
            playerResponseMethodRef.get()!!.addInstructions(0, playlistIdHookInstructions(hook.toString(), parameterIsShortAndOpeningOrPlaying))
        }
        videoIdHooks.forEach { hook ->
            playerResponseMethodRef.get()!!.addInstructions(0, videoIdHookInstructions(hook.toString(), parameterIsShortAndOpeningOrPlaying))
        }
        beforeVideoIdHooks.forEach(::hookProtoBufferParameter)

        hooks.clear()
    }
}

sealed class Hook(private val methodDescriptor: String) {
    class PlaylistId(methodDescriptor: String) : Hook(methodDescriptor)
    class VideoId(methodDescriptor: String) : Hook(methodDescriptor)

    class ProtoBufferParameter(methodDescriptor: String) : Hook(methodDescriptor)
    class ProtoBufferParameterBeforeVideoId(methodDescriptor: String) : Hook(methodDescriptor)

    override fun toString() = methodDescriptor
}
