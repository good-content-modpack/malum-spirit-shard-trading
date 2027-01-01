package com.goodcontent.spiritshardtrading.config;

import static org.junit.jupiter.api.Assertions.*;
import com.goodcontent.spiritshardtrading.config.WanderingPool.Bucket;
import com.goodcontent.spiritshardtrading.config.WanderingPool.Row;
import com.goodcontent.spiritshardtrading.spirit.SpiritKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

final class WanderingPoolTest {
    @Test void sourceGoodsProjectOntoFiveThemesAndOneMatchingFireEach() {
        assertEquals(311, WanderingPool.rowCount());
        assertEquals(288, document().rows().stream().filter(row -> !row.id().startsWith("utility-")).count());
        var all = new ArrayList<Row>();
        for (SpiritKind kind : SpiritKind.values()) {
            var rows = WanderingPool.rows(kind);
            all.addAll(rows);
            int sources = switch (kind) {
                case POWER, MOTION, ENDURANCE -> 2;
                case RENEWAL, CONTROL -> 1;
            };
            int utilities = kind == SpiritKind.CONTROL ? 3 : 5;
            assertEquals(36 * sources - (sources - 1) + utilities, rows.size());
            assertEquals(utilities, rows.stream().filter(row -> row.id().startsWith("utility-") && !row.renewable()).count());
            assertEquals(4 * sources, rows.stream().filter(row -> row.bucket() == Bucket.STAPLE).count());
            assertTrue(rows.stream().allMatch(row -> row.spirit().equals(kind.id())));
            var fire = rows.stream().filter(row -> row.bucket() == Bucket.CAMPFIRE).findFirst().orElseThrow();
            assertEquals("spirit_shard_trading:" + kind.id() + "_campfire", fire.result().id());
            assertEquals(1, fire.result().count());
            assertEquals(1, fire.cost());
            assertEquals(16, fire.maxUses());
            assertTrue(rows.stream().allMatch(row -> row.cost() >= 1 && row.cost() <= 64));
        }
        assertTrue(all.stream().noneMatch(row -> row.result().id().startsWith("exposure:")));
        assertTrue(WanderingPool.commodityStocks().stream().noneMatch(s -> s.item().startsWith("exposure:")));
        assertEquals(308, all.stream().map(row -> row.result().id()).distinct().count());
        assertEquals(220, all.stream().filter(row -> !row.result().id().startsWith("minecraft:")).count());
        assertTrue(all.stream().anyMatch(row -> row.cost() == 64));
        assertTrue(all.stream().noneMatch(row -> row.result().id().startsWith("service:")));
        Set<String> excluded = Set.of("minecraft:elytra", "rehooked:wood_hook", "minecraft:potion",
                "minecraft:enchanted_book", "minecraft:tipped_arrow", "minecraft:filled_map",
                "tconstruct:repair_kit", "additionalweaponry:wrench", "create:mechanical_crafter");
        assertTrue(all.stream().noneMatch(row -> excluded.contains(row.result().id())));
    }

    @Test void singleStackRepairsPreserveAvailableUnitsAndReplaceRetiredTwine() {
        var rows = document().rows();
        for (var id : List.of("pneumaticcraft:gun_ammo_explosive", "pneumaticcraft:gun_ammo_weighted",
                "pneumaticcraft:gun_ammo_incendiary", "pneumaticcraft:gun_ammo_ap", "create:sand_paper",
                "aether:cold_parachute", "supplementaries:rope_arrow", "starcatcher:bobber", "starcatcher:hook",
                "rats:plague_stew", "minecraft:writable_book", "hexerei:dried_sage_bundle")) {
            var row = rows.stream().filter(r -> id.equals(r.result().id())).findFirst().orElseThrow();
            assertEquals(1, row.result().count(), id);
            int units = switch (id) {
                case "pneumaticcraft:gun_ammo_weighted", "supplementaries:rope_arrow" -> 128;
                case "rats:plague_stew", "minecraft:writable_book" -> 16;
                case "create:sand_paper", "aether:cold_parachute", "starcatcher:bobber", "starcatcher:hook" -> 32;
                default -> 64;
            };
            assertEquals(units, row.maxUses(), id);
        }
        assertTrue(rows.stream().noneMatch(r -> r.result().id().equals("starcatcher:starcatcher_twine")));
        assertTrue(rows.stream().anyMatch(r -> r.result().id().equals("starcatcher:dripstone_bait")
                && r.kind() == SpiritKind.ENDURANCE && r.result().count() == 4));
    }

    @Test void originalGlobalCommodityCeilingsRemainExactlySixtyFourUnits() {
        var prior = WanderingPool.commodityStocks().stream()
                .filter(stock -> stock.scope() == WanderingPool.StockScope.ALL_MERCHANTS).toList();
        assertEquals(22, prior.size());
        assertEquals(64, prior.stream().mapToInt(WanderingPool.CommodityStock::units).sum());
        assertTrue(WanderingPool.commodityStocks().stream().filter(stock ->
                stock.scope() == WanderingPool.StockScope.SPIRIT_SALES).allMatch(stock -> stock.units() > 0));
    }

    private WanderingPool.Document document() {
        return WanderingPool.sourceDocument(); // validate authored rows, not a projected subset
    }

    @Test void rejectsDuplicateRowIdsOutputsInvalidPricesAndMissingFiniteStock() {
        var original = document();
        var rows = new ArrayList<>(original.rows());
        rows.set(1, rows.get(0));
        assertThrows(IllegalArgumentException.class, () -> WanderingPool.validate(
                new WanderingPool.Document(WanderingPool.SCHEMA, rows, original.commodityStocks())));
        var badPrice = new ArrayList<>(original.rows());
        Row row = badPrice.get(0);
        badPrice.set(0, new Row(row.id(), row.spirit(), row.bucket(), 65,
                row.result(), row.maxUses(), row.xp(), row.renewable()));
        assertThrows(IllegalArgumentException.class, () -> WanderingPool.validate(
                new WanderingPool.Document(WanderingPool.SCHEMA, badPrice, original.commodityStocks())));
        assertThrows(IllegalArgumentException.class, () -> WanderingPool.validate(
                new WanderingPool.Document(WanderingPool.SCHEMA, original.rows(), List.of())));
    }

    @Test void rejectsUnqualifiedFiniteItemEvenIfBothRowsUseTheSameAlias() {
        var original = document();
        var alias = replaceFiniteId(original, "minecraft:clock", "clock");
        assertThrows(IllegalArgumentException.class, () -> WanderingPool.validate(alias));
    }

    @Test void rejectsUtilityThatCollidesWithMergedCampfireAfterProjection() {
        var original = document();
        var collision = replaceFiniteId(original, "create:cogwheel", "spirit_shard_trading:power_campfire");
        var error = assertThrows(IllegalArgumentException.class, () -> WanderingPool.validate(collision));
        assertTrue(error.getMessage().contains("after theme projection"));
    }

    private WanderingPool.Document replaceFiniteId(WanderingPool.Document original, String prior, String replacement) {
        var rows = original.rows().stream().map(row -> row.result().id().equals(prior)
                ? new Row(row.id(), row.spirit(), row.bucket(), row.cost(), new EconomyPolicy.StackSpec(replacement, row.result().count()),
                    row.maxUses(), row.xp(), row.renewable()) : row).toList();
        var ceilings = original.commodityStocks().stream().map(stock -> stock.item().equals(prior)
                ? new WanderingPool.CommodityStock(replacement, stock.units(), stock.scope()) : stock).toList();
        assertNotEquals(original.rows(), rows);
        assertNotEquals(original.commodityStocks(), ceilings);
        return new WanderingPool.Document(WanderingPool.SCHEMA, rows, ceilings);
    }

    @Test void rejectsUnknownThemeInsteadOfSilentlyDefaultingAndGuardsFixedStaples() {
        var original = document();
        var badTheme = new ArrayList<>(original.rows());
        Row row = badTheme.get(0);
        badTheme.set(0, new Row(row.id(), "made_up", row.bucket(), row.cost(),
                row.result(), row.maxUses(), row.xp(), row.renewable()));
        assertThrows(IllegalArgumentException.class, () -> WanderingPool.validate(
                new WanderingPool.Document(WanderingPool.SCHEMA, badTheme, original.commodityStocks())));
        var badBucket = new ArrayList<>(original.rows());
        int staple = java.util.stream.IntStream.range(0, badBucket.size())
                .filter(i -> badBucket.get(i).bucket() == Bucket.STAPLE).findFirst().orElseThrow();
        Row s = badBucket.get(staple);
        badBucket.set(staple, new Row(s.id(), s.spirit(), Bucket.SUPPLY, s.cost(),
                s.result(), s.maxUses(), s.xp(), s.renewable()));
        assertThrows(IllegalArgumentException.class, () -> WanderingPool.validate(
                new WanderingPool.Document(WanderingPool.SCHEMA, badBucket, original.commodityStocks())));
    }
}
