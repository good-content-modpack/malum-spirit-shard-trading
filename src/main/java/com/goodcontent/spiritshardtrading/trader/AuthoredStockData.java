package com.goodcontent.spiritshardtrading.trader;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;

/** Shared finite import stock. New commodity keys are seeded once; existing balances never refill. */
public final class AuthoredStockData extends SavedData {
    private static final String DATA_NAME = "spirit_shard_trading_authored_stock";
    private static final String STOCK_TAG = "stock";
    private static final String VERSION_TAG = "version";
    private static final int VERSION = 4;
    // Frozen migration cohort: do not derive historical stock from current offer row names.
    private static final Set<String> V4_IMPORTS = Set.of(
            "create:cogwheel", "create:hand_crank", "create:millstone", "create:mechanical_saw", "create:mechanical_drill",
            "create:shaft", "create:gearbox", "create:large_cogwheel", "create:mechanical_pump", "create:fluid_pipe",
            "sophisticatedstorage:barrel", "sophisticatedstorage:stack_upgrade_tier_1",
            "sophisticatedbackpacks:stack_upgrade_tier_1", "minecraft:glass_bottle", "minecraft:campfire",
            "farmersdelight:stove", "farmersdelight:organic_compost", "farmersdelight:rich_soil",
            "minecraft:composter", "minecraft:flower_pot", "exposure:camera", "exposure:black_and_white_film",
            "create:wrench", "create:andesite_funnel", "create:depot");
    private static final AuthoredStockData UNAVAILABLE = new AuthoredStockData(new AuthoredStockLedger());
    private final AuthoredStockLedger ledger;

    private AuthoredStockData() {
        ledger = new AuthoredStockLedger();
        AuthoredStockPolicy.initialStockUnits().forEach(ledger::seed);
        setDirty();
    }

    private AuthoredStockData(final AuthoredStockLedger ledger) { this.ledger = ledger; }

    public static AuthoredStockData get(final ServerLevel level) {
        var server = level.getServer();
        return getOrCreate(server.overworld().getDataStorage(), server.getWorldPath(LevelResource.ROOT).resolve("data"));
    }

    static AuthoredStockData getOrCreate(final DimensionDataStorage storage, final Path dataDirectory) {
        AuthoredStockData loaded = storage.get(AuthoredStockData::load, DATA_NAME);
        if (loaded != null) return loaded;
        // Forge returns null both for missing data and for decode/IO failure. A broken
        // existing ledger must not silently become a fresh supply or be persisted over.
        if (!Files.notExists(dataDirectory.resolve(DATA_NAME + ".dat"), LinkOption.NOFOLLOW_LINKS)) return UNAVAILABLE;
        AuthoredStockData fresh = new AuthoredStockData();
        storage.set(DATA_NAME, fresh);
        return fresh;
    }

    public static AuthoredStockData load(final CompoundTag tag) {
        if (!tag.contains(VERSION_TAG, Tag.TAG_INT) || !tag.contains(STOCK_TAG, Tag.TAG_COMPOUND)) {
            throw new IllegalStateException("Invalid authored merchant stock data envelope");
        }
        int version = tag.getInt(VERSION_TAG);
        if (version < 1 || version > VERSION) {
            throw new IllegalStateException("Unsupported authored merchant stock data version " + version);
        }
        AuthoredStockLedger ledger = version == 1
                ? AuthoredStockLedger.migrateOfferKeys(tag.getCompound(STOCK_TAG))
                : AuthoredStockLedger.load(tag.getCompound(STOCK_TAG));
        boolean changed = version != VERSION;
        for (var stock : AuthoredStockPolicy.initialStockUnits().entrySet()) {
            if (!ledger.contains(stock.getKey())) {
                // Missing previously known keys fail closed, including any legacy-global goods.
                boolean newImport = !AuthoredStockPolicy.legacyGlobalCommodity(stock.getKey())
                        && (version < 3 || (version == 3 && V4_IMPORTS.contains(stock.getKey())));
                ledger.seed(stock.getKey(), newImport ? stock.getValue() : 0);
                changed = true;
            }
        }
        AuthoredStockData data = new AuthoredStockData(ledger);
        if (changed) data.setDirty();
        return data;
    }

    static AuthoredStockData createForTest(final Map<String, Integer> stock) {
        AuthoredStockLedger ledger = new AuthoredStockLedger();
        stock.forEach(ledger::seed);
        return new AuthoredStockData(ledger);
    }

    public boolean canPurchase(final MerchantOffer offer) {
        if (!AuthoredStockPolicy.isFinite(offer)) return true;
        return canPurchase(AuthoredOfferStock.key(offer), offer.getResult().getCount());
    }

    public boolean recordPurchase(final MerchantOffer offer) {
        if (!AuthoredStockPolicy.isFinite(offer)) return true;
        return recordPurchase(AuthoredOfferStock.key(offer), offer.getResult().getCount());
    }

    boolean canPurchase(final String item, final int outputUnits) {
        if (!ledger.contains(item)) return !AuthoredStockPolicy.initialStockUnits().containsKey(item);
        return outputUnits > 0 && ledger.remaining(item) >= outputUnits;
    }

    boolean recordPurchase(final String item, final int outputUnits) {
        if (!ledger.contains(item)) return !AuthoredStockPolicy.initialStockUnits().containsKey(item);
        boolean purchased = outputUnits > 0 && ledger.purchase(item, outputUnits);
        if (purchased) setDirty();
        return purchased;
    }

    int remaining(final String item) { return ledger.remaining(item); }

    int remainingUnits(final MerchantOffer offer) {
        if (!AuthoredStockPolicy.isFinite(offer)) return Integer.MAX_VALUE;
        String key = AuthoredOfferStock.key(offer);
        return ledger.contains(key) ? ledger.remaining(key) : 0;
    }

    @Override public CompoundTag save(final CompoundTag tag) {
        tag.putInt(VERSION_TAG, VERSION);
        tag.put(STOCK_TAG, ledger.save());
        return tag;
    }
}
