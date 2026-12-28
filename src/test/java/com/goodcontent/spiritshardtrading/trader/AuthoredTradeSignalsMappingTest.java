package com.goodcontent.spiritshardtrading.trader;

import static org.junit.jupiter.api.Assertions.*;

import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import com.goodcontent.spiritshardtrading.testutil.VanillaBootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

final class AuthoredTradeSignalsMappingTest {
    @Test void everyCurrentCurrencyMaps() {
        for (CurrencyIdentity identity : CurrencyIdentity.values()) {
            assertSame(identity, AuthoredTradeSignals.mappedCurrency(identity.itemId()));
        }
    }

    @Test void everyLegacyNativeCurrencyMaps() {
        for (String name : java.util.List.of("infernal", "arcane", "aerial", "aqueous", "earthen", "sacred", "wicked")) {
            CurrencyIdentity identity = CurrencyIdentity.fromNativeName(name);
            assertSame(identity, AuthoredTradeSignals.mappedCurrency(new ResourceLocation("malum", name + "_spirit")));
        }
    }

    @Test void mixedOfferRetainsPrimaryAndAccountsForBothPaidStacks() {
        VanillaBootstrap.initialize();
        var exotic = new ResourceLocation("malum", "eldritch_spirit");
        var power = CurrencyIdentity.POWER.itemId();
        var offer = new MerchantOffer(new ItemStack(Items.STICK, 2), new ItemStack(Items.EMERALD, 3),
                new ItemStack(Items.LANTERN), 4, 0, 0.0f);
        var payments = AuthoredTradeSignals.paidSpirits(offer, stack -> stack.is(Items.STICK) ? exotic : power);
        assertEquals(java.util.List.of(new AuthoredTradeSignals.SpiritPayment(exotic, 2),
                new AuthoredTradeSignals.SpiritPayment(power, 3)), payments);
        assertNull(AuthoredTradeSignals.mappedCurrency(payments.get(0).spirit()));
        assertSame(CurrencyIdentity.POWER, AuthoredTradeSignals.mappedCurrency(payments.get(1).spirit()));
    }

    @Test void exoticAndUnknownSpiritsDoNotAggregateButRetainActualId() {
        ResourceLocation eldritch = new ResourceLocation("malum", "eldritch_spirit");
        ResourceLocation umbral = new ResourceLocation("malum", "umbral_spirit");
        ResourceLocation unknown = new ResourceLocation("other", "mystery_spirit");
        assertNull(AuthoredTradeSignals.mappedCurrency(eldritch));
        assertNull(AuthoredTradeSignals.mappedCurrency(umbral));
        assertNull(AuthoredTradeSignals.mappedCurrency(unknown));
        AuthoredTradeSignals.SpiritPayment eventPayment = new AuthoredTradeSignals.SpiritPayment(eldritch, 2);
        assertEquals(eldritch, eventPayment.spirit());
    }
}
