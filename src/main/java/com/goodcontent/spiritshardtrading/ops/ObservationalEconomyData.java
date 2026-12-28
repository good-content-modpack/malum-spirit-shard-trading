package com.goodcontent.spiritshardtrading.ops;

import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Aggregate owner observations; deliberately contains no player identity. */
public final class ObservationalEconomyData extends SavedData {
    private static final String NAME = "spirit_shard_trading_observations";
    static final int MAX_REGIONS = 64;
    private static final int MAX_EXCHANGES = 256;
    private final Map<String, EnumMap<CurrencyIdentity, Integer>> regional = new LinkedHashMap<>();
    private final EnumMap<CurrencyIdentity, Integer> purchases = new EnumMap<>(CurrencyIdentity.class);
    private final EnumMap<CurrencyIdentity, Integer> released = new EnumMap<>(CurrencyIdentity.class);
    private final Map<ExchangeKey, Integer> exchanges = new LinkedHashMap<>();
    private long activity;

    private record ExchangeKey(CurrencyIdentity identity, String merchant) {}

    public static ObservationalEconomyData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(ObservationalEconomyData::load, ObservationalEconomyData::new, NAME);
    }

    private static int saturatedAdd(int left, int right) {
        return (int) Math.min(Integer.MAX_VALUE, (long) left + right);
    }

    private static void mergeCounts(Map<CurrencyIdentity, Integer> into, Map<CurrencyIdentity, Integer> values) {
        values.forEach((identity, count) -> {
            if (identity != null && count != null && count > 0) into.merge(identity, count, ObservationalEconomyData::saturatedAdd);
        });
    }

    public void recordRegion(String region, Map<CurrencyIdentity, Integer> values) {
        if (region == null || region.isBlank() || regional.size() >= MAX_REGIONS && !regional.containsKey(region)) return;
        mergeCounts(regional.computeIfAbsent(region, ignored -> new EnumMap<>(CurrencyIdentity.class)), values);
        setDirty();
    }

    public void recordPurchase(CurrencyIdentity identity, int count) {
        if (identity != null && count > 0) {
            purchases.merge(identity, count, ObservationalEconomyData::saturatedAdd);
            setDirty();
        }
    }

    public void recordRelease(Map<CurrencyIdentity, Integer> values) {
        mergeCounts(released, values);
        setDirty();
    }

    public void recordExchange(CurrencyIdentity identity, int count, String merchant) {
        if (identity == null || count <= 0 || merchant == null || merchant.isBlank()) return;
        ExchangeKey key = new ExchangeKey(identity, merchant);
        if (exchanges.size() >= MAX_EXCHANGES && !exchanges.containsKey(key)) return;
        exchanges.merge(key, count, ObservationalEconomyData::saturatedAdd);
        setDirty();
    }

    public List<ObservationalSpiritExport.Exchange> exchanges() {
        return exchanges.entrySet().stream().map(entry -> new ObservationalSpiritExport.Exchange(
                entry.getKey().identity(), entry.getValue(), entry.getKey().merchant())).toList();
    }

    public void recordActivity() { if (activity < Long.MAX_VALUE) activity++; setDirty(); }
    public long activity() { return activity; }
    public Map<String, Map<CurrencyIdentity, Integer>> regional() {
        var copy = new LinkedHashMap<String, Map<CurrencyIdentity, Integer>>();
        regional.forEach((key, value) -> copy.put(key, Map.copyOf(value)));
        return Map.copyOf(copy);
    }
    public Map<CurrencyIdentity, Integer> purchases() { return Map.copyOf(purchases); }
    public Map<CurrencyIdentity, Integer> released() { return Map.copyOf(released); }

    private static EnumMap<CurrencyIdentity, Integer> readCounts(CompoundTag values) {
        var counts = new EnumMap<CurrencyIdentity, Integer>(CurrencyIdentity.class);
        for (var identity : CurrencyIdentity.values()) {
            int count = values.getInt(identity.id());
            if (count > 0) counts.put(identity, count);
        }
        return counts;
    }

    private static CompoundTag writeCounts(Map<CurrencyIdentity, Integer> counts) {
        var values = new CompoundTag();
        counts.forEach((identity, count) -> values.putInt(identity.id(), count));
        return values;
    }

    public static ObservationalEconomyData load(CompoundTag tag) {
        var data = new ObservationalEconomyData();
        data.activity = Math.max(0, tag.getLong("Activity"));
        for (Tag value : tag.getList("Regions", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) value;
            String name = entry.getString("Name");
            if (name.isBlank() || data.regional.size() >= MAX_REGIONS && !data.regional.containsKey(name)) continue;
            var row = readCounts(entry.getCompound("Values"));
            if (!row.isEmpty()) data.regional.put(name, row);
        }
        data.purchases.putAll(readCounts(tag.getCompound("Purchases")));
        data.released.putAll(readCounts(tag.getCompound("Released")));
        for (Tag value : tag.getList("Exchanges", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) value;
            String savedIdentity = entry.getString("Identity");
            String merchant = entry.getString("Merchant");
            int count = entry.getInt("Count");
            if (merchant.isBlank() || count <= 0) continue;
            for (var identity : CurrencyIdentity.values()) {
                if (!identity.id().equals(savedIdentity)) continue;
                var key = new ExchangeKey(identity, merchant);
                if (data.exchanges.size() < MAX_EXCHANGES || data.exchanges.containsKey(key)) data.exchanges.put(key, count);
                break;
            }
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        tag.putLong("Activity", activity);
        var regions = new ListTag();
        regional.forEach((name, counts) -> {
            var entry = new CompoundTag();
            entry.putString("Name", name);
            entry.put("Values", writeCounts(counts));
            regions.add(entry);
        });
        tag.put("Regions", regions);
        tag.put("Purchases", writeCounts(purchases));
        tag.put("Released", writeCounts(released));
        var rows = new ListTag();
        exchanges.forEach((key, count) -> {
            var entry = new CompoundTag();
            entry.putString("Identity", key.identity().id());
            entry.putString("Merchant", key.merchant());
            entry.putInt("Count", count);
            rows.add(entry);
        });
        tag.put("Exchanges", rows);
        return tag;
    }
}
