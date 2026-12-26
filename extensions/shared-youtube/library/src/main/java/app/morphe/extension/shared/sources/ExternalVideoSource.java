/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.shared.sources;

import java.util.List;

/**
 * Adapter contract for one video source.
 *
 * Implementations may be native adapters, carefully ported CloudStream providers,
 * NewPipe services, or wrappers around a permitted extractor. Network work must run
 * away from the UI thread. A source must not bypass DRM, paywalls or authentication.
 */
public interface ExternalVideoSource {
    String getSourceId();
    String getDisplayName();

    /** Returns an empty page when the source has no public home/trending catalog. */
    default ExternalVideoPage getHomePage(String pageToken, int pageSize) throws Exception {
        return ExternalVideoPage.empty();
    }

    /** Search is source-specific; a missing implementation returns no results. */
    default ExternalVideoPage search(String query, String pageToken, int pageSize) throws Exception {
        return ExternalVideoPage.empty();
    }

    /**
     * Resolves playback only when the source exposes an allowed playback method.
     * An empty list means metadata may be displayed, but no playback action is offered.
     */
    List<PlaybackCandidate> resolve(ExternalVideo video) throws Exception;
}
