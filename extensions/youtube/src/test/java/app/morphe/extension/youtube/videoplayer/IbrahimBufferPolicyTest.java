package app.morphe.extension.youtube.videoplayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class IbrahimBufferPolicyTest {
    @Test
    public void startsNormallyBelowForwardTarget() {
        assertFalse(IbrahimBufferPolicy.shouldPauseLoading(false, 9_000_000L, 12, 6));
    }

    @Test
    public void pausesAtForwardTarget() {
        assertTrue(IbrahimBufferPolicy.shouldPauseLoading(false, 12_000_000L, 12, 6));
    }

    @Test
    public void remainsPausedBetweenForwardAndResumeThresholds() {
        assertTrue(IbrahimBufferPolicy.shouldPauseLoading(true, 8_000_000L, 12, 6));
    }

    @Test
    public void resumesAtTheResumeThreshold() {
        assertFalse(IbrahimBufferPolicy.shouldPauseLoading(true, 6_000_000L, 12, 6));
    }

    @Test
    public void stopsAgainAfterTheBufferRefills() {
        boolean paused = IbrahimBufferPolicy.shouldPauseLoading(false, 12_000_000L, 12, 6);
        assertTrue(paused);
        paused = IbrahimBufferPolicy.shouldPauseLoading(paused, 8_000_000L, 12, 6);
        assertTrue(paused);
        paused = IbrahimBufferPolicy.shouldPauseLoading(paused, 6_000_000L, 12, 6);
        assertFalse(paused);
        paused = IbrahimBufferPolicy.shouldPauseLoading(paused, 12_000_000L, 12, 6);
        assertTrue(paused);
    }

    @Test
    public void pauseSignalDoesNotTouchByteOrMemoryLimits() {
        assertEquals(600_000_000L, IbrahimBufferPolicy.stopSignal(12_000_000L, true));
        assertEquals(4_000_000L, IbrahimBufferPolicy.stopSignal(4_000_000L, false));
    }
}
