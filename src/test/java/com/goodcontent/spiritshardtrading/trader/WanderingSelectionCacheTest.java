package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.spirit.SpiritKind;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WanderingSelectionCacheTest {
    @Test void repeatedReadsReuseSelectionOnlyWhileOwnerTickAndThemeAgree() {
        var cache = new WanderingTraderCatalogue.SelectionCache();
        var level = new Object();
        var id = UUID.randomUUID();
        var count = new AtomicInteger();
        java.util.function.Supplier<List<com.goodcontent.spiritshardtrading.config.WanderingPool.Row>> resolve = () -> {
            count.incrementAndGet();
            return List.of();
        };
        cache.select(level, 4, id, SpiritKind.POWER, resolve);
        cache.select(level, 4, id, SpiritKind.POWER, resolve);
        assertEquals(1, count.get());
        cache.select(level, 5, id, SpiritKind.POWER, resolve);
        cache.select(level, 5, id, SpiritKind.CONTROL, resolve);
        cache.invalidate();
        cache.select(level, 5, id, SpiritKind.CONTROL, resolve);
        cache.select(new Object(), 5, id, SpiritKind.CONTROL, resolve);
        assertEquals(5, count.get());
    }
}
