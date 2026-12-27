package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.BetterSpiritCommerce;
import com.goodcontent.spiritshardtrading.registry.CurrencyItems;
import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import com.goodcontent.spiritshardtrading.spirit.SpiritKind;
import com.mojang.authlib.GameProfile;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@net.minecraftforge.gametest.GameTestHolder(BetterSpiritCommerce.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WanderingPoolGameTests {
    private WanderingPoolGameTests() {}

    @GameTest(templateNamespace = BetterSpiritCommerce.MOD_ID, template = "empty")
    public static void selectedGoodsAndUsesSurviveReopeningSaveReloadAndForeignOfferRepair(final GameTestHelper helper) {
        WanderingTrader trader = helper.spawn(EntityType.WANDERING_TRADER, new BlockPos(2, 2, 2));
        WanderingTraderVisits.applyTheme(trader, WanderingTraderTheme.ARCANE, false);
        var selected = WanderingTraderCatalogue.selectedRows(trader, SpiritKind.ARCANE);
        // Vanilla + Create + Malum in the isolated native profile already provide 12 Work goods.
        helper.assertTrue(selected.size() == 13, "Registered Work pool did not fill 12 goods plus fire");
        var offers = trader.getOffers();
        var goodId = new net.minecraft.resources.ResourceLocation(selected.stream()
                .filter(row -> !row.result().id().endsWith("_campfire"))
                .findFirst().orElseThrow().result().id());
        var goodItem = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(goodId);
        MerchantOffer good = offers.stream().filter(o -> o.getResult().is(goodItem)).findFirst().orElseThrow();
        MerchantOffer egg = offers.stream().filter(o -> o.getResult().is(Items.VILLAGER_SPAWN_EGG)).findFirst().orElseThrow();
        good.increaseUses(); egg.increaseUses();
        trader.getOffers();
        helper.assertTrue(offers.contains(good) && good.getUses() == 1 && egg.getUses() == 1,
                "Ordinary reopening reset or rebuilt valid offers");
        // An unrelated listing must not refill existing goods or the separate village starter.
        offers.add(new MerchantOffer(new ItemStack(CurrencyItems.item(CurrencyIdentity.WORK).get()),
                new ItemStack(Items.BREAD), 1, 0, 0.0F));
        trader.getOffers();
        helper.assertTrue(offers.stream().filter(o -> o.getResult().is(goodItem)).findFirst().orElseThrow().getUses() == 1,
                "Catalogue repair refilled an already-used good");
        helper.assertTrue(offers.stream().filter(o -> o.getResult().is(Items.VILLAGER_SPAWN_EGG)).findFirst().orElseThrow().getUses() == 1,
                "Catalogue repair refilled the village starter");
        CompoundTag saved = new CompoundTag();
        trader.saveWithoutId(saved);
        WanderingTrader reloaded = EntityType.WANDERING_TRADER.create(helper.getLevel());
        helper.assertTrue(reloaded != null, "Could not create native reloaded trader");
        reloaded.load(saved);
        helper.assertTrue(trader.getUUID().equals(reloaded.getUUID()), "Native UUID persistence failed");
        helper.assertTrue(selected.equals(WanderingTraderCatalogue.selectedRows(reloaded, SpiritKind.ARCANE)),
                "Save/reload rerolled the basket");
        var restored = reloaded.getOffers();
        helper.assertTrue(restored.stream().filter(o -> o.getResult().is(goodItem)).findFirst().orElseThrow().getUses() == 1,
                "Save/reload refilled the good");
        helper.assertTrue(restored.stream().filter(o -> o.getResult().is(Items.VILLAGER_SPAWN_EGG)).findFirst().orElseThrow().getUses() == 1,
                "Save/reload refilled the village starter");
        helper.assertTrue(restored.stream().noneMatch(o -> o.getResult().is(Items.BREAD)), "Foreign listing survived repair");
        reloaded.discard(); trader.discard(); helper.succeed();
    }

    @GameTest(templateNamespace = BetterSpiritCommerce.MOD_ID, template = "empty")
    public static void repeatedNativeQuickMoveCannotSpendAnotherMerchantsLastSharedUnit(final GameTestHelper helper) {
        var level = helper.getLevel();
        var buyer = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "stock_buyer"));
        var currency = CurrencyItems.item(CurrencyIdentity.RENEWAL).get();
        var stock = AuthoredStockData.createForTest(Map.of("minecraft:milk_bucket", 1));
        var storage = level.getServer().overworld().getDataStorage();
        var original = AuthoredStockData.get(level);
        String key = "spirit_shard_trading_authored_stock";
        storage.set(key, stock);
        try {
            // MerchantMenu casts a server-side merchant to Entity to play its trade sound.
            MerchantOffer sale = new MerchantOffer(new ItemStack(currency, 1), new ItemStack(Items.MILK_BUCKET), 8, 0, 0.0F);
            var vendor = new WanderingTrader(EntityType.WANDERING_TRADER, level);
            vendor.setTradingPlayer(buyer);
            var offers = new MerchantOffers();
            offers.add(sale);
            vendor.getOffers().clear();
            vendor.getOffers().addAll(offers);
            var menu = new MerchantMenu(1, buyer.getInventory(), vendor);
            menu.getSlot(0).set(new ItemStack(currency, 3));
            helper.assertTrue(menu.getSlot(2).hasItem(), "Fixture must expose a repeatable finite result before clicking");
            menu.clicked(2, 0, ClickType.QUICK_MOVE, buyer);
            int received = buyer.getInventory().items.stream().filter(stack -> stack.is(Items.MILK_BUCKET)).mapToInt(ItemStack::getCount).sum();
            helper.assertTrue(received == 1 && sale.getUses() == 1 && stock.remaining("minecraft:milk_bucket") == 0
                    && menu.getSlot(0).getItem().getCount() == 2, "Repeated QUICK_MOVE must transfer and debit only one finite result");
            var secondSale = new MerchantOffer(new ItemStack(currency, 1), new ItemStack(Items.MILK_BUCKET), 8, 0, 0.0F);
            var secondVendor = new WanderingTrader(EntityType.WANDERING_TRADER, level);
            secondVendor.setTradingPlayer(buyer);
            var secondOffers = new MerchantOffers();
            secondOffers.add(secondSale);
            secondVendor.getOffers().clear();
            secondVendor.getOffers().addAll(secondOffers);
            var secondMenu = new MerchantMenu(2, buyer.getInventory(), secondVendor);
            secondMenu.getSlot(0).set(new ItemStack(currency, 3));
            helper.assertTrue(secondMenu.getSlot(2).hasItem(), "Fixture must present a stale result, not an already empty output");
            helper.assertTrue(secondMenu.quickMoveStack(buyer, 2).isEmpty() && secondSale.getUses() == 0
                    && secondMenu.getSlot(0).getItem().getCount() == 3, "A direct transfer from stale stock must be denied before payment or delivery");
        } finally {
            storage.set(key, original);
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = BetterSpiritCommerce.MOD_ID, template = "empty")
    public static void finiteImportsShareCurrencyIndependentStockButDoNotCapResidentBarter(final GameTestHelper helper) {
        MerchantOffer first = new MerchantOffer(new ItemStack(CurrencyItems.item(CurrencyIdentity.RENEWAL).get(), 3),
                new ItemStack(Items.MILK_BUCKET), 16, 0, 0.0F);
        MerchantOffer otherCurrency = new MerchantOffer(new ItemStack(CurrencyItems.item(CurrencyIdentity.TEMPO).get(), 7),
                new ItemStack(Items.MILK_BUCKET), 16, 0, 0.0F);
        MerchantOffer barter = new MerchantOffer(new ItemStack(Items.WHEAT, 3),
                new ItemStack(Items.MILK_BUCKET), 16, 0, 0.0F);
        AuthoredStockData stock = AuthoredStockData.createForTest(Map.of("minecraft:milk_bucket", 1));
        helper.assertTrue(AuthoredStockPolicy.isFinite(first) && AuthoredStockPolicy.isFinite(otherCurrency),
                "Spirit-paid imports escaped the common commodity cap");
        helper.assertTrue(!AuthoredStockPolicy.isFinite(barter), "Resident goods barter was coupled to spirit imports");
        helper.assertTrue(stock.recordPurchase(first) && !stock.canPurchase(otherCurrency),
                "Another price/currency resurrected exhausted physical stock");
        helper.assertTrue(stock.canPurchase(barter) && stock.recordPurchase(barter), "Independent goods barter was blocked");
        helper.assertTrue(stock.remaining("minecraft:milk_bucket") == 0, "Barter mutated the spirit import balance");
        AuthoredStockData loaded = AuthoredStockData.load(stock.save(new CompoundTag()));
        helper.assertTrue(!loaded.canPurchase(first), "Reload replenished finite imports");
        helper.succeed();
    }
}
