/*
 * Ibrahim external-source proof of concept.
 * The media URL remains hosted by its source; this class only hands its public stream
 * to the existing YouTube player-response pipeline.
 */
package app.morphe.extension.shared.spoof;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.Format;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.PlayabilityStatus;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.PlayerResponse;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.Status;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.StreamingData;
import app.morphe.extension.shared.innertube.PlayerResponseOuterClass.VideoDetails;

/**
 * Single-session bridge used only by the Ibrahim Pornhub source patch.
 *
 * A valid YouTube carrier ID is used for this first player integration test. It is
 * intentionally isolated from normal videos by the short-lived registration lease.
 */
@SuppressWarnings("unused")
public final class IbrahimExternalSourceBridge {
    public static final String CARRIER_VIDEO_ID = "jNQXAC9IVRw";
    private static final long LEASE_MILLISECONDS = 5L * 60L * 1000L;

    private static volatile Lease activeLease;

    private IbrahimExternalSourceBridge() {}

    private static final class Lease {
        final String title;
        final String url;
        final int width;
        final int height;
        final long durationMs;
        final long contentLength;
        final long expiresAt;

        Lease(String title, String url, int width, int height, long durationMs, long contentLength) {
            this.title = title;
            this.url = url;
            this.width = width;
            this.height = height;
            this.durationMs = durationMs;
            this.contentLength = contentLength;
            this.expiresAt = System.currentTimeMillis() + LEASE_MILLISECONDS;
        }
    }

    /** Registers one publicly reachable progressive MP4 stream for the next carrier playback. */
    public static void registerExternalStream(
            String title,
            String url,
            int width,
            int height,
            long durationMs,
            long contentLength
    ) {
        if (url == null || !url.startsWith("https://")) {
            throw new IllegalArgumentException("Only HTTPS media URLs are supported");
        }
        if (height <= 0) height = 720;
        if (width <= 0) width = (height * 16) / 9;
        activeLease = new Lease(
                title == null || title.trim().isEmpty() ? "External video" : title,
                url,
                width,
                height,
                Math.max(0L, durationMs),
                Math.max(0L, contentLength)
        );
    }

    /** Backwards-compatible entry point for the isolated legacy source test. */
    public static void registerPornhubStream(
            String title,
            String url,
            int width,
            int height,
            long durationMs,
            long contentLength
    ) {
        registerExternalStream(title, url, width, height, durationMs, contentLength);
    }

    /** Clears the pending external stream after a failed handoff. */
    public static void clear() {
        activeLease = null;
    }

    /** Returns a synthetic response only for the dedicated carrier ID during an active lease. */
    @Nullable
    public static byte[] getPlayerResponse(String videoId) {
        if (!CARRIER_VIDEO_ID.equals(videoId)) {
            return null;
        }

        Lease lease = activeLease;
        if (lease == null) return null;
        if (System.currentTimeMillis() > lease.expiresAt) {
            if (activeLease == lease) activeLease = null;
            return null;
        }

        try {
            Format.Builder format = Format.newBuilder()
                    .setItag(lease.height >= 1080 ? 37 : lease.height >= 720 ? 22 : 18)
                    .setUrl(lease.url)
                    .setMimeType("video/mp4; codecs=\"avc1.64001F, mp4a.40.2\"")
                    .setWidth(lease.width)
                    .setHeight(lease.height)
                    .setBitrate(1_800_000)
                    .setAudioChannels(2)
                    .setFps(30)
                    .setQualityLabel(lease.height + "p");
            if (lease.durationMs > 0) format.setApproxDurationMs(lease.durationMs);
            if (lease.contentLength > 0) format.setContentLength(lease.contentLength);

            StreamingData streamingData = StreamingData.newBuilder()
                    .addFormats(format.build())
                    .build();

            VideoDetails.Builder videoDetails = VideoDetails.newBuilder()
                    .setVideoId(CARRIER_VIDEO_ID)
                    .setTitle(lease.title)
                    .setOwnerChannelName("PeerTube");
            if (lease.durationMs > 0) {
                videoDetails.setLengthSeconds((int) Math.min(Integer.MAX_VALUE, lease.durationMs / 1000L));
            }

            return PlayerResponse.newBuilder()
                    .setPlayabilityStatus(PlayabilityStatus.newBuilder().setStatus(Status.OK).build())
                    .setStreamingData(streamingData)
                    .setVideoDetails(videoDetails.build())
                    .build()
                    .toByteArray();
        } catch (Exception ignored) {
            return null;
        }
    }
}
