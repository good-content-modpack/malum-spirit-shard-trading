package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.api.event.AuthoredSpiritTradeEvent;
import com.goodcontent.spiritshardtrading.ops.ObservationalEconomyData;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.TradeWithVillagerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;

/** Emits learning evidence after a successful authored spirit payment. */
public final class AuthoredTradeSignals {
    private AuthoredTradeSignals() {}

    @SubscribeEvent
    public static void traded(final TradeWithVillagerEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isAuthored(event.getAbstractVillager())) return;
        var payments = paidSpirits(event.getMerchantOffer(), stack -> ForgeRegistries.ITEMS.getKey(stack.getItem()));
        if (payments.isEmpty()) return;
        ResourceLocation merchant = ForgeRegistries.ENTITY_TYPES.getKey(event.getAbstractVillager().getType());
        if (merchant != null) {
            for (SpiritPayment payment : payments) {
                CurrencyIdentity identity = mappedCurrency(payment.spirit());
                if (identity == null) continue;
                ObservationalEconomyData observations = ObservationalEconomyData.get(player.server.overworld());
                observations.recordPurchase(identity, payment.count());
                observations.recordExchange(identity, payment.count(), merchant.toString());
            }
        }
        // Keep the first matching payment as the single per-trade learning event.
        SpiritPayment primary = payments.get(0);
        MinecraftForge.EVENT_BUS.post(new AuthoredSpiritTradeEvent(player, primary.spirit(), primary.count(), merchant));
    }

    static boolean isAuthored(final AbstractVillager trader) {
        return trader instanceof Villager || trader instanceof WanderingTrader
                || PlagueDoctorCatalogue.isPlagueDoctor(trader);
    }

    static List<SpiritPayment> paidSpirits(MerchantOffer offer, Function<ItemStack, ResourceLocation> itemId) {
        var payments = new ArrayList<SpiritPayment>(2);
        for (ItemStack stack : List.of(offer.getCostA(), offer.getCostB())) {
            if (stack.isEmpty()) continue;
            ResourceLocation id = itemId.apply(stack);
            if (id != null && id.getPath().endsWith("_spirit")) payments.add(new SpiritPayment(id, stack.getCount()));
        }
        return payments;
    }

    /** Map both live commerce IDs and recognized Malum native reagent aliases. */
    static CurrencyIdentity mappedCurrency(final ResourceLocation id) {
        CurrencyIdentity current = CurrencyIdentity.fromItemId(id);
        return current != null ? current : CurrencyIdentity.fromLegacyNativeSpirit(id);
    }

    record SpiritPayment(ResourceLocation spirit, int count) {}
}
