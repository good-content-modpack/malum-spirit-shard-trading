package com.goodcontent.spiritshardtrading.visualharness;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.goodcontent.spiritshardtrading.visualharness.MarketCapturePolicy.Decision.*;

class MarketCapturePolicyTest {
    @Test void completedSnapshotMustMatchEachRequestedScene() {
        assertFalse(MarketCapturePolicy.correctRows("market-empty", true, 5, 5, 800));
        assertTrue(MarketCapturePolicy.correctRows("market-empty", true, 0, 0, 800));
        assertFalse(MarketCapturePolicy.correctRows("market-filtered", false, 8, 1, 800));
        assertFalse(MarketCapturePolicy.correctRows("market-filtered", true, 8, 8, 800));
        assertTrue(MarketCapturePolicy.correctRows("market-filtered", true, 8, 1, 800));
        assertFalse(MarketCapturePolicy.correctRows("market-no-matches", true, 0, 0, 800));
        assertTrue(MarketCapturePolicy.correctRows("market-no-matches", true, 8, 0, 800));
        assertFalse(MarketCapturePolicy.correctRows("market-narrow", true, 8, 8, 800));
        assertTrue(MarketCapturePolicy.correctRows("market-narrow", true, 8, 8, 320));
    }

    @Test void captureRequiresContinuousReadinessOnTheExactScreen() {
        var screen = new Object();
        var policy = new MarketCapturePolicy();
        for (int i = 0; i < 40; i++) assertEquals(WAIT, policy.tick(screen, false));
        for (int i = 0; i < 29; i++) assertEquals(WAIT, policy.tick(screen, true));
        assertEquals(WAIT, policy.tick(screen, false));
        for (int i = 0; i < 29; i++) assertEquals(WAIT, policy.tick(screen, true));
        assertEquals(READY, policy.tick(screen, true));
        var replaced = new MarketCapturePolicy();
        assertEquals(WAIT, replaced.tick(screen, true));
        assertEquals(CANCEL, replaced.tick(new Object(), true));
    }
}
