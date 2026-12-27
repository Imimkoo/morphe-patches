package app.morphe.extension.shared.adult;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Provider registry with explicit experimental, enabled, disabled and blocked states. */
public final class AdultSourceRegistry {
    public enum Status { CANDIDATE, PENDING_REVIEW, EXPERIMENTAL, ENABLED, DISABLED, BLOCKED }

    public static final class Entry {
        private final AdultVideoSource source;
        private final Status status;
        private final long verifiedAtMs;
        private final String note;
        private final int failures;

        private Entry(AdultVideoSource source, Status status, long verifiedAtMs,
                      String note, int failures) {
            this.source = source;
            this.status = status;
            this.verifiedAtMs = Math.max(0, verifiedAtMs);
            this.note = note == null ? "" : note;
            this.failures = Math.max(0, failures);
        }

        public AdultVideoSource getSource() { return source; }
        public Status getStatus() { return status; }
        public long getVerifiedAtMs() { return verifiedAtMs; }
        public String getNote() { return note; }
        public int getConsecutiveFailures() { return failures; }
    }

    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public synchronized void register(AdultVideoSource source, Status status, String note) {
        if (source == null || status == null) {
            throw new IllegalArgumentException("Source and status are required");
        }
        String id = validate(source.getSourceId());
        if (entries.containsKey(id)) throw new IllegalArgumentException("Duplicate source: " + id);
        if (source.getDisplayName() == null || source.getDisplayName().trim().isEmpty()) {
            throw new IllegalArgumentException("Missing provider name");
        }
        entries.put(id, new Entry(source, status, 0, note, 0));
    }

    public synchronized void setStatus(String id, Status status, long verifiedAt, String note) {
        Entry old = require(id);
        if (status == null) throw new IllegalArgumentException("Status is required");
        entries.put(id, new Entry(old.source, status, verifiedAt, note,
                status == Status.ENABLED || status == Status.EXPERIMENTAL ? 0 : old.failures));
    }

    public synchronized void recordSuccess(String id, long now, String note) {
        Entry old = require(id);
        entries.put(id, new Entry(old.source, old.status, now, note, 0));
    }

    public synchronized void recordFailure(String id, String note) {
        Entry old = require(id);
        int failures = old.failures + 1;
        Status nextStatus = old.status;
        if (old.status == Status.ENABLED && failures >= 3) {
            nextStatus = Status.EXPERIMENTAL;
        } else if (old.status == Status.EXPERIMENTAL && failures >= 5) {
            nextStatus = Status.DISABLED;
        }
        entries.put(id, new Entry(old.source, nextStatus, old.verifiedAtMs, note, failures));
    }

    public synchronized Entry get(String id) {
        return entries.get(validate(id));
    }

    public synchronized List<Entry> getAll() {
        return Collections.unmodifiableList(new ArrayList<>(entries.values()));
    }

    /** Returns sources deliberately marked ENABLED or EXPERIMENTAL for best-effort public requests. */
    public synchronized List<AdultVideoSource> getFeedSources() {
        List<AdultVideoSource> result = new ArrayList<>();
        for (Entry entry : entries.values()) {
            if (entry.status == Status.ENABLED || entry.status == Status.EXPERIMENTAL) {
                result.add(entry.source);
            }
        }
        return Collections.unmodifiableList(result);
    }

    public synchronized List<AdultVideoSource> getEnabledSources() {
        List<AdultVideoSource> result = new ArrayList<>();
        for (Entry entry : entries.values()) {
            if (entry.status == Status.ENABLED) result.add(entry.source);
        }
        return Collections.unmodifiableList(result);
    }

    private Entry require(String id) {
        Entry entry = entries.get(validate(id));
        if (entry == null) throw new IllegalArgumentException("Unknown source");
        return entry;
    }

    private static String validate(String id) {
        if (id == null || !id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")) {
            throw new IllegalArgumentException("Invalid source ID");
        }
        return id;
    }
}
