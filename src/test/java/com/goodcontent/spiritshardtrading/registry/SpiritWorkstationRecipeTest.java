package com.goodcontent.spiritshardtrading.registry;

import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

final class SpiritWorkstationRecipeTest {
    @Test void retiredJobSitesDoNotShipRecipesOrBlockAssets() {
        for (String station : List.of("aerial_waypost", "aqueous_font", "arcane_scriptorium", "earthen_workbench",
                "infernal_kiln", "sacred_reliquary", "tempo_metronome", "wicked_effigy")) {
            for (String directory : List.of("/data/spirit_shard_trading/recipes/",
                    "/data/spirit_shard_trading/loot_tables/blocks/",
                    "/assets/spirit_shard_trading/blockstates/", "/assets/spirit_shard_trading/models/block/",
                    "/assets/spirit_shard_trading/models/item/")) {
                String path = directory + station + ".json";
                assertNull(getClass().getResource(path), "Retired job site still ships " + path);
            }
        }
    }
}
