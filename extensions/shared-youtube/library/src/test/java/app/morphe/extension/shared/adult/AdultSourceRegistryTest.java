package app.morphe.extension.shared.adult;

import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class AdultSourceRegistryTest {
    private static final class FakeSource implements AdultVideoSource {
        public String getSourceId() { return "fake"; }
        public String getDisplayName() { return "Fake"; }
        public Capabilities getCapabilities() {
            return new Capabilities(true, true, false, false, false, true, true, false);
        }
        public List<AdultStreamCandidate> resolve(AdultVideo video) {
            return Collections.emptyList();
        }
    }

    @Test
    public void pendingProvidersAreNotQueriedUntilEnabled() {
        AdultSourceRegistry registry = new AdultSourceRegistry();
        registry.register(new FakeSource(), AdultSourceRegistry.Status.PENDING_REVIEW, "not verified");
        assertTrue(registry.getEnabledSources().isEmpty());
        assertTrue(registry.getFeedSources().isEmpty());
        registry.setStatus("fake", AdultSourceRegistry.Status.ENABLED,
                System.currentTimeMillis(), "fixture verified");
        assertEquals(1, registry.getEnabledSources().size());
        assertEquals(1, registry.getFeedSources().size());
    }

    @Test
    public void experimentalProvidersCanServeBestEffortFeed() {
        AdultSourceRegistry registry = new AdultSourceRegistry();
        registry.register(new FakeSource(), AdultSourceRegistry.Status.EXPERIMENTAL, "public-only test");
        assertTrue(registry.getEnabledSources().isEmpty());
        assertEquals(1, registry.getFeedSources().size());
    }

    @Test
    public void repeatedFailuresQuarantineAnEnabledProvider() {
        AdultSourceRegistry registry = new AdultSourceRegistry();
        registry.register(new FakeSource(), AdultSourceRegistry.Status.ENABLED, "verified");
        registry.recordFailure("fake", "failure one");
        registry.recordFailure("fake", "failure two");
        registry.recordFailure("fake", "failure three");
        assertEquals(AdultSourceRegistry.Status.EXPERIMENTAL, registry.get("fake").getStatus());
        assertTrue(registry.getEnabledSources().isEmpty());
        assertEquals(1, registry.getFeedSources().size());
    }

    @Test
    public void repeatedExperimentalFailuresDisableProvider() {
        AdultSourceRegistry registry = new AdultSourceRegistry();
        registry.register(new FakeSource(), AdultSourceRegistry.Status.EXPERIMENTAL, "not certified");
        for (int i = 0; i < 5; i++) registry.recordFailure("fake", "unavailable");
        assertEquals(AdultSourceRegistry.Status.DISABLED, registry.get("fake").getStatus());
        assertTrue(registry.getFeedSources().isEmpty());
    }
}
