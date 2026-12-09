/*
 * Copyright 2026.
 * Ibrahim Universal Video Control - independent patch implementation.
 */
package app.morphe.patches.youtube.video.codecs

import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.patch
import app.morphe.patches.youtube.layout.player.buttons.addPlayerBottomButton
import app.morphe.patches.youtube.layout.player.buttons.playerOverlayButtonsHookPatch
import app.morphe.patches.youtube.video.buffer.ibrahimBufferControlPatch
import app.morphe.patches.youtube.video.format.videoFormatPatch
import app.morphe.patches.youtube.video.format.hookAdaptiveFormat
import app.morphe.patches.youtube.misc.spoof.spoofVideoStreamsPatch
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE

private const val IBRAHIM_CLASS =
    "Lapp/morphe/extension/youtube/videoplayer/IbrahimVideoControlButton;"

/**
 * This patch is intentionally independent of DisableVideoCodecsPatch and PlaybackBufferPatch.
 * Select this patch instead of Disable video codecs when using Ibrahim's codec controls.
 */
val ibrahimUniversalVideoControlPatch = patch(
    name = "Ibrahim: Universal video control",
    description = "Adds Ibrahim controls, AV1-first spoof client selection, and independent buffer policy."
) {
    dependsOn(
        sharedExtensionPatch,
        spoofVideoStreamsPatch,
        playerOverlayButtonsHookPatch,
        ibrahimBufferControlPatch,
        videoFormatPatch
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        addPlayerBottomButton(IBRAHIM_CLASS)

        // Intercept the real adaptiveFormats list before YouTube creates player tracks.
        hookAdaptiveFormat("Lapp/morphe/extension/youtube/videoplayer/IbrahimVideoControlButton;->prioritizeAdaptiveFormats")

        // Reuse the verified codec capability decision points, but route them to Ibrahim's
        // independent policy implementation. The existing codec patch is not invoked.
        Vp9CapabilityFingerprint.method.addInstructionsWithLabels(
            0,
            """
                invoke-static {}, $IBRAHIM_CLASS->allowVP9()Z
                move-result v0
                if-nez v0, :ibrahim_default
                return v0
                :ibrahim_default
                nop
            """
        )

        CodecSupportCheckFingerprint.method.addInstructionsWithLabels(
            0,
            """
                invoke-static { p2 }, $IBRAHIM_CLASS->allowCodec(Ljava/lang/String;)Z
                move-result v0
                if-nez v0, :ibrahim_default
                return v0
                :ibrahim_default
                nop
            """
        )

        // Prefer Android's real AV1 MediaCodec decoder when the device exposes one.
        // On this device that decoder is software (c2.android.av1.decoder /
        // c2.android.av1-dav1d.decoder), so this still provides software AV1 decode.
        // Use the APK-bundled dav1d renderer only when Android has no AV1 decoder.
        EmbeddedDav1dFormatFingerprint.method.addInstructionsWithLabels(
            0,
            """
                if-eqz p1, :ibrahim_no_dav1d
                iget-object v0, p1, Ledc;->q:Ljava/lang/String;
                const-string v1, "video/av01"
                invoke-virtual {v1, v0}, Ljava/lang/String;->equalsIgnoreCase(Ljava/lang/String;)Z
                move-result v0
                if-eqz v0, :ibrahim_no_dav1d
                invoke-static {}, $IBRAHIM_CLASS->hasSystemAv1Decoder()Z
                move-result v0
                if-nez v0, :ibrahim_no_dav1d
                invoke-static {}, Landroidx/media3/decoder/av1/Dav1dLibrary;->a()Z
                move-result v0
                return v0
                :ibrahim_no_dav1d
                const/4 v0, 0x0
                return v0
            """
        )

        // Always consult the embedded dav1d eligibility check, not the rollout gate.
        EmbeddedDav1dSelectionFingerprint.method.addInstructionsWithLabels(
            0,
            """
                invoke-direct {p0, p1}, Lsun;->bw(Ledc;)Z
                move-result v0
                return v0
            """
        )

        // Publish the renderer state after YouTube switches the splice renderer.
        EmbeddedDav1dRendererStateFingerprint.method.addInstructionsWithLabels(
            0,
            """
                sget-object v0, Laovd;->g:Laovd;
                if-ne p1, v0, :ibrahim_media_codec
                const-string v0, "DAV1D"
                invoke-static {v0}, $IBRAHIM_CLASS->setRendererState(Ljava/lang/String;)V
                goto :ibrahim_renderer_state_done
                :ibrahim_media_codec
                const-string v0, "MEDIA_CODEC"
                invoke-static {v0}, $IBRAHIM_CLASS->setRendererState(Ljava/lang/String;)V
                :ibrahim_renderer_state_done
                nop
            """
        )
    }
}
