package app.morphe.extension.shared.sources;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class ExternalSourceRegistryTest {
    private static final class FakeSource implements ExternalVideoSource {
        private final String id;
        FakeSource(String id) { this.id = id; }
        @Override public String getSourceId() { return id; }
        @Override public String getDisplayName() { return id; }
        @Override public List<PlaybackCandidate> resolve(ExternalVideo video) {
            return Collections.emptyList();
        }
    }

    @Test
    public void newSourceIsNotActiveUntilApproved() {
        ExternalSourceRegistry registry = new ExternalSourceRegistry();
        registry.register(new FakeSource("source-a"));

        assertTrue(registry.getApprovedSources().isEmpty());
        assertEquals(ExternalSourceRegistry.AdmissionStatus.PENDING_REVIEW,
                registry.get("source-a").getStatus());

        registry.setAdmissionStatus("source-a", ExternalSourceRegistry.AdmissionStatus.APPROVED);
        assertEquals(1, registry.getApprovedSources().size());

        registry.setAdmissionStatus("source-a", ExternalSourceRegistry.AdmissionStatus.BLOCKED);
        assertTrue(registry.getApprovedSources().isEmpty());
    }

    @Test(expected = IllegalArgumentException.class)
    public void duplicateSourceIdsAreRejected() {
        ExternalSourceRegistry registry = new ExternalSourceRegistry();
        registry.register(new FakeSource("source-a"));
        registry.register(new FakeSource("source-a"));
    }
}
