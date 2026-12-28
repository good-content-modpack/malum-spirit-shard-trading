package com.goodcontent.spiritshardtrading.trader;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class WanderingTraderFontOfferTest {
    @BeforeAll static void bootstrapMinecraft() {
        net.minecraft.SharedConstants.tryDetectVersion();
        try {
            net.minecraft.server.Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError error) {
            boolean expectedForgeHarnessFailure = java.util.stream.Stream.iterate((Throwable) error,
                            java.util.Objects::nonNull, Throwable::getCause)
                    .anyMatch(cause -> cause instanceof NoSuchMethodException
                            && cause.getMessage() != null
                            && cause.getMessage().startsWith("net.minecraftforge.network.NetworkEvent"));
            if (!expectedForgeHarnessFailure) throw error;
        }
    }

    @Test void absentProviderOfferLeavesExistingCatalogueUntouched() {
        MerchantOffers offers = new MerchantOffers();
        MerchantOffer existing = new MerchantOffer(new ItemStack(Items.EMERALD), new ItemStack(Items.BREAD), 3, 1, 0);
        offers.add(existing);

        assertFalse(WanderingTraderCatalogue.appendFontOffer(offers, null, Set.of("nether")));
        assertEquals(1, offers.size());
        assertSame(existing, offers.get(0));
    }

    @Test void surveyedMapMarkerIsAddedOnlyOnce() {
        MerchantOffers offers = new MerchantOffers();
        ItemStack map = new ItemStack(Items.FILLED_MAP);
        map.getOrCreateTag().putString("timed_expeditions:font_definition_id", "nether");
        map.getOrCreateTag().putInt("map", 7);
        MerchantOffer mapOffer = new MerchantOffer(new ItemStack(Items.EMERALD, 8), map, 8, 6, 0);

        assertTrue(WanderingTraderCatalogue.appendFontOffer(offers, mapOffer, Set.of("nether")));
        assertFalse(WanderingTraderCatalogue.appendFontOffer(offers, mapOffer, Set.of("nether")));
        assertEquals(1, offers.size());
    }

    @Test void unrelatedOrStaleMarkersDoNotBlockAnAllowedSurveyedMap() {
        MerchantOffers offers = new MerchantOffers();
        for (ItemStack stack : new ItemStack[]{new ItemStack(Items.BREAD), new ItemStack(Items.FILLED_MAP)}) {
            stack.getOrCreateTag().putString("timed_expeditions:font_definition_id", "end");
            stack.getOrCreateTag().putInt("map", 7);
            offers.add(new MerchantOffer(new ItemStack(Items.EMERALD, 8), stack, 8, 6, 0));
        }
        var missing = new ItemStack(Items.FILLED_MAP);
        missing.getOrCreateTag().putString("timed_expeditions:font_definition_id", "nether");
        var offer = new MerchantOffer(new ItemStack(Items.EMERALD, 8), missing, 8, 6, 0);
        Set<String> allowed = Set.of("nether");
        assertFalse(WanderingTraderCatalogue.appendFontOffer(offers, offer, allowed));
        offer.getResult().getOrCreateTag().putInt("map", 9);
        assertTrue(WanderingTraderCatalogue.appendFontOffer(offers, offer, allowed));
        assertFalse(WanderingTraderCatalogue.appendFontOffer(offers, offer, allowed));
    }

    @Test void malformedStarterRepairsPriceLimitAndEntityAfterSaveWithoutRefundingUses() {
        var offers = new MerchantOffers();
        var wrongEgg = new ItemStack(Items.VILLAGER_SPAWN_EGG, 5);
        wrongEgg.getOrCreateTagElement("EntityTag").putString("id", "minecraft:pig");
        offers.add(new MerchantOffer(new ItemStack(Items.EMERALD, 9), new ItemStack(Items.STICK), wrongEgg, 3, 9, 4, 0));
        offers.add(new MerchantOffer(new ItemStack(Items.EMERALD), wrongEgg.copy(), 2, 0, 0));
        var loaded = new MerchantOffers(offers.createTag());
        VillageStarterOffer.normalize(loaded, Items.EMERALD, "minecraft:fisherman", false);
        assertEquals(1, loaded.size());
        var fixed = loaded.get(0);
        assertEquals(2, fixed.getBaseCostA().getCount());
        assertTrue(fixed.getCostB().isEmpty());
        assertEquals(2, fixed.getResult().getCount());
        assertEquals(1, fixed.getMaxUses());
        assertEquals(1, fixed.getUses());
        var egg = (SpawnEggItem) fixed.getResult().getItem();
        assertEquals(EntityType.VILLAGER, egg.getType(fixed.getResult().getTag()));
        var data = fixed.getResult().getTagElement("EntityTag").getCompound("VillagerData");
        assertEquals("minecraft:fisherman", data.getString("profession"));
        assertEquals("minecraft:plains", data.getString("type"));
        assertEquals(1, data.getInt("level"));
        VillageStarterOffer.normalize(loaded, Items.EMERALD, "minecraft:fisherman", true);
        assertSame(fixed, loaded.get(0));
    }

    @Test void blankEnchantedBooksAreNotLibrarianGoods() {
        assertFalse(VillageJobGoods.BY_JOB.get(VillagerProfession.LIBRARIAN).contains("minecraft:enchanted_book"));
        assertFalse(VillagerCatalogue.usableBook(new ItemStack(Items.ENCHANTED_BOOK)));
        assertTrue(VillagerCatalogue.usableBook(EnchantedBookItem.createForEnchantment(
                new EnchantmentInstance(Enchantments.SHARPNESS, 1))));
    }

    @Test void eachMotionReplacementQuantityFitsItsRegistryItem() {
        var rows = com.goodcontent.spiritshardtrading.config.EconomyPolicy.villagerRows(
                com.goodcontent.spiritshardtrading.spirit.SpiritKind.MOTION).stream().filter(row -> row.spirit().equals("tempo")).toList();
        assertEquals(35, rows.size());
        for (var row : rows) {
            var id = net.minecraft.resources.ResourceLocation.tryParse(row.result().id());
            var stack = new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id), row.result().count());
            assertFalse(stack.isEmpty(), row.result().id());
            assertTrue(stack.getCount() <= stack.getMaxStackSize(), row.result().id());
        }
    }

    @Test void noVisitAnchorWhenOnlyDeadPlayersOrSpectatorsArePresent() {
        assertFalse(WanderingTraderVisits.livingParticipant(false, false));
        assertFalse(WanderingTraderVisits.livingParticipant(true, true));
        assertTrue(WanderingTraderVisits.livingParticipant(true, false));
    }
}
