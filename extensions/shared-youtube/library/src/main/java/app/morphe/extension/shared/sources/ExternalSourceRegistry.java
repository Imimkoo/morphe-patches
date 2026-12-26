/*
 * Copyright 2026 Ibrahim.
 */
package app.morphe.extension.shared.sources;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * In-memory registry for source adapters.
 *
 * New adapters are PENDING_REVIEW by default and are not returned to feed/search
 * aggregation until explicitly approved. This prevents an imported provider catalog
 * from becoming executable/trusted code merely because it was discovered.
 */
public final class ExternalSourceRegistry {
    public enum AdmissionStatus {
        PENDING_REVIEW,
        APPROVED,
        BLOCKED
    }

    public static final class Registration {
        private final ExternalVideoSource source;
        private final AdmissionStatus status;

        private Registration(ExternalVideoSource source, AdmissionStatus status) {
            this.source = source;
            this.status = status;
        }

        public ExternalVideoSource getSource() { return source; }
        public AdmissionStatus getStatus() { return status; }
    }

    private final Map<String, Registration> registrations = new LinkedHashMap<>();

    public synchronized void register(ExternalVideoSource source) {
        if (source == null) throw new IllegalArgumentException("source must not be null");
        String id = validateSourceId(source.getSourceId());
        if (source.getDisplayName() == null || source.getDisplayName().trim().isEmpty()) {
            throw new IllegalArgumentException("source display name must not be blank");
        }
        if (registrations.containsKey(id)) {
            throw new IllegalArgumentException("Source is already registered: " + id);
        }
        registrations.put(id, new Registration(source, AdmissionStatus.PENDING_REVIEW));
    }

    public synchronized void setAdmissionStatus(String sourceId, AdmissionStatus status) {
        String id = validateSourceId(sourceId);
        if (status == null) throw new IllegalArgumentException("status must not be null");
        Registration current = registrations.get(id);
        if (current == null) throw new IllegalArgumentException("Unknown source: " + id);
        registrations.put(id, new Registration(current.source, status));
    }

    public synchronized Registration get(String sourceId) {
        return registrations.get(validateSourceId(sourceId));
    }

    public synchronized List<Registration> getAll() {
        return Collections.unmodifiableList(new ArrayList<>(registrations.values()));
    }

    /** Only reviewed-and-approved sources can feed discovery or search. */
    public synchronized List<ExternalVideoSource> getApprovedSources() {
        List<ExternalVideoSource> approved = new ArrayList<>();
        for (Registration registration : registrations.values()) {
            if (registration.status == AdmissionStatus.APPROVED) {
                approved.add(registration.source);
            }
        }
        return Collections.unmodifiableList(approved);
    }

    private static String validateSourceId(String sourceId) {
        if (sourceId == null || !sourceId.matches("[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}")) {
            throw new IllegalArgumentException("Invalid source ID");
        }
        return sourceId;
    }
}
