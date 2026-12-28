package com.goodcontent.spiritshardtrading.visualharness;

final class MarketCapturePolicy {
    enum Decision { WAIT, READY, CANCEL }
    private Object screen;
    private int ticks;
    private int settled;

    static boolean correctRows(String capture, boolean complete, int total, int matches, int guiWidth) {
        if (!complete) return false;
        return switch (capture) {
            case "market-empty" -> total == 0 && matches == 0;
            case "market-no-matches" -> total > 0 && matches == 0;
            case "market-filtered" -> matches > 0 && matches < total;
            case "market-narrow" -> guiWidth <= 400 && total > 0 && matches == total;
            case "market-populated" -> total > 0 && matches == total;
            default -> false;
        };
    }

    Decision tick(Object currentScreen, boolean ready) {
        if (++ticks > 200 || screen != null && screen != currentScreen) return Decision.CANCEL;
        if (!ready || currentScreen == null) {
            settled = 0;
            return Decision.WAIT;
        }
        screen = currentScreen;
        return ++settled >= 30 ? Decision.READY : Decision.WAIT;
    }
}
