package app.morphe.extension.youtube.patches.adult;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import app.morphe.extension.shared.adult.AdultVideo;

/** Maps normalized provider IDs to 11-character internal YouTube carrier IDs. */
public final class AdultVideoIdRegistry {
    private static final int MAX_ENTRIES = 1200;
    private static final long TTL_MS = 30L * 60L * 1000L;
    private static final AtomicLong NEXT_ID = new AtomicLong(1L);
    private static final Map<String, Entry> BY_VIDEO = new ConcurrentHashMap<>();
    private static final Map<String, Entry> BY_ID = new ConcurrentHashMap<>();

    private AdultVideoIdRegistry() {}

    private static final class Entry {
        final AdultVideo video;
        volatile long touchedAtMs;
        Entry(AdultVideo video, long now) { this.video = video; touchedAtMs = now; }
    }

    public static String getOrCreate(AdultVideo video) {
        if (video == null) throw new IllegalArgumentException("video is required");
        String key = video.getStableId();
        long now = System.currentTimeMillis();
        Entry existing = BY_VIDEO.get(key);
        if (existing != null && now - existing.touchedAtMs < TTL_MS) {
            existing.touchedAtMs = now;
            return idForEntry(existing);
        }
        String id = createId(NEXT_ID.getAndIncrement());
        Entry entry = new Entry(video, now);
        BY_VIDEO.put(key, entry);
        BY_ID.put(id, entry);
        trim(now);
        return id;
    }

    public static AdultVideo find(String id) {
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

    private static String idForEntry(Entry target) {
        for (Map.Entry<String, Entry> item : BY_ID.entrySet()) {
            if (item.getValue() == target) return item.getKey();
        }
        return "";
    }

    private static String createId(long value) {
        String encoded = Long.toString(value, 36).toUpperCase(java.util.Locale.ROOT);
        String padded = "00000000" + encoded;
        return "IBR" + padded.substring(padded.length() - 8);
    }

    private static void trim(long now) {
        if (BY_ID.size() <= MAX_ENTRIES) return;
        BY_ID.entrySet().removeIf(item -> now - item.getValue().touchedAtMs >= TTL_MS);
        BY_VIDEO.entrySet().removeIf(item -> now - item.getValue().touchedAtMs >= TTL_MS);
        if (BY_ID.size() > MAX_ENTRIES) {
            int remove = BY_ID.size() - MAX_ENTRIES;
            for (String key : BY_ID.keySet()) {
                if (remove-- <= 0) break;
                Entry entry = BY_ID.remove(key);
                if (entry != null) BY_VIDEO.remove(entry.video.getStableId(), entry);
            }
        }
    }
}
