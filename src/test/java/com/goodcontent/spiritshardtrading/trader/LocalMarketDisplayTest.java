package com.goodcontent.spiritshardtrading.trader;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.*;

final class LocalMarketDisplayTest {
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

    private static LocalMarket.Row row() {
        return new LocalMarket.Row(UUID.randomUUID(), 4, "Lantern Trader", 1, 64, 2,
                "3 × Amethyst Shard + 2 × Copper Ingot", "1 × Lantern", "identity", 7,
                new ItemStack(Items.AMETHYST_SHARD, 3), new ItemStack(Items.COPPER_INGOT, 2),
                new ItemStack(Items.LANTERN));
    }

    @Test void tinyLayoutsHideRowsAndWheelOnlyChangesRealPages() {
        assertEquals(0, LocalMarketScreen.rowCapacity(304, 112));
        assertEquals(0, LocalMarketScreen.rowCapacity(124, 224));
        for (int height : new int[]{125, 224, 340}) {
            int rows = LocalMarketScreen.rowCapacity(304, height);
            assertTrue(rows > 0);
            assertTrue(47 + rows * 48 - 2 < height - 26);
        }
        assertEquals(0, LocalMarketScreen.wheelPage(0, 1, -1));
        assertEquals(0, LocalMarketScreen.wheelPage(0, 3, 1));
        assertEquals(1, LocalMarketScreen.wheelPage(1, 3, 0));
        assertEquals(2, LocalMarketScreen.wheelPage(1, 3, -1));
        assertEquals(2, LocalMarketScreen.wheelPage(2, 3, -1));
    }

    @Test void selectedOfferDecoderUsesExactServerIndexDomain() {
        for (int index : new int[]{-1, 0, 255, 256, Integer.MAX_VALUE}) {
            FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
            try {
                wire.writeVarInt(8);
                wire.writeVarInt(index);
                if (index == 0 || index == 255) assertEquals(index, LocalMarketNetwork.SelectedOffer.decode(wire).offerIndex());
                else assertThrows(IllegalArgumentException.class, () -> LocalMarketNetwork.SelectedOffer.decode(wire));
            } finally { wire.release(); }
        }
    }

    @Test void programmaticQueryUsesTheSameEightyCharacterLimitAsTheWidget() {
        String visible = " ".repeat(79) + "L";
        String overlong = visible + "garbage";
        assertEquals(visible, LocalMarketScreen.limitSearch(overlong));
        assertTrue(LocalMarket.matches(row(), LocalMarketScreen.limitSearch(overlong)));
        assertFalse(LocalMarket.matches(row(), overlong));
    }

    @Test void searchesMerchantPaymentAndResultWithoutCaseSensitivity() {
        LocalMarket.Row row = row();
        assertTrue(LocalMarket.matches(row, " lantern "));
        assertTrue(LocalMarket.matches(row, "COPPER"));
        assertTrue(LocalMarket.matches(row, "trader"));
        assertTrue(LocalMarket.matches(row, ""));
        assertFalse(LocalMarket.matches(row, "bread"));
    }

    @Test void sortsByResultThenMerchantWithoutChangingOfferIdentity() {
        LocalMarket.Row lantern = row();
        LocalMarket.Row apple = new LocalMarket.Row(UUID.randomUUID(), 2, "Village Provisioner",
                0, 64, 0, "1 × Copper Ingot", "1 × Apple", "apple-identity", 6,
                new ItemStack(Items.COPPER_INGOT), ItemStack.EMPTY, new ItemStack(Items.APPLE));
        List<LocalMarket.Row> ordered = LocalMarket.sorted(new ArrayList<>(List.of(lantern, apple)));
        assertEquals(List.of(apple, lantern), ordered);
        assertEquals(2, ordered.get(0).offerIndex());
        assertEquals("apple-identity", ordered.get(0).identity());
    }

    @Test void snapshotPreservesDisplayStacksAndStaleStatus() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        LocalMarketNetwork.Snapshot.encode(new LocalMarketNetwork.Snapshot(List.of(row()), true), buffer);
        LocalMarketNetwork.Snapshot decoded = LocalMarketNetwork.Snapshot.decode(buffer);
        assertTrue(decoded.stale());
        assertEquals(1, decoded.rows().size());
        assertEquals(3, decoded.rows().get(0).costA().getCount());
        assertEquals(Items.COPPER_INGOT, decoded.rows().get(0).costB().getItem());
        assertEquals(Items.LANTERN, decoded.rows().get(0).resultStack().getItem());
    }

    @Test void largeTaggedOffersSplitIntoBoundedPagesAndOversizedRowsAreOmitted() {
        var validA = largeRow(200_000);
        var validB = largeRow(200_000);
        var oversized = largeRow(LocalMarketNetwork.PAGE_BYTES);
        var pages = LocalMarketNetwork.snapshotPages(List.of(validA, oversized, validB, validA), false);
        assertEquals(2, pages.size());
        List<UUID> decodedIds = new ArrayList<>();
        for (int index = 0; index < pages.size(); index++) {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                LocalMarketNetwork.Snapshot.encode(pages.get(index), buffer);
                assertTrue(buffer.readableBytes() < 512 * 1024);
                var decoded = LocalMarketNetwork.Snapshot.decode(buffer);
                assertEquals(index == 0, decoded.first());
                assertEquals(index == 1, decoded.last());
                assertTrue(decoded.omitted());
                decoded.rows().forEach(row -> {
                    decodedIds.add(row.merchant());
                    assertEquals(200_000, row.resultStack().getOrCreateTag().getByteArray("fixture").length);
                });
            } finally {
                buffer.release();
            }
        }
        assertEquals(List.of(validA.merchant(), validB.merchant(), validA.merchant()), decodedIds);
    }

    private static LocalMarket.Row largeRow(int bytes) {
        var first = row();
        ItemStack result = new ItemStack(Items.DIAMOND_SWORD);
        result.getOrCreateTag().putByteArray("fixture", new byte[bytes]);
        return new LocalMarket.Row(first.merchant(), first.offerIndex(), first.merchantName(), first.x(), first.y(), first.z(),
                first.payment(), first.result(), first.identity(), first.usesRemaining(), first.costA(), first.costB(), result);
    }

    @Test void selectedOfferPacketPreservesContainerAndIndex() {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        LocalMarketNetwork.SelectedOffer.encode(new LocalMarketNetwork.SelectedOffer(12, 31), buffer);
        assertEquals(new LocalMarketNetwork.SelectedOffer(12, 31),
                LocalMarketNetwork.SelectedOffer.decode(buffer));
    }
}
