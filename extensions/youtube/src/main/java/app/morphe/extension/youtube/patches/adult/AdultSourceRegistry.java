package app.morphe.extension.youtube.patches.adult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Adult-only provider registry. New providers are disabled until reviewed and verified. */
public final class AdultSourceRegistry {
    public enum Status { PENDING_REVIEW, ENABLED, DISABLED, BLOCKED }

    public static final class Entry {
        private final AdultVideoSource source;
        private final Status status;
        private final long lastVerifiedAtMs;
        private final String note;

        private Entry(AdultVideoSource source, Status status, long lastVerifiedAtMs, String note) {
            this.source = source;
            this.status = status;
            this.lastVerifiedAtMs = lastVerifiedAtMs;
            this.note = note == null ? "" : note;
        }

        public AdultVideoSource getSource() { return source; }
        public Status getStatus() { return status; }
        public long getLastVerifiedAtMs() { return lastVerifiedAtMs; }
        public String getNote() { return note; }
    }

    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public synchronized void register(AdultVideoSource source) {
        if (source == null) throw new IllegalArgumentException("source must not be null");
        String id = validateId(source.getSourceId());
        if (source.getDisplayName() == null || source.getDisplayName().trim().isEmpty()) {
            throw new IllegalArgumentException("source display name must not be blank");
        }
        if (entries.containsKey(id)) throw new IllegalArgumentException("Duplicate source: " + id);
        entries.put(id, new Entry(source, Status.PENDING_REVIEW, 0L, "Not yet audited"));
    }

    public synchronized void setStatus(String sourceId, Status status, long verifiedAtMs, String note) {
        String id = validateId(sourceId);
        Entry current = entries.get(id);
        if (current == null) throw new IllegalArgumentException("Unknown source: " + id);
        if (status == null) throw new IllegalArgumentException("status must not be null");
        entries.put(id, new Entry(current.source, status,
                Math.max(0L, verifiedAtMs), note));
    }

    public synchronized Entry get(String sourceId) {
        return entries.get(validateId(sourceId));
    }

    public synchronized List<Entry> getAll() {
        return Collections.unmodifiableList(new ArrayList<>(entries.values()));
    }

    public synchronized List<AdultVideoSource> getEnabledSources() {
        List<AdultVideoSource> result = new ArrayList<>();
        for (Entry entry : entries.values()) {
            if (entry.status == Status.ENABLED) result.add(entry.source);
        }
        return Collections.unmodifiableList(result);
    }

    private static String validateId(String id) {
        if (id == null || !id.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}")) {
            throw new IllegalArgumentException("Invalid provider ID");
        }
        return id;
    }
}
