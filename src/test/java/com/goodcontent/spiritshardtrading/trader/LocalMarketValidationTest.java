package com.goodcontent.spiritshardtrading.trader;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalMarketValidationTest {
    private static final String IDENTITY = "real-offer-and-price";

    private boolean accepts(boolean merchant, boolean alive, boolean sameDimension, double distanceSquared,
                            int index, boolean offerExists, boolean inStock, int uses, int maxUses, String identity) {
        return LocalMarket.accepts(merchant, alive, sameDimension, distanceSquared, index,
                offerExists, inStock, true, uses, maxUses, identity, IDENTITY);
    }

    @Test void acceptsOnlyTheSameLiveNearbyInStockOffer() {
        assertTrue(accepts(true, true, true, 64, 0, true, true, 1, 2, IDENTITY));
        assertFalse(accepts(true, true, false, 1, 0, true, true, 1, 2, IDENTITY));
        assertFalse(accepts(true, true, true, 64.01, 0, true, true, 1, 2, IDENTITY));
        assertFalse(accepts(false, true, true, 1, 0, true, true, 1, 2, IDENTITY));
        assertFalse(accepts(true, false, true, 1, 0, true, true, 1, 2, IDENTITY));
        assertFalse(accepts(true, true, true, 1, -1, true, true, 1, 2, IDENTITY));
        assertFalse(accepts(true, true, true, 1, 4, false, true, 1, 2, IDENTITY));
        assertFalse(accepts(true, true, true, 1, 0, true, false, 2, 2, IDENTITY));
        assertFalse(accepts(true, true, true, 1, 0, true, true, 2, 2, IDENTITY));
        assertFalse(accepts(true, true, true, 1, 0, true, true, 0, 0, IDENTITY));
        assertFalse(accepts(true, true, true, 1, 0, true, true, 1, 2, "changed-price-or-offer"));
    }

    @Test void ownersAreExactAndPricesDependOnTheBuyer() {
        Object first = new Object();
        Object second = new Object();
        assertTrue(LocalMarket.buyerAllowed(null, second));
        assertTrue(LocalMarket.buyerAllowed(first, first));
        assertFalse(LocalMarket.buyerAllowed(first, second));
        assertEquals(-8, LocalMarket.priceAdjustment(20, 0.1f, 20, 0));
        assertEquals(2, LocalMarket.priceAdjustment(20, 0.1f, -20, -1));
        assertEquals(-1, LocalMarket.priceAdjustment(1, 0f, 0, 0));
    }

    @Test void offerOffsetNeverLeavesTheFullWindow() {
        assertEquals(0, LocalMarketClient.offerWindowStart(5, 4));
        assertEquals(0, LocalMarketClient.offerWindowStart(7, 6));
        assertEquals(1, LocalMarketClient.offerWindowStart(8, 7));
        assertEquals(5, LocalMarketClient.offerWindowStart(12, 11));
    }

    @Test void oneSharedBudgetCoalescesRefreshAndStaleSelectionBursts() {
        var budget = new LocalMarketWorkBudget();
        assertTrue(budget.admit(100, LocalMarketWorkBudget.Action.REFRESH));
        assertTrue(budget.admit(101, LocalMarketWorkBudget.Action.SELECT));
        for (int i = 0; i < 100; i++) {
            assertFalse(budget.admit(105, LocalMarketWorkBudget.Action.REFRESH));
            assertFalse(budget.admit(105, LocalMarketWorkBudget.Action.SELECT));
        }
        assertTrue(budget.admit(110, LocalMarketWorkBudget.Action.SELECT));
    }

    @Test void rejectsOfferWhenSharedFiniteStockWasExhaustedAfterSnapshot() {
        assertFalse(LocalMarket.accepts(true, true, true, 1, 0, true, true, false,
                0, 2, IDENTITY, IDENTITY));
        assertTrue(LocalMarket.accepts(true, true, true, 1, 0, true, true, true,
                0, 2, IDENTITY, IDENTITY));
    }
}
