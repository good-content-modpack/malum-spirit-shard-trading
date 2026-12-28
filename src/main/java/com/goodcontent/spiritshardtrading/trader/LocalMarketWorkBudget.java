package com.goodcontent.spiritshardtrading.trader;

/** Main-thread admission: at most one refresh and one selection (including stale refresh) per window. */
final class LocalMarketWorkBudget {
    static final long WINDOW_TICKS = 10;
    enum Action { REFRESH, SELECT }
    private long start = Long.MIN_VALUE;
    private int processed;

    boolean admit(long now, Action action) {
        if (start == Long.MIN_VALUE || now < start || now - start >= WINDOW_TICKS) {
            start = now;
            processed = 0;
        }
        int bit = 1 << action.ordinal();
        if ((processed & bit) != 0) return false;
        processed |= bit;
        return true;
    }
}
