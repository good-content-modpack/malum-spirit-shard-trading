package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.spirit.SpiritKind;
import com.goodcontent.spiritshardtrading.registry.CurrencyItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;

/** One matching-spirit purchase grants two eggs with the matching vanilla profession. */
public final class VillageStarterOffer {
    public static final int SPIRIT_COST = 2;
    public static final int VILLAGER_COUNT = 2;

    private VillageStarterOffer() {}

    public static void ensurePresent(final WanderingTrader trader, final MerchantOffers offers) {
        WanderingTraderTheme theme = WanderingTraderTheme.fromId(trader.getPersistentData().getString(WanderingTraderVisits.THEME_TAG));
        if (theme == null) return;
        SpiritKind kind = theme.spirit();
        normalize(offers, CurrencyItems.item(kind.currencyIdentity()).get(), VillagerCatalogue.professionId(kind), true);
    }

    static void normalize(MerchantOffers offers, Item payment, String profession, boolean createIfMissing) {
        if (payment == null || payment == Items.AIR) return;
        int first = -1;
        int spent = 0;
        for (int index = 0; index < offers.size(); index++) {
            MerchantOffer offer = offers.get(index);
            if (!offer.getResult().is(Items.VILLAGER_SPAWN_EGG)) continue;
            spent = Math.max(spent, Math.min(1, offer.getUses()));
            if (first < 0) first = index;
            else offers.remove(index--);
        }
        CompoundTag expected = entityTag(profession);
        if (first == -1) {
            if (createIfMissing) offers.add(canonical(payment, expected, 0));
        } else {
            MerchantOffer prior = offers.get(first);
            if (!prior.getBaseCostA().is(payment) || prior.getBaseCostA().getCount() != SPIRIT_COST
                    || !prior.getCostB().isEmpty() || prior.getResult().getCount() != VILLAGER_COUNT
                    || prior.getMaxUses() != 1 || prior.getUses() != spent
                    || !expected.equals(prior.getResult().getTagElement("EntityTag"))) {
                offers.set(first, canonical(payment, expected, spent));
            }
        }
    }

    private static MerchantOffer canonical(Item payment, CompoundTag entity, int spent) {
        ItemStack eggs = new ItemStack(Items.VILLAGER_SPAWN_EGG, VILLAGER_COUNT);
        eggs.addTagElement("EntityTag", entity);
        return new MerchantOffer(new ItemStack(payment, SPIRIT_COST), ItemStack.EMPTY, eggs, spent, 1, 0, 0.0F);
    }

    private static CompoundTag entityTag(String profession) {
        CompoundTag entity = new CompoundTag();
        CompoundTag data = new CompoundTag();
        data.putString("type", "minecraft:plains");
        data.putString("profession", profession);
        data.putInt("level", 1);
        entity.put("VillagerData", data);
        return entity;
    }
}
