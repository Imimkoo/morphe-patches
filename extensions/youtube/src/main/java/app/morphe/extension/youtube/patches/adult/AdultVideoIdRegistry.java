package app.morphe.extension.youtube.patches.adult;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import app.morphe.extension.shared.adult.AdultVideo;

/** Maps normalized provider IDs to 11-character internal YouTube carrier IDs. */
public final class AdultVideoIdRegistry {
    private static final int MAX_ENTRIES = 1200;
    private static final long TTL_MS = 30L * 60L * 1000L;
    private static final AtomicLong NEXT_ID = new AtomicLong(1L);
    private static final Map<String, Entry> BY_VIDEO = new HashMap<>();
    private static final Map<String, Entry> BY_ID = new HashMap<>();

    private AdultVideoIdRegistry() {}

    private static final class Entry {
        final String id;
        final AdultVideo video;
        volatile long touchedAtMs;

        Entry(String id, AdultVideo video, long now) {
            this.id = id;
            this.video = video;
            this.touchedAtMs = now;
        }
    }

    /**
     * The same provider video must keep the same carrier ID for the lifetime of its registry
     * entry. Synchronization also prevents two concurrent Home/Search responses from creating
     * competing IDs for the same video.
     */
    public static synchronized String getOrCreate(AdultVideo video) {
        if (video == null) throw new IllegalArgumentException("video is required");

        String key = video.getStableId();
        long now = System.currentTimeMillis();
        Entry existing = BY_VIDEO.get(key);
        if (existing != null) {
            if (now - existing.touchedAtMs < TTL_MS && BY_ID.get(existing.id) == existing) {
                existing.touchedAtMs = now;
                return existing.id;
            }
            BY_VIDEO.remove(key, existing);
            BY_ID.remove(existing.id, existing);
        }

        String id = createId(NEXT_ID.getAndIncrement());
        Entry entry = new Entry(id, video, now);
        BY_VIDEO.put(key, entry);
        BY_ID.put(id, entry);
        trim(now);
        return id;
    }

    public static synchronized AdultVideo find(String id) {
        if (id == null) return null;
        Entry entry = BY_ID.get(id);
        if (entry == null) return null;

        long now = System.currentTimeMillis();
        if (now - entry.touchedAtMs >= TTL_MS) {
            BY_ID.remove(id, entry);
            BY_VIDEO.remove(entry.video.getStableId(), entry);
            return null;
        }

        entry.touchedAtMs = now;
        return entry.video;
    }

    private static String createId(long value) {
        String encoded = Long.toString(value, 36).toUpperCase(java.util.Locale.ROOT);
        String padded = "00000000" + encoded;
        return "IBR" + padded.substring(padded.length() - 8);
    }

    private static void trim(long now) {
        if (BY_ID.size() <= MAX_ENTRIES) return;

        List<Entry> entries = new ArrayList<>(BY_ID.values());
        entries.removeIf(entry -> now - entry.touchedAtMs >= TTL_MS);
        entries.sort(Comparator.comparingLong(entry -> entry.touchedAtMs));

        for (Entry entry : entries) {
            if (BY_ID.size() <= MAX_ENTRIES) break;
            BY_ID.remove(entry.id, entry);
            BY_VIDEO.remove(entry.video.getStableId(), entry);
        }
    }
}
