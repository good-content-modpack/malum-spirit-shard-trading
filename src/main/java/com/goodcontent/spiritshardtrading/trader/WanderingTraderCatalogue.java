package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.api.RenewableAcquisitionPolicy;
import com.goodcontent.spiritshardtrading.config.WanderingPool;
import com.goodcontent.spiritshardtrading.config.WanderingPool.Row;
import com.goodcontent.spiritshardtrading.registry.CurrencyItems;
import com.goodcontent.spiritshardtrading.spirit.SpiritKind;
import com.goodcontent.timedexpeditions.trade.DimensionalFontMapTrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.event.village.WandererTradesEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** Twelve sampled themed goods plus the matching fire; native eggs and Font maps stay separate. */
public final class WanderingTraderCatalogue {
    private WanderingTraderCatalogue() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void register(final WandererTradesEvent event) {
        event.getGenericTrades().clear();
        event.getRareTrades().clear();
        for (int index = 0; index < 5; index++) event.getGenericTrades().add(new BootstrapListing());
        event.getRareTrades().add(new BootstrapListing());
    }

    /** Owned by one trader. Revalidate current policy on the next tick or a stock/theme change. */
    public static final class SelectionCache {
        private Object level;
        private long tick;
        private java.util.UUID trader;
        private SpiritKind kind;
        private List<Row> rows;

        List<Row> select(Object level, long tick, java.util.UUID trader, SpiritKind kind, java.util.function.Supplier<List<Row>> resolve) {
            if (rows == null || this.level != level || this.tick != tick || !trader.equals(this.trader) || this.kind != kind) {
                rows = List.copyOf(resolve.get());
                this.level = level;
                this.tick = tick;
                this.trader = trader;
                this.kind = kind;
            }
            return rows;
        }

        void invalidate() { rows = null; }
    }

    public static void ensureThemedOffers(final WanderingTrader trader, final MerchantOffers offers) {
        ensureThemedOffers(trader, offers, null);
    }

    public static void ensureThemedOffers(WanderingTrader trader, MerchantOffers offers, SelectionCache cache) {
        WanderingTraderTheme theme = WanderingTraderTheme.fromId(
                trader.getPersistentData().getString(WanderingTraderVisits.THEME_TAG));
        if (theme == null) theme = WanderingTraderTheme.forUuid(trader.getUUID());
        SpiritKind spirit = theme.spirit();
        Item payment = CurrencyItems.item(theme.currencyIdentity()).get();
        Set<String> allowed = FontTradeAffinity.destinations(spirit);
        boolean removed = offers.removeIf(offer -> !RenewableAcquisitionPolicy.allowsMerchant(trader, offer.getResult()));
        if (removed && cache != null) cache.invalidate();
        List<Row> selected = cache != null && trader.level() instanceof ServerLevel level
                ? cache.select(level, level.getGameTime(), trader.getUUID(), spirit, () -> selectedRows(trader, spirit))
                : selectedRows(trader, spirit);
        if (!hasSelectedCatalogue(offers, selected, payment, allowed, trader)) {
            rebuildPreservingUses(offers, selected, payment, allowed, trader);
        }
        VillageStarterOffer.normalize(offers, payment, VillagerCatalogue.professionId(spirit), false);
        appendFontOfferIfAvailable(trader, offers, payment, spirit);
    }

    /** UUID and theme are persisted by vanilla/the visit owner; no RNG is consumed on reopening. */
    static List<Row> selectedRows(final WanderingTrader trader, final SpiritKind kind) {
        return WanderingOfferSelector.select(WanderingPool.rows(kind), trader.getUUID(), row -> {
            ResourceLocation id = new ResourceLocation(row.result().id());
            if (!ForgeRegistries.ITEMS.containsKey(id)) return false;
            ItemStack output = outputFor(row);
            return !output.isEmpty() && RenewableAcquisitionPolicy.allows(output);
        });
    }

    private static ItemStack outputFor(final Row row) {
        Item result = ForgeRegistries.ITEMS.getValue(new ResourceLocation(row.result().id()));
        if (result == null || result == Items.AIR) return ItemStack.EMPTY;
        ItemStack output = result.getDefaultInstance();
        // Different provider versions can change stackability. Never sell an invalid stack
        // or silently charge the advertised price for a truncated one.
        if (row.result().count() > output.getMaxStackSize()) return ItemStack.EMPTY;
        output.setCount(row.result().count());
        if (output.is(Items.FIREWORK_ROCKET)) {
            output.getOrCreateTagElement("Fireworks").putByte("Flight", (byte) 1);
            output.getOrCreateTagElement("Fireworks").remove("Explosions");
        }
        return output;
    }

    private static boolean hasSelectedCatalogue(final MerchantOffers offers, final List<Row> selected,
                                                 final Item payment, final Set<String> allowed,
                                                 final WanderingTrader trader) {
        Map<ResourceLocation, Row> remaining = new HashMap<>();
        for (Row row : selected) remaining.put(new ResourceLocation(row.result().id()), row);
        boolean egg = false, map = false;
        for (MerchantOffer offer : offers) {
            if (offer.getResult().is(Items.VILLAGER_SPAWN_EGG)) {
                if (egg) return false;
                egg = true;
            } else if (hasFontMarker(offer)) {
                if (map || !preservableFontOffer(offer, payment, allowed, trader)) return false;
                map = true;
            } else {
                Row row = remaining.remove(ForgeRegistries.ITEMS.getKey(offer.getResult().getItem()));
                if (row == null || !offer.getBaseCostA().is(payment)
                        || offer.getBaseCostA().getCount() != row.cost() || !offer.getCostB().isEmpty()
                        || offer.getResult().getCount() != row.result().count()
                        || offer.getMaxUses() != row.maxUses() || !validNativeState(offer.getResult())) return false;
            }
        }
        return remaining.isEmpty();
    }

    private static boolean validNativeState(final ItemStack stack) {
        return !stack.is(Items.FIREWORK_ROCKET)
                || stack.getTag() != null && stack.getTag().getCompound("Fireworks").getByte("Flight") == 1
                && !stack.getTag().getCompound("Fireworks").contains("Explosions");
    }

    /** Also carries already-spent units when migrating old menus or repairing foreign listings. */
    private static void rebuildPreservingUses(final MerchantOffers offers, final List<Row> selected,
                                              final Item payment, final Set<String> allowed,
                                              final WanderingTrader trader) {
        Map<ResourceLocation, Long> spentUnits = new HashMap<>();
        List<MerchantOffer> special = new ArrayList<>();
        MerchantOffer map = null;
        for (MerchantOffer old : offers) {
            ResourceLocation id = ForgeRegistries.ITEMS.getKey(old.getResult().getItem());
            if (old.getResult().is(Items.VILLAGER_SPAWN_EGG)) {
                special.add(old); // canonicalized together afterward, preserving any spent use
            } else if (hasFontMarker(old)) {
                if (preservableFontOffer(old, payment, allowed, trader)
                        && (map == null || map.getUses() < old.getUses())) map = old;
            } else if (id != null) {
                spentUnits.merge(id, (long) Math.max(0, old.getUses()) * old.getResult().getCount(), Long::sum);
            }
        }
        offers.clear();
        for (Row row : selected) {
            ItemStack output = outputFor(row);
            if (payment == null || output.isEmpty() || !RenewableAcquisitionPolicy.allows(output)) continue;
            long spent = spentUnits.getOrDefault(ForgeRegistries.ITEMS.getKey(output.getItem()), 0L);
            int uses = (int) Math.min(row.maxUses(), (spent + row.result().count() - 1) / row.result().count());
            MerchantOffer offer = new MerchantOffer(new ItemStack(payment, row.cost()), ItemStack.EMPTY,
                    output, uses, row.maxUses(), row.xp(), 0.0F);
            offers.add(offer);
        }
        offers.addAll(special);
        if (map != null) offers.add(map);
    }

    /** Adds a genuine surveyed Font map without rebuilding/resetting selected goods. */
    static boolean appendFontOfferIfAvailable(final WanderingTrader trader, final MerchantOffers offers,
                                              final Item payment, final SpiritKind spirit) {
        if (payment == null || !(trader.level() instanceof ServerLevel level)) return false;
        Set<String> allowed = FontTradeAffinity.destinations(spirit);
        DimensionalFontMapTrades.setSellerDefinitionIds(trader.getPersistentData(), allowed);
        if (offers.stream().anyMatch(offer -> preservableFontOffer(offer, payment, allowed, trader))) return false;
        Set<String> soldTypes = DimensionalFontMapTrades.soldDefinitionIds(trader.getPersistentData());
        MerchantOffer mapOffer = DimensionalFontMapTrades.authoredSellerOffer(
                level, trader.blockPosition(), 6, payment, soldTypes, allowed);
        return mapOffer != null && RenewableAcquisitionPolicy.allowsMerchant(trader, mapOffer.getResult())
                && appendFontOffer(offers, mapOffer, allowed);
    }

    static boolean appendFontOffer(MerchantOffers offers, MerchantOffer mapOffer, Set<String> allowed) {
        if (mapOffer == null || !isFontMapOffer(mapOffer, allowed)
                || offers.stream().anyMatch(offer -> isFontMapOffer(offer, allowed))) return false;
        offers.add(mapOffer);
        return true;
    }

    private static final String FONT_DEFINITION = "timed_expeditions:font_definition_id";

    private static boolean hasFontMarker(MerchantOffer offer) {
        return offer.getResult().getTag() != null && offer.getResult().getTag().contains(FONT_DEFINITION);
    }

    static boolean isFontMapOffer(MerchantOffer offer, Set<String> allowed) {
        ItemStack result = offer.getResult();
        var tag = result.getTag();
        return result.is(Items.FILLED_MAP) && tag != null && tag.contains("map", Tag.TAG_INT)
                && tag.contains(FONT_DEFINITION, Tag.TAG_STRING) && !tag.getString(FONT_DEFINITION).isBlank()
                && allowed.contains(tag.getString(FONT_DEFINITION));
    }

    private static boolean preservableFontOffer(MerchantOffer offer, Item payment, Set<String> allowed, WanderingTrader trader) {
        return offer.getBaseCostA().is(payment) && isFontMapOffer(offer, allowed)
                && MapItem.getSavedData(offer.getResult(), trader.level()) != null;
    }

    public static int themeCount() { return WanderingTraderTheme.values().length; }
    public static int authoredRowCount() { return WanderingPool.rowCount(); }

    private record BootstrapListing() implements VillagerTrades.ItemListing {
        @Override public MerchantOffer getOffer(final Entity entity, final net.minecraft.util.RandomSource random) {
            WanderingTraderTheme theme = entity instanceof WanderingTrader trader
                    ? WanderingTraderTheme.fromId(trader.getPersistentData().getString(WanderingTraderVisits.THEME_TAG)) : null;
            if (theme == null && entity != null) theme = WanderingTraderTheme.forUuid(entity.getUUID());
            if (theme == null) theme = WanderingTraderTheme.RENEWAL;
            Item payment = CurrencyItems.item(theme.currencyIdentity()).get();
            return payment == null ? null : new MerchantOffer(new ItemStack(payment),
                    new ItemStack(Items.BREAD), 1, 0, 0.0F);
        }
    }
}
