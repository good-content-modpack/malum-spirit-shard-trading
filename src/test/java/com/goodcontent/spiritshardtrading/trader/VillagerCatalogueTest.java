package com.goodcontent.spiritshardtrading.trader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.goodcontent.spiritshardtrading.config.EconomyPolicy;
import com.goodcontent.spiritshardtrading.spirit.SpiritKind;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.entity.npc.VillagerTrades;
import org.junit.jupiter.api.Test;

final class VillagerCatalogueTest {
    @Test void onlyExplicitEmptyRecipeListCanBeReset() {
        var saved = new net.minecraft.nbt.CompoundTag();
        var offers = new net.minecraft.nbt.CompoundTag();
        assertFalse(VillagerCatalogue.hasExplicitEmptyOffers(saved));
        saved.put("Offers", offers);
        assertFalse(VillagerCatalogue.hasExplicitEmptyOffers(saved));
        offers.putString("Recipes", "not a list");
        assertFalse(VillagerCatalogue.hasExplicitEmptyOffers(saved));
        var recipes = new net.minecraft.nbt.ListTag();
        offers.put("Recipes", recipes);
        assertTrue(VillagerCatalogue.hasExplicitEmptyOffers(saved));
        recipes.add(net.minecraft.nbt.StringTag.valueOf("not a merchant row"));
        assertFalse(VillagerCatalogue.hasExplicitEmptyOffers(saved));
        recipes.clear();
        recipes.add(new net.minecraft.nbt.CompoundTag());
        assertFalse(VillagerCatalogue.hasExplicitEmptyOffers(saved));
    }

    @Test void forgeTradeEventHandlerIsRegisteredInProduction() throws Exception {
        String entrypoint = Files.readString(Path.of(
                "src/main/java/com/goodcontent/spiritshardtrading/BetterSpiritCommerce.java"));
        assertTrue(entrypoint.contains("MinecraftForge.EVENT_BUS.register(VillagerCatalogue.class);"),
                "The catalogue listings do not reach villagers unless the Forge event handler is registered");
    }

    @Test void catalogueHasThirtyFiveRowsForEverySpiritProfession() {
        assertEquals(280, VillagerCatalogue.rowCount());
        assertTrue(VillagerCatalogue.allRowsUseExactlyOneSpiritSide());
    }

    @Test void nonEconomyProfessionPreservesExistingListings() {
        Map<Integer, List<VillagerTrades.ItemListing>> trades = new HashMap<>();
        VillagerTrades.ItemListing sentinel = (entity, random) -> null;
        trades.put(1, new ArrayList<>(List.of(sentinel)));

        assertFalse(VillagerCatalogue.replaceListings(null, trades));

        assertEquals(1, trades.size());
        assertEquals(List.of(sentinel), trades.get(1));
    }

    @Test void authoredReplacementKeepsAllGoodsForFiveMergedPaymentProfessions() {
        assertEquals(5, SpiritKind.values().length);
        for (SpiritKind kind : SpiritKind.values()) {
            Map<Integer, List<VillagerTrades.ItemListing>> trades = new HashMap<>();
            VillagerTrades.ItemListing sentinel = (entity, random) -> null;
            trades.put(1, new ArrayList<>(List.of(sentinel)));

            assertTrue(VillagerCatalogue.replaceListings(kind, trades), kind.id());

            assertFalse(trades.values().stream().anyMatch(listings -> listings.contains(sentinel)), kind.id());
            int sources = switch (kind) {
                case POWER, MOTION, ENDURANCE -> 2;
                case RENEWAL, CONTROL -> 1;
            };
            assertEquals(35 * sources, trades.values().stream().mapToInt(List::size).sum(), kind.id());
            assertEquals(EconomyPolicy.villagerRows(kind).stream().filter(row -> row.level() == 2).count(),
                    trades.get(2).size(), "A surveyed map must not replace an apprentice goods draw");
        }
    }
}
