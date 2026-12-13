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

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import com.android.tools.smali.dexlib2.AccessFlags

internal object HDRCapabilityFingerprint : Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = $$"Landroid/view/Display$HdrCapabilities;",
            name = "getSupportedHdrTypes",
        )
    ),
    custom = { _, classDef ->
        !classDef.type.startsWith("Lapp/morphe/")
    }
)

internal object Vp9CapabilityFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "Z",
    strings = listOf(
        "vp9_supported",
        "video/x-vnd.on2.vp9"
    )
)

/**
 * Codec support check in the class of [Vp9CapabilityFingerprint]. The second parameter is the mime type.
 */
internal object CodecSupportCheckFingerprint : Fingerprint(
    classFingerprint = Vp9CapabilityFingerprint,
    returnType = "Z",
    parameters = listOf(
        "Ljava/lang/String;",
        "Ljava/lang/String;",
        "Z",
        "Ljava/util/Set;",
        "Ljava/util/Set;",
        "L",
        "I"
    )
)

/**
 * All direct MediaCodec.createByCodecName call sites in YouTube's DEX.
 * Calls from the Morphe extension itself are excluded to avoid recursion.
 */
internal object MediaCodecCreateByCodecNameFingerprint : Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/media/MediaCodec;",
            name = "createByCodecName",
            returnType = "Landroid/media/MediaCodec;",
            parameters = listOf("Ljava/lang/String;")
        )
    ),
    custom = { _, classDef ->
        !classDef.type.startsWith("Lapp/morphe/")
    }
)

/**
 * Direct MIME-based decoder creation call sites. AV1 is redirected to a verified
 * software-only decoder; other MIME types keep Android's original implementation.
 */
internal object MediaCodecCreateDecoderByTypeFingerprint : Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/media/MediaCodec;",
            name = "createDecoderByType",
            returnType = "Landroid/media/MediaCodec;",
            parameters = listOf("Ljava/lang/String;")
        )
    ),
    custom = { _, classDef ->
        !classDef.type.startsWith("Lapp/morphe/")
    }
)

/**
 * Direct MediaCodec configuration calls. Used to report the codec name and MIME
 * that Android successfully configured for the active video.
 */
internal object MediaCodecConfigureFingerprint : Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/media/MediaCodec;",
            name = "configure",
            returnType = "V",
            parameters = listOf(
                "Landroid/media/MediaFormat;",
                "Landroid/view/Surface;",
                "Landroid/media/MediaCrypto;",
                "I"
            )
        )
    ),
    custom = { _, classDef ->
        !classDef.type.startsWith("Lapp/morphe/")
    }
)

/**
 * Media3 adapter release call sites. This wraps the entire adapter shutdown (queueing thread,
 * callback thread, optional stop, and MediaCodec release), not just the final codec.release().
 */
internal object Media3MediaCodecAdapterReleaseFingerprint : Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroidx/media3/exoplayer/mediacodec/MediaCodecAdapter;",
            name = "release",
            returnType = "V",
            parameters = listOf()
        )
    ),
    custom = { _, classDef ->
        !classDef.type.startsWith("Lapp/morphe/")
    }
)

/** Legacy ExoPlayer 2 adapter release call sites, retained for compatible YouTube builds. */
internal object LegacyMediaCodecAdapterReleaseFingerprint : Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Lcom/google/android/exoplayer2/mediacodec/MediaCodecAdapter;",
            name = "release",
            returnType = "V",
            parameters = listOf()
        )
    ),
    custom = { _, classDef ->
        !classDef.type.startsWith("Lapp/morphe/")
    }
)

/**
 * Direct MediaCodec.release() call sites. The extension releases software AV1 decoders
 * off the playback thread so audio does not stall while the video decoder shuts down.
 */
internal object MediaCodecReleaseFingerprint : Fingerprint(
    filters = listOf(
        methodCall(
            definingClass = "Landroid/media/MediaCodec;",
            name = "release",
            returnType = "V",
            parameters = listOf()
        )
    ),
    custom = { _, classDef ->
        !classDef.type.startsWith("Lapp/morphe/")
    }
)
