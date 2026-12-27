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
import com.android.tools.smali.dexlib2.AccessFlags
import java.lang.ref.WeakReference

private val hooks = mutableSetOf<Hook>()

fun addPlayerResponseMethodHook(hook: Hook) {
    hooks += hook
}

// These are zero-based indexes into parameterTypes (the receiver is not included).
private const val PARAMETER_VIDEO_ID = 0
private const val PARAMETER_PROTO_BUFFER = 1
private const val PARAMETER_PLAYLIST_ID = 3
private const val PARAMETER_OPENING_OR_PLAYING = 12

// DEX p-registers include the receiver for instance methods, but not for static methods.
private var parameterRegisterOffset = 1
private lateinit var playerResponseMethodRef: WeakReference<MutableMethod>

internal fun playerResponseParameterRegisterOffset(accessFlags: Int): Int =
    if (accessFlags and AccessFlags.STATIC.value != 0) 0 else 1

/*
 * Temporary registers are allocated by Morphe Patcher 2.8.0. Parameter positions are
 * calculated from the method's actual static/instance access flag; assuming an instance
 * receiver for a static method shifts every hook argument and can produce a VerifyError.
 */
internal fun protoBufferHookInstructions(
    methodDescriptor: String,
    playbackStateParameter: Int,
    registerOffset: Int = 1
) = """
    move-object t0, p${PARAMETER_PROTO_BUFFER + registerOffset}
    move-object t1, p${PARAMETER_VIDEO_ID + registerOffset}
    move t2, p${playbackStateParameter + registerOffset}
    invoke-static { t0, t1, t2 }, $methodDescriptor
    move-result-object t0
    move-object p${PARAMETER_PROTO_BUFFER + registerOffset}, t0
"""

internal fun videoIdHookInstructions(
    methodDescriptor: String,
    playbackStateParameter: Int,
    registerOffset: Int = 1
) = """
    move-object t0, p${PARAMETER_VIDEO_ID + registerOffset}
    move t1, p${playbackStateParameter + registerOffset}
    invoke-static { t0, t1 }, $methodDescriptor
"""

internal fun playlistIdHookInstructions(
    methodDescriptor: String,
    playbackStateParameter: Int,
    registerOffset: Int = 1
) = """
    move-object t0, p${PARAMETER_PLAYLIST_ID + registerOffset}
    move t1, p${playbackStateParameter + registerOffset}
    invoke-static { t0, t1 }, $methodDescriptor
"""

/** Validates the argument positions used by the injected player-response hook. */
internal fun validatePlayerResponseParameters(
    parameterTypes: List<String>,
    videoIdParameter: Int,
    protoBufferParameter: Int,
    playlistIdParameter: Int,
    playbackStateParameter: Int
) {
    if (parameterTypes.getOrNull(videoIdParameter) != "Ljava/lang/String;") {
        throw PatchException("Unexpected video ID parameter in player response method.")
    }
    if (parameterTypes.getOrNull(protoBufferParameter) != "[B") {
        throw PatchException("Unexpected protobuf byte-array parameter in player response method.")
    }
    if (parameterTypes.getOrNull(playlistIdParameter) != "Ljava/lang/String;") {
        throw PatchException("Unexpected playlist ID parameter in player response method.")
    }
    if (parameterTypes.getOrNull(playbackStateParameter) != "Z") {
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
            fingerprint = PlayerParameterBuilderFingerprint
        } else {
            fingerprint = PlayerParameterBuilder2026Fingerprint
        }

        val playerResponseMethod = fingerprint.method
        val parameterTypes = playerResponseMethod.parameterTypes.map(CharSequence::toString)

        validatePlayerResponseParameters(
            parameterTypes,
            PARAMETER_VIDEO_ID,
            PARAMETER_PROTO_BUFFER,
            PARAMETER_PLAYLIST_ID,
            PARAMETER_OPENING_OR_PLAYING
        )

        parameterRegisterOffset = playerResponseParameterRegisterOffset(playerResponseMethod.accessFlags)
        playerResponseMethodRef = WeakReference(playerResponseMethod)
    }

    finalize {
        fun hookProtoBufferParameter(hook: Hook) {
            playerResponseMethodRef.get()!!.addInstructions(
                0,
                protoBufferHookInstructions(
                    hook.toString(),
                    PARAMETER_OPENING_OR_PLAYING,
                    parameterRegisterOffset
                )
            )
        }

        // Reverse the order in order to preserve insertion order of the hooks.
        val beforeVideoIdHooks = hooks.filterIsInstance<Hook.ProtoBufferParameterBeforeVideoId>().asReversed()
        val playlistIdHooks = hooks.filterIsInstance<Hook.PlaylistId>().asReversed()
        val videoIdHooks = hooks.filterIsInstance<Hook.VideoId>().asReversed()
        val afterVideoIdHooks = hooks.filterIsInstance<Hook.ProtoBufferParameter>().asReversed()

        afterVideoIdHooks.forEach(::hookProtoBufferParameter)
        playlistIdHooks.forEach { hook ->
            playerResponseMethodRef.get()!!.addInstructions(
                0,
                playlistIdHookInstructions(
                    hook.toString(),
                    PARAMETER_OPENING_OR_PLAYING,
                    parameterRegisterOffset
                )
            )
        }
        videoIdHooks.forEach { hook ->
            playerResponseMethodRef.get()!!.addInstructions(
                0,
                videoIdHookInstructions(
                    hook.toString(),
                    PARAMETER_OPENING_OR_PLAYING,
                    parameterRegisterOffset
                )
            )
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
