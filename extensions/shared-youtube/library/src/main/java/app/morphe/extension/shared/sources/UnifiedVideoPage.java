/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.shared.sources;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Results returned by the cross-provider home/search aggregator. */
public final class UnifiedVideoPage {
    private final List<ExternalVideo> videos;
    private final Map<String, String> nextPageTokens;
    private final Set<String> failedSources;

    public UnifiedVideoPage(
            List<ExternalVideo> videos,
            Map<String, String> nextPageTokens,
            Set<String> failedSources
    ) {
        List<ExternalVideo> videoCopy = new ArrayList<>();
        if (videos != null) {
            for (ExternalVideo video : videos) {
                if (video != null) videoCopy.add(video);
            }
        }
        this.videos = Collections.unmodifiableList(videoCopy);

        Map<String, String> tokenCopy = new LinkedHashMap<>();
        if (nextPageTokens != null) {
            for (Map.Entry<String, String> entry : nextPageTokens.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null
                        && !entry.getValue().trim().isEmpty()) {
                    tokenCopy.put(entry.getKey(), entry.getValue());
                }
            }
        }
        this.nextPageTokens = Collections.unmodifiableMap(tokenCopy);

        Set<String> failedCopy = new LinkedHashSet<>();
        if (failedSources != null) {
            for (String source : failedSources) {
                if (source != null && !source.trim().isEmpty()) failedCopy.add(source);
            }
        }
        this.failedSources = Collections.unmodifiableSet(failedCopy);
    }

    public List<ExternalVideo> getVideos() { return videos; }
    public Map<String, String> getNextPageTokens() { return nextPageTokens; }
    public Set<String> getFailedSources() { return failedSources; }
    public boolean hasNextPage() { return !nextPageTokens.isEmpty(); }
}
