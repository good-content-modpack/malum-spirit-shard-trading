package com.goodcontent.spiritshardtrading.ops;

import static org.junit.jupiter.api.Assertions.*;

import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

final class ObservationalEconomyDataTest {
    @Test void successfulExchangesAggregateAndRoundTripWithoutPlayerIdentity() {
        var data = new ObservationalEconomyData();
        data.recordExchange(CurrencyIdentity.WORK, 2, "minecraft:villager");
        data.recordExchange(CurrencyIdentity.WORK, 3, "minecraft:villager");
        data.recordExchange(CurrencyIdentity.TEMPO, 1, "minecraft:wandering_trader");
        var restored = ObservationalEconomyData.load(data.save(new CompoundTag()));
        assertEquals(2, restored.exchanges().size());
        assertTrue(restored.exchanges().stream().anyMatch(e -> e.identity() == CurrencyIdentity.WORK && e.paid() == 5));
        assertTrue(restored.exchanges().stream().noneMatch(e -> e.merchant().contains("uuid") || e.merchant().contains("player")));
    }

    @Test void everyCounterSaturatesAndRetainsMaximumAcrossSave() {
        var data = new ObservationalEconomyData();
        var identity = CurrencyIdentity.POWER;
        for (int amount : new int[]{Integer.MAX_VALUE - 1, 9}) {
            data.recordRegion("foo", Map.of(identity, amount));
            data.recordPurchase(identity, amount);
            data.recordRelease(Map.of(identity, amount));
            data.recordExchange(identity, amount, "merchant");
        }
        var loaded = ObservationalEconomyData.load(data.save(new CompoundTag()));
        assertEquals(Integer.MAX_VALUE, loaded.regional().get("foo").get(identity));
        assertEquals(Integer.MAX_VALUE, loaded.purchases().get(identity));
        assertEquals(Integer.MAX_VALUE, loaded.released().get(identity));
        assertEquals(Integer.MAX_VALUE, loaded.exchanges().get(0).paid());
    }

    @Test void loaderCapsRegionsAndInvalidExchangeRowsDoNotCrowdOutValidOnes() {
        var save = new CompoundTag();
        var regions = new ListTag();
        for (int i = 0; i < 65; i++) {
            var region = new CompoundTag();
            region.putString("Name", "region-" + i);
            var counts = new CompoundTag();
            counts.putInt("power", 2);
            region.put("Values", counts);
            regions.add(region);
        }
        save.put("Regions", regions);
        var exchangeRows = new ListTag();
        for (int i = 0; i < 260; i++) {
            var exchange = new CompoundTag();
            exchange.putString("Identity", i == 259 ? "power" : (i % 2 == 0 ? "Power" : "unknown"));
            exchange.putString("Merchant", "merchant-" + i);
            exchange.putInt("Count", 1);
            exchangeRows.add(exchange);
        }
        save.put("Exchanges", exchangeRows);
        var loaded = ObservationalEconomyData.load(save);
        assertEquals(64, loaded.regional().size());
        assertFalse(loaded.regional().containsKey("region-64"));
        loaded.recordRegion("region-0", Map.of(CurrencyIdentity.POWER, 1));
        assertEquals(3, loaded.regional().get("region-0").get(CurrencyIdentity.POWER));
        assertEquals(java.util.List.of(new ObservationalSpiritExport.Exchange(CurrencyIdentity.POWER, 1, "merchant-259")), loaded.exchanges());
        assertEquals(1, loaded.save(new CompoundTag()).getList("Exchanges", Tag.TAG_COMPOUND).size());
    }

    @Test void unknownAndNewRowsAreBounded() {
        var data = new ObservationalEconomyData();
        data.recordExchange(null, 1, "minecraft:villager");
        data.recordExchange(CurrencyIdentity.WORK, 0, "minecraft:villager");
        for (int i = 0; i < 300; i++) data.recordExchange(CurrencyIdentity.WORK, 1, "merchant:" + i);
        assertEquals(256, data.exchanges().size());
    }
}
