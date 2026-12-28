package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.api.RenewableAcquisitionPolicy;
import com.goodcontent.spiritshardtrading.mixin.LocalMarketMerchantMenuAccessor;
import com.goodcontent.spiritshardtrading.mixin.VillagerTradingInvoker;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Server-side view and validation for the nearby Local Market. */
public final class LocalMarket {
    public static final double RANGE = 8.0D;
    static final int MAX_OFFERS = 256;
    private LocalMarket() {}

    static boolean validOfferIndex(int index) { return index >= 0 && index < MAX_OFFERS; }

    public record Row(UUID merchant, int offerIndex, String merchantName, int x, int y, int z, String payment,
                      String result, String identity, int usesRemaining, ItemStack costA, ItemStack costB,
                      ItemStack resultStack) {}

    public static List<Row> snapshot(ServerPlayer player) {
        List<Row> rows = new ArrayList<>();
        List<AbstractVillager> merchants = new ArrayList<>();
        player.serverLevel().getEntities(EntityTypeTest.forClass(AbstractVillager.class), player.getBoundingBox().inflate(RANGE),
                merchant -> eligible(player, merchant), merchants, 64);
        for (AbstractVillager merchant : merchants) {
            if (!eligible(player, merchant)) continue;
            MerchantOffers offers = merchant.getOffers();
            if (!eligible(player, merchant)) continue;
            var where = merchant.blockPosition();
            String name = bounded(merchant.getDisplayName().getString(), 128);
            BuyerPrice buyer = buyerPrice(player, merchant);
            for (int index = 0; index < offers.size() && validOfferIndex(index); index++) {
                if (rows.size() == MAX_OFFERS) return sorted(rows);
                MerchantOffer offer = offers.get(index);
                if (offer.isOutOfStock() || !RenewableAcquisitionPolicy.allowsMerchant(merchant, offer.getResult())) continue;
                int nativeRemaining = Math.max(0, offer.getMaxUses() - offer.getUses());
                int availableTrades = AuthoredMerchantStock.availableTrades(
                        merchant, offer, player.serverLevel(), nativeRemaining);
                if (availableTrades <= 0) continue;
                MerchantOffer quote = quote(offer, buyer);
                rows.add(new Row(merchant.getUUID(), index, name, where.getX(), where.getY(), where.getZ(),
                        bounded(paymentLabel(quote), 256), bounded(itemLabel(quote.getResult()), 256), identity(quote),
                        availableTrades, quote.getCostA().copy(), quote.getCostB().copy(), quote.getResult().copy()));
            }
        }
        return sorted(rows);
    }

    static List<Row> sorted(List<Row> rows) {
        rows.sort(Comparator.comparing(Row::result, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Row::merchantName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(Row::merchant).thenComparingInt(Row::offerIndex));
        return List.copyOf(rows);
    }

    static boolean matches(Row row, String query) {
        String needle = query.strip().toLowerCase(Locale.ROOT);
        return needle.isEmpty() || row.result().toLowerCase(Locale.ROOT).contains(needle)
                || row.payment().toLowerCase(Locale.ROOT).contains(needle)
                || row.merchantName().toLowerCase(Locale.ROOT).contains(needle);
    }

    public static boolean validSelection(ServerPlayer player, UUID merchantId, int offerIndex, String expectedIdentity) {
        if (player == null || merchantId == null || !validOfferIndex(offerIndex)
                || expectedIdentity == null || expectedIdentity.length() > 512) return false;
        Entity entity = player.serverLevel().getEntity(merchantId);
        if (!(entity instanceof AbstractVillager merchant) || !eligible(player, merchant)) return false;
        MerchantOffers offers = merchant.getOffers();
        if (!eligible(player, merchant) || offerIndex >= offers.size()) return false;
        MerchantOffer offer = offers.get(offerIndex);
        boolean hasFiniteStock = AuthoredMerchantStock.canPickup(merchant, offer, player.serverLevel());
        return RenewableAcquisitionPolicy.allowsMerchant(merchant, offer.getResult())
                && accepts(true, true, true, merchant.distanceToSqr(player), offerIndex, true, !offer.isOutOfStock(),
                hasFiniteStock, offer.getUses(), offer.getMaxUses(), identity(quote(offer, buyerPrice(player, merchant))), expectedIdentity);
    }

    static boolean accepts(boolean merchant, boolean alive, boolean sameDimension, double distanceSquared,
                           int index, boolean offerExists, boolean inStock, boolean finiteStockAvailable,
                           int uses, int maxUses,
                           String currentIdentity, String expectedIdentity) {
        return merchant && alive && sameDimension && distanceSquared <= RANGE * RANGE
                && validOfferIndex(index) && offerExists && inStock && finiteStockAvailable
                && maxUses > 0 && uses < maxUses
                && expectedIdentity != null && currentIdentity.equals(expectedIdentity);
    }

    public static void openSelected(ServerPlayer player, UUID merchantId, int offerIndex, String expectedIdentity) {
        if (!validSelection(player, merchantId, offerIndex, expectedIdentity)) {
            LocalMarketNetwork.sendStale(player);
            return;
        }
        AbstractVillager merchant = (AbstractVillager) player.serverLevel().getEntity(merchantId);
        MerchantMenu menu = ownedMenu(player, merchant);
        if (menu == null) {
            // Close first: MerchantMenu.removed clears its merchant owner and resets prices.
            if (player.containerMenu != player.inventoryMenu) player.closeContainer();
            if (player.containerMenu != player.inventoryMenu || !validSelection(player, merchantId, offerIndex, expectedIdentity)
                    || !eligible(player, merchant) || merchant.getTradingPlayer() != null) {
                LocalMarketNetwork.sendStale(player);
                return;
            }
            if (merchant instanceof Villager villager) {
                ((VillagerTradingInvoker) villager).spiritShardTrading$startTrading(player);
            } else {
                merchant.setTradingPlayer(player);
                merchant.openTradingScreen(player, merchant.getDisplayName(), 1);
            }
            menu = ownedMenu(player, merchant);
            if (menu == null) {
                if (merchant.getTradingPlayer() == player) merchant.setTradingPlayer(null);
                LocalMarketNetwork.sendStale(player);
                return;
            }
        }
        // A native price or offer may change when the menu opens. Do not auto-fill
        // a different trade. The now-open vanilla screen displays the new price.
        if (!validSelection(player, merchantId, offerIndex, expectedIdentity) || ownedMenu(player, merchant) != menu) {
            player.displayClientMessage(net.minecraft.network.chat.Component.translatable("screen.spirit_shard_trading.local_market.stale"), true);
            LocalMarketNetwork.sendStale(player);
            return;
        }
        menu.setSelectionHint(offerIndex);
        menu.tryMoveItems(offerIndex);
        menu.broadcastChanges();
        LocalMarketNetwork.sendSelection(player, menu.containerId, offerIndex);
    }

    private static MerchantMenu ownedMenu(ServerPlayer buyer, AbstractVillager merchant) {
        return buyer.containerMenu instanceof MerchantMenu menu && merchant.getTradingPlayer() == buyer
                && ((LocalMarketMerchantMenuAccessor) menu).spiritShardTrading$merchant() == merchant ? menu : null;
    }

    private static boolean eligible(ServerPlayer buyer, AbstractVillager merchant) {
        return buyer.isAlive() && !buyer.isSpectator() && merchant.isAlive() && !merchant.isRemoved()
                && !merchant.isBaby() && !merchant.isSleeping() && merchant.level() == buyer.serverLevel()
                && merchant.distanceToSqr(buyer) <= RANGE * RANGE && buyerAllowed(merchant.getTradingPlayer(), buyer);
    }

    static boolean buyerAllowed(Object owner, Object buyer) { return owner == null || owner == buyer; }

    private record BuyerPrice(int reputation, int heroAmplifier) {}

    private static BuyerPrice buyerPrice(ServerPlayer player, AbstractVillager merchant) {
        if (!(merchant instanceof Villager villager) || merchant.getTradingPlayer() != null) return null;
        var hero = player.getEffect(MobEffects.HERO_OF_THE_VILLAGE);
        return new BuyerPrice(villager.getPlayerReputation(player), hero == null ? -1 : hero.getAmplifier());
    }

    private static MerchantOffer quote(MerchantOffer live, BuyerPrice buyer) {
        if (buyer == null) return live; // current customer's prices were already set by vanilla
        var result = new MerchantOffer(live.getBaseCostA(), live.getCostB(), live.getResult(), live.getUses(),
                live.getMaxUses(), live.getXp(), live.getPriceMultiplier(), live.getDemand());
        result.setSpecialPriceDiff(live.getSpecialPriceDiff() + priceAdjustment(live.getBaseCostA().getCount(),
                live.getPriceMultiplier(), buyer.reputation(), buyer.heroAmplifier()));
        return result;
    }

    /** Mirrors pinned 1.20.1 Villager.updateSpecialPrices without changing a merchant preview. */
    static int priceAdjustment(int baseCost, float multiplier, int reputation, int heroAmplifier) {
        int adjustment = -Mth.floor(reputation * multiplier);
        if (heroAmplifier >= 0) adjustment -= Math.max(1, (int) Math.floor((0.3D + 0.0625D * heroAmplifier) * baseCost));
        return adjustment;
    }

    static String identity(MerchantOffer offer) {
        String value = stackIdentity(offer.getBaseCostA()) + '|' + stackIdentity(offer.getCostB()) + '|'
                + stackIdentity(offer.getCostA()) + '|' + stackIdentity(offer.getResult()) + '|'
                + offer.getUses() + '|' + offer.getMaxUses() + '|' + offer.getSpecialPriceDiff() + '|'
                + offer.getDemand() + '|' + offer.getPriceMultiplier();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static String stackIdentity(ItemStack stack) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id + "*" + stack.getCount() + "*" + stack.getTag();
    }

    private static String paymentLabel(MerchantOffer offer) {
        String first = itemLabel(offer.getCostA());
        if (offer.getCostB().isEmpty()) return first;
        return first + " + " + itemLabel(offer.getCostB());
    }

    private static String itemLabel(ItemStack stack) {
        return stack.getCount() + " × " + stack.getHoverName().getString();
    }

    private static String bounded(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
