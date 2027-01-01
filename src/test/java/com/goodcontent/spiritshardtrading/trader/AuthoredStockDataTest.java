package com.goodcontent.spiritshardtrading.trader;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class AuthoredStockDataTest {
    @Test void pickupGateRejectsDepletedAndInsufficientStockWithoutMutation() {
        String key = offerKey("diamond", 2);
        AuthoredStockData stock = AuthoredStockData.createForTest(Map.of(key, 1));

        assertFalse(stock.canPurchase(key, 2));
        assertFalse(stock.recordPurchase(key, 2));
        assertEquals(1, stock.remaining(key));
    }

    @Test void completedPurchaseIsPersistedAndStaleMenuCheckSeesExhaustion() {
        String key = offerKey("diamond", 2);
        AuthoredStockData stock = AuthoredStockData.createForTest(Map.of(key, 2));

        assertTrue(stock.canPurchase(key, 2));
        assertTrue(stock.recordPurchase(key, 2));
        assertFalse(stock.canPurchase(key, 2));
        AuthoredStockData reloaded = AuthoredStockData.load(stock.save(new CompoundTag()));
        assertFalse(reloaded.canPurchase(key, 2));
        assertEquals(0, reloaded.remaining(key));
    }

    @Test void unseededManagedCommodityFailsClosedWithoutTouchingOtherBalances() {
        AuthoredStockData stock = AuthoredStockData.createForTest(Map.of("minecraft:diamond", 4));

        assertFalse(stock.canPurchase("minecraft:netherite_ingot", 1));
        assertFalse(stock.recordPurchase("minecraft:netherite_ingot", 1));
        assertTrue(stock.canPurchase("minecraft:bread", 1));
        assertEquals(0, stock.remaining("minecraft:netherite_ingot"));
        assertEquals(4, stock.remaining("minecraft:diamond"));
    }

    @Test void legacyOfferBalancesMigrateAndCoalesceByPhysicalOutput() {
        CompoundTag legacy = new CompoundTag();
        legacy.putInt("minecraft:emerald#9:unknown#0=>minecraft:diamond#1", 2);
        legacy.putInt("spirit_shard_trading:tempo_spirit#2:unknown#0=>minecraft:diamond#1", 3);
        CompoundTag root = new CompoundTag();
        root.putInt("version", 1);
        root.put("stock", legacy);

        AuthoredStockData migrated = AuthoredStockData.load(root);

        assertEquals(5, migrated.remaining("minecraft:diamond"));
        AuthoredStockData reloaded = AuthoredStockData.load(migrated.save(new CompoundTag()));
        assertEquals(5, reloaded.remaining("minecraft:diamond"));
        assertTrue(reloaded.canPurchase("minecraft:diamond", 1));
    }

    @Test void legacyOverflowDoesNotDiscardTheWholeLedger() {
        CompoundTag legacy = new CompoundTag();
        legacy.putInt("old:a=>minecraft:diamond#1", Integer.MAX_VALUE);
        legacy.putInt("old:b=>minecraft:diamond#2", 2);
        legacy.putInt("old:c=>minecraft:milk_bucket#1", 7);
        CompoundTag input = new CompoundTag();
        input.putInt("version", 1);
        input.put("stock", legacy);
        var migrated = AuthoredStockData.load(input);
        assertEquals(Integer.MAX_VALUE, migrated.remaining("minecraft:diamond"));
        assertEquals(7, migrated.remaining("minecraft:milk_bucket"));
        assertEquals(7, AuthoredStockData.load(migrated.save(new CompoundTag())).remaining("minecraft:milk_bucket"));
    }

    @Test void nativeStorageDoesNotReseedOrRewriteUnknownVersion(@TempDir Path directory) throws Exception {
        SharedConstants.tryDetectVersion();
        var envelope = new CompoundTag();
        var data = new CompoundTag();
        data.putInt("version", 500);
        data.put("stock", new CompoundTag());
        envelope.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        envelope.put("data", data);
        Path path = directory.resolve("spirit_shard_trading_authored_stock.dat");
        NbtIo.writeCompressed(envelope, path.toFile());
        byte[] original = Files.readAllBytes(path);
        var store = new DimensionDataStorage(directory.toFile(), DataFixers.getDataFixer());
        for (int attempt = 0; attempt < 2; attempt++) {
            var unavailable = AuthoredStockData.getOrCreate(store, directory);
            assertFalse(unavailable.canPurchase("minecraft:milk_bucket", 1));
            assertFalse(unavailable.recordPurchase("minecraft:milk_bucket", 1));
            assertFalse(unavailable.isDirty());
            store.save();
            assertArrayEquals(original, Files.readAllBytes(path));
        }
    }

    @Test void versionTwoSeedsNewImportsOnceWithoutRefillingExistingOrMissingLegacyGoods() {
        CompoundTag balances = new CompoundTag();
        balances.putInt("minecraft:diamond", 0);
        balances.putInt("minecraft:diamond_helmet", 2);
        CompoundTag old = new CompoundTag();
        old.putInt("version", 2);
        old.put("stock", balances);
        AuthoredStockData migrated = AuthoredStockData.load(old);
        assertEquals(0, migrated.remaining("minecraft:diamond"));
        assertEquals(2, migrated.remaining("minecraft:diamond_helmet"));
        assertFalse(migrated.canPurchase("minecraft:netherite_ingot", 1));
        int milk = AuthoredStockPolicy.initialStockUnits().get("minecraft:milk_bucket");
        assertEquals(milk, migrated.remaining("minecraft:milk_bucket"));
        assertTrue(migrated.recordPurchase("minecraft:milk_bucket", milk));
        AuthoredStockData reloaded = AuthoredStockData.load(migrated.save(new CompoundTag()));
        assertEquals(0, reloaded.remaining("minecraft:milk_bucket"));
        assertEquals(0, reloaded.remaining("minecraft:diamond"));
        assertEquals(2, reloaded.remaining("minecraft:diamond_helmet"));
        assertEquals(4, reloaded.save(new CompoundTag()).getInt("version"));
    }

    @Test void versionFourAddsOnlyNewUtilitiesOnceAndRespectsExplicitDepletion() {
        var balances = new CompoundTag();
        balances.putInt("create:millstone",0);
        balances.putInt("minecraft:milk_bucket",2);
        var old = new CompoundTag();
        old.putInt("version",3);
        old.put("stock",balances);
        var loaded = AuthoredStockData.load(old);
        assertEquals(0,loaded.remaining("create:millstone"));
        assertEquals(2,loaded.remaining("minecraft:milk_bucket"));
        assertEquals(0,loaded.remaining("minecraft:diamond"));
        assertEquals(0,loaded.remaining("exposure:camera"));
        assertEquals(32,loaded.remaining("create:wrench"));
        assertTrue(loaded.recordPurchase("create:wrench",32));
        var saved = loaded.save(new CompoundTag());
        saved.getCompound("stock").remove("create:mechanical_pump");
        var next = AuthoredStockData.load(saved);
        assertEquals(0,next.remaining("exposure:camera"));
        assertEquals(0,next.remaining("create:wrench"));
        assertEquals(0,next.remaining("create:mechanical_pump"));
        assertEquals(2,next.remaining("minecraft:milk_bucket"));
    }

    @Test void versionThreeMissingKnownImportsFailClosedAcrossReload() {
        CompoundTag incomplete = new CompoundTag();
        incomplete.putInt("version", 3);
        incomplete.put("stock", new CompoundTag());
        AuthoredStockData loaded = AuthoredStockData.load(incomplete);
        assertEquals(0, loaded.remaining("minecraft:milk_bucket"));
        assertFalse(loaded.canPurchase("minecraft:milk_bucket", 1));
        assertFalse(loaded.recordPurchase("minecraft:milk_bucket", 1));
        AuthoredStockData reloaded = AuthoredStockData.load(loaded.save(new CompoundTag()));
        assertEquals(0, reloaded.remaining("minecraft:milk_bucket"));
        assertFalse(reloaded.canPurchase("minecraft:milk_bucket", 1));
    }

    @Test void versionOnePreservesExplicitlyExhaustedCommodityKeys() {
        CompoundTag legacy = new CompoundTag();
        legacy.putInt("minecraft:emerald#9:unknown#0=>minecraft:diamond#1", 0);
        legacy.putInt("minecraft:gold_ingot#3:unknown#0=>minecraft:diamond#bad", 100);
        legacy.putInt("minecraft:gold_ingot#3:unknown#0=>minecraft:diamond#0", 100);
        legacy.putInt("minecraft:gold_ingot#3:unknown#0=>minecraft:diamond#2147483648", 100);
        var migratedLedger = AuthoredStockLedger.migrateOfferKeys(legacy);
        assertTrue(migratedLedger.contains("minecraft:diamond"));
        assertEquals(0, migratedLedger.remaining("minecraft:diamond"));
        CompoundTag old = new CompoundTag();
        old.putInt("version", 1);
        old.put("stock", legacy);
        AuthoredStockData migrated = AuthoredStockData.load(old);
        assertEquals(0, migrated.remaining("minecraft:diamond"));
        assertFalse(migrated.canPurchase("minecraft:diamond", 1));
    }

    private static String offerKey(final String result, final int count) {
        return AuthoredOfferStock.key(new ResourceLocation("minecraft", result));
    }
}
