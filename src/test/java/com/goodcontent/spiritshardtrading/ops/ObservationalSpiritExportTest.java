package com.goodcontent.spiritshardtrading.ops;

import static org.junit.jupiter.api.Assertions.*;
import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class ObservationalSpiritExportTest {
    @Test void exportIsOptInAndPermissionGated() {
        var released = Map.of(CurrencyIdentity.IMPACT, 4);
        assertEquals("", ObservationalSpiritExport.csv(false, 4, released, List.of()));
        assertEquals("", ObservationalSpiritExport.json(true, 1, released, List.of()));
    }

    @Test void commandSucceedsForEmptyAndTradeOnlySnapshotsButNotDisabled() {
        var delivered = new java.util.ArrayList<String>();
        var failures = new java.util.ArrayList<String>();
        assertEquals(0, ObservationalExportCommand.emit(false, () -> fail("loaded disabled export"), delivered::add, failures::add));
        assertEquals(1, failures.size());
        assertTrue(delivered.isEmpty());
        var trade = new ObservationalSpiritExport.Exchange(CurrencyIdentity.POWER, 1, "merchant");
        for (var exchanges : List.of(List.<ObservationalSpiritExport.Exchange>of(), List.of(trade))) {
            assertEquals(1, ObservationalExportCommand.emit(true,
                    () -> ObservationalSpiritExport.json(true, 2, Map.of(), exchanges), delivered::add, failures::add));
            var result = com.google.gson.JsonParser.parseString(delivered.get(delivered.size() - 1)).getAsJsonObject();
            assertEquals(0, result.getAsJsonObject("released").size());
            assertEquals(exchanges.size(), result.getAsJsonArray("exchanges").size());
        }
        assertEquals(1, failures.size());
    }

    @Test void csvQuotesCrAndLfInMerchantCellsEvenWithoutCommaOrQuote() {
        var merchantOne = new ObservationalSpiritExport.Exchange(CurrencyIdentity.POWER, 1, "Camp\rTrader");
        var merchantTwo = new ObservationalSpiritExport.Exchange(CurrencyIdentity.POWER, 2, "Night\nTrader");
        assertEquals("kind,identity,value,merchant\nexchange,power,1,\"Camp\rTrader\"\nexchange,power,2,\"Night\nTrader\"\n",
                ObservationalSpiritExport.csv(true, 2, Map.of(), List.of(merchantOne, merchantTwo)));
    }

    @Test void exportReportsCompletedPhysicalReleases() {
        String json = ObservationalSpiritExport.json(true, 2,
                Map.of(CurrencyIdentity.IMPACT, 4, CurrencyIdentity.TEMPO, 3), List.of());
        assertTrue(json.contains("\"released\":{\"power\":4,\"motion\":3}"));
        assertFalse(json.contains("\"pending\""));
    }

    @Test void exchangesContainOnlyExplicitSuccessfulObservations() {
        var exchange = new ObservationalSpiritExport.Exchange(CurrencyIdentity.WORK, 2, "minecraft:villager");
        String csv = ObservationalSpiritExport.csv(true, 2, Map.of(), List.of(exchange));
        assertTrue(csv.contains("exchange,power,2,minecraft:villager"));
        assertFalse(csv.contains("motive"));
        assertFalse(csv.contains("private"));
    }

    @Test void merchantAndRegionControlCharactersRoundTripThroughJsonEscapes() {
        String key = "literal\n\r\t\b\f\"\\" + (char) 0 + (char) 31;
        String export = ObservationalSpiritExport.json(true, 2, Map.of(),
                List.of(new ObservationalSpiritExport.Exchange(CurrencyIdentity.POWER, 1, key)), 0L,
                Map.of(key, Map.of(CurrencyIdentity.POWER, 2)), Map.of());
        assertTrue(export.chars().noneMatch(c -> c < 32));
        var parsed = com.google.gson.JsonParser.parseString(export).getAsJsonObject();
        assertTrue(parsed.getAsJsonObject("regionalMix").has(key));
        assertEquals(key, parsed.getAsJsonArray("exchanges").get(0).getAsJsonObject().get("merchant").getAsString());
    }

    @Test void nonemptyRegionalAndPurchaseDataIsValidJson() {
        String json = ObservationalSpiritExport.json(true, 2, Map.of(), List.of(), 0L,
                Map.of("minecraft:plains", Map.of(CurrencyIdentity.IMPACT, 4)),
                Map.of(CurrencyIdentity.WORK, 2));
        var parsed = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
        assertEquals(4, parsed.getAsJsonObject("regionalMix").getAsJsonObject("minecraft:plains").get("power").getAsInt());
        assertEquals(2, parsed.getAsJsonObject("purchases").get("power").getAsInt());
    }
}
