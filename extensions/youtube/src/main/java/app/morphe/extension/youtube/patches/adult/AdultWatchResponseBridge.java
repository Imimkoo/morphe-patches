package app.morphe.extension.youtube.patches.adult;

import java.util.List;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.adult.AdultStreamCandidate;
import app.morphe.extension.shared.adult.AdultVideo;
import app.morphe.extension.shared.adult.AdultPlayerResponseBridge;

/** Resolves registered adult items and hands them to the YouTube player-response hook. */
@SuppressWarnings("unused")
public final class AdultWatchResponseBridge {
    private AdultWatchResponseBridge() {}

    @Nullable
    public static byte[] rewrite(byte[] original, String videoId, boolean openingOrPlaying) {
        if (videoId == null || !videoId.startsWith("IBR")) return original;
        if (!AdultPlayerResponseBridge.hasSession(videoId)) {
            AdultVideo video = AdultVideoIdRegistry.find(videoId);
            if (video == null) return original;
            try {
                Future<List<AdultStreamCandidate>> future =
                        AdultUnifiedPlatform.getInstance().getPlaybackExecutor().submit(
                                () -> AdultUnifiedPlatform.getInstance().resolve(video, 8000L));
                List<AdultStreamCandidate> streams = future.get(9000L, TimeUnit.MILLISECONDS);
                AdultPlayerResponseBridge.registerForVideoId(videoId, video, streams);
            } catch (Exception ex) {
                return original;
            }
        }
        return AdultPlayerResponseBridge.rewrite(original, videoId, openingOrPlaying);
    }
}
