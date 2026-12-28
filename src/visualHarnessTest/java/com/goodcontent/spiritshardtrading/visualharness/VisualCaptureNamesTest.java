package com.goodcontent.spiritshardtrading.visualharness;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VisualCaptureNamesTest {
    @Test void bothVisualChannelsOnlyAcceptSingleAuthoredFileNames() {
        for (String path : new String[]{"", "../view", "views/front", "views\\front", ".", "view.png", "View"}) {
            assertFalse(VisualCaptureNames.camp(path), path);
            assertFalse(VisualCaptureNames.market(path), path);
        }
        assertTrue(VisualCaptureNames.camp("day-front-3"));
        assertTrue(VisualCaptureNames.camp("n".repeat(60)));
        assertFalse(VisualCaptureNames.camp("n".repeat(61)));
        assertTrue(VisualCaptureNames.market("market-selected"));
        assertFalse(VisualCaptureNames.market("market-other"));
    }
}
