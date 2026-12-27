package app.morphe.extension.youtube.patches.adult;

import org.junit.Test;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.shared.adult.AdultStreamCandidate;
import app.morphe.extension.shared.adult.AdultVideo;
import app.morphe.extension.shared.adult.AdultVideoSource;

import static org.junit.Assert.*;

public class AdultUnifiedPlatformTest {
    private static AdultVideo sampleVideo() {
        return new AdultVideo("timeout-test", "video-1", "Timeout test", "Test",
                "https://source.example/thumb.jpg", "https://source.example/watch/video-1",
                60_000L, 0L, null);
    }

    private abstract static class TestSource implements AdultVideoSource {
        @Override public String getSourceId() { return "timeout-test"; }
        @Override public String getDisplayName() { return "Timeout test"; }
        @Override public Capabilities getCapabilities() {
            return new Capabilities(true, true, false, false, false, false, true, false);
        }
    }

    @Test
    public void returnsProviderStreamsBeforeTheDeadline() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            List<AdultStreamCandidate> result = AdultUnifiedPlatform.resolveWithTimeout(
                    executor, new TestSource() {
                        @Override public List<AdultStreamCandidate> resolve(AdultVideo video) {
                            return Collections.emptyList();
                        }
                    }, sampleVideo(), 1000L);
            assertNotNull(result);
            assertTrue(result.isEmpty());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    public void cancelsProviderResolutionWhenTheDeadlineExpires() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch stopped = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean(false);
        try {
            try {
                AdultUnifiedPlatform.resolveWithTimeout(executor, new TestSource() {
                    @Override public List<AdultStreamCandidate> resolve(AdultVideo video)
                            throws Exception {
                        started.countDown();
                        try {
                            new CountDownLatch(1).await();
                            return Collections.emptyList();
                        } catch (InterruptedException exception) {
                            interrupted.set(true);
                            throw exception;
                        } finally {
                            stopped.countDown();
                        }
                    }
                }, sampleVideo(), 250L);
                fail("Expected provider resolution to time out");
            } catch (TimeoutException expected) {
                assertTrue(started.await(1, TimeUnit.SECONDS));
                assertTrue(stopped.await(1, TimeUnit.SECONDS));
                assertTrue(interrupted.get());
            }
        } finally {
            executor.shutdownNow();
        }
    }
}
