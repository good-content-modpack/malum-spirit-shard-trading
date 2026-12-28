package com.goodcontent.spiritshardtrading.trader;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Durable target state lets a moved post retarget a trader whose old chunk is unloaded. */
public final class TraderCampData extends SavedData {
    private static final String DATA_NAME = "spirit_shard_trading_trader_camp";
    @Nullable private UUID traderId;
    private String dimension = "minecraft:overworld";
    private long targetPos;
    private String facing = Direction.NORTH.getName();
    @Nullable private BlockPos firePos;
    private final java.util.Map<UUID, TraderCampData> visits = new java.util.HashMap<>();
    private TraderCampData owner;
    @Nullable private UUID anchorOwner;
    private long anchorPos;
    private long expiresAt;
    @Nullable private FairWindow fairWindow;
    private final ListTag rejectedVisits = new ListTag();

    record FairWindow(long start, long end, long occurrence) {
        boolean expired(long time) { return time < start || time >= end; }
    }

    @Nullable FairWindow fairWindow() { return fairWindow; }

    void setFairWindow(long start, long end, long occurrence) {
        if (end <= start) return;
        var updated = new FairWindow(start, end, occurrence);
        if (updated.equals(fairWindow)) return;
        fairWindow = updated;
        setDirty();
        if (owner != null) owner.setDirty();
    }

    static TraderCampData ordinary(ServerLevel level, UUID trader) {
        TraderCampData root = get(level);
        if (root.belongsTo(trader)) return root;
        return root.visits.computeIfAbsent(trader, id -> {
            TraderCampData visit = new TraderCampData();
            visit.owner = root;
            return visit;
        });
    }

    static boolean hasOrdinaryVisit(ServerLevel level, UUID trader) {
        TraderCampData root = get(level);
        TraderCampData visit = root.visits.get(trader);
        return root.belongsTo(trader) || visit != null && visit.belongsTo(trader);
    }

    static java.util.List<UUID> ordinaryTraderIds(ServerLevel level) {
        TraderCampData root = get(level);
        java.util.List<UUID> ids = new java.util.ArrayList<>(root.visits.keySet());
        if (root.traderId != null) ids.add(root.traderId);
        return ids;
    }

    void begin(UUID player, BlockPos anchor, long expiry) {
        anchorOwner = player;
        anchorPos = anchor.asLong();
        expiresAt = expiry;
        setDirty();
        if (owner != null) owner.setDirty();
    }

    boolean expired(long time) { return expiresAt > 0 && time >= expiresAt; }
    long expiresAt() { return expiresAt; }
    @Nullable UUID anchorOwner() { return anchorOwner; }
    boolean near(BlockPos pos) {
        return BlockPos.of(anchorPos).distSqr(pos) <= 256.0D * 256.0D
                || targetPos().distSqr(pos) <= 256.0D * 256.0D;
    }

    public static TraderCampData get(final ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                TraderCampData::load, TraderCampData::new, DATA_NAME);
    }

    public static TraderCampData forTrader(final net.minecraft.world.entity.npc.WanderingTrader trader) {
        ServerLevel level = (ServerLevel) trader.level();
        return SpiritFairVisits.isFair(trader) ? fair(level, trader.getUUID()) : ordinary(level, trader.getUUID());
    }

    static TraderCampData fair(final ServerLevel level) {
        return level.getServer().overworld().getDataStorage().computeIfAbsent(
                TraderCampData::load, TraderCampData::new, DATA_NAME + "_spirit_fair");
    }

    static boolean hasFairVisit(final ServerLevel level, final UUID trader) {
        TraderCampData visit = fair(level).visits.get(trader);
        return visit != null && visit.belongsTo(trader);
    }

    static java.util.List<UUID> fairTraderIds(final ServerLevel level) {
        return java.util.List.copyOf(fair(level).visits.keySet());
    }

    static TraderCampData fair(final ServerLevel level, final UUID trader) {
        TraderCampData root = fair(level);
        return root.visits.computeIfAbsent(trader, id -> {
            TraderCampData visit = new TraderCampData();
            visit.owner = root;
            return visit;
        });
    }

    public static TraderCampData load(final CompoundTag tag) {
        TraderCampData data = readVisit(tag);
        UUID rootId = data.traderId;
        if (rootId != null && !validTarget(tag)) {
            data.traderId = null;
            CompoundTag rejected = tag.copy();
            rejected.remove("Visits");
            rejected.remove("RejectedVisits");
            data.rejectedVisits.add(rejected);
        }
        for (var rejected : tag.getList("RejectedVisits", Tag.TAG_COMPOUND)) data.rejectedVisits.add(rejected.copy());
        for (var entry : tag.getList("Visits", Tag.TAG_COMPOUND)) {
            CompoundTag stored = (CompoundTag) entry;
            UUID id = stored.hasUUID("VisitId") ? stored.getUUID("VisitId") : null;
            if (id == null || id.equals(rootId) || !stored.hasUUID("Trader") || !id.equals(stored.getUUID("Trader"))
                    || !validTarget(stored) || data.visits.containsKey(id) || stored.contains("Visits")) {
                data.rejectedVisits.add(stored.copy());
                data.setDirty();
                continue;
            }
            TraderCampData visit = readVisit(stored);
            visit.owner = data;
            data.visits.put(id, visit);
        }
        return data;
    }

    private static boolean validTarget(CompoundTag tag) {
        if (!tag.contains("TargetPos", Tag.TAG_LONG) || !tag.contains("Dimension", Tag.TAG_STRING)
                || ResourceLocation.tryParse(tag.getString("Dimension")) == null) return false;
        Direction facing = Direction.byName(tag.getString("Facing"));
        return facing != null && facing.getAxis().isHorizontal();
    }

    private static TraderCampData readVisit(CompoundTag tag) {
        TraderCampData data = new TraderCampData();
        if (tag.hasUUID("Trader")) data.traderId = tag.getUUID("Trader");
        if (tag.contains("Dimension")) data.dimension = tag.getString("Dimension");
        data.targetPos = tag.getLong("TargetPos");
        data.anchorOwner = tag.hasUUID("AnchorOwner") ? tag.getUUID("AnchorOwner") : null;
        data.anchorPos = tag.getLong("AnchorPos");
        data.expiresAt = tag.getLong("ExpiresAt");
        if (tag.contains("FirePos", net.minecraft.nbt.Tag.TAG_LONG)) data.firePos = BlockPos.of(tag.getLong("FirePos"));
        if (tag.contains("Facing")) data.facing = tag.getString("Facing");
        if (tag.contains("FairStart", Tag.TAG_LONG) && tag.contains("FairEnd", Tag.TAG_LONG) && tag.contains("FairOccurrence", Tag.TAG_LONG)) {
            long start = tag.getLong("FairStart"), end = tag.getLong("FairEnd");
            if (end > start) data.fairWindow = new FairWindow(start, end, tag.getLong("FairOccurrence"));
        }
        return data;
    }

    @Override
    public CompoundTag save(final CompoundTag tag) {
        if (traderId != null) tag.putUUID("Trader", traderId);
        tag.putString("Dimension", dimension);
        tag.putLong("TargetPos", targetPos);
        if (anchorOwner != null) tag.putUUID("AnchorOwner", anchorOwner);
        tag.putLong("AnchorPos", anchorPos);
        tag.putLong("ExpiresAt", expiresAt);
        if (firePos != null) tag.putLong("FirePos", firePos.asLong());
        tag.putString("Facing", facing);
        net.minecraft.nbt.ListTag storedVisits = new net.minecraft.nbt.ListTag();
        visits.forEach((id, visit) -> {
            CompoundTag stored = visit.save(new CompoundTag());
            stored.putUUID("VisitId", id);
            storedVisits.add(stored);
        });
        if (!storedVisits.isEmpty()) tag.put("Visits", storedVisits);
        if (!rejectedVisits.isEmpty()) tag.put("RejectedVisits", rejectedVisits.copy());
        if (fairWindow != null) {
            tag.putLong("FairStart", fairWindow.start());
            tag.putLong("FairEnd", fairWindow.end());
            tag.putLong("FairOccurrence", fairWindow.occurrence());
        }
        return tag;
    }

    public void setTarget(final UUID trader, final String dimension, final BlockPos pos, final Direction facing) {
        if (!trader.equals(traderId) || !dimension.equals(this.dimension) || pos.asLong() != targetPos
                || !facing.getName().equals(this.facing)) firePos = null;
        traderId = trader;
        this.dimension = dimension;
        targetPos = pos.asLong();
        this.facing = facing.getName();
        setDirty();
        if (owner != null) owner.setDirty();
    }

    @Nullable public BlockPos firePos() { return firePos; }
    public void setFirePos(@Nullable BlockPos pos) {
        firePos = pos == null ? null : pos.immutable();
        setDirty();
        if (owner != null) owner.setDirty();
    }

    public boolean belongsTo(final UUID trader) { return trader.equals(traderId); }
    public String dimension() { return dimension; }
    public BlockPos targetPos() { return BlockPos.of(targetPos); }

    public Direction facing() {
        Direction parsed = Direction.byName(facing);
        return parsed != null && parsed.getAxis().isHorizontal() ? parsed : Direction.NORTH;
    }

    public void clear(final UUID trader) {
        if (belongsTo(trader) || owner != null && owner.visits.get(trader) == this) {
            traderId = null;
            firePos = null;
            fairWindow = null;
            setDirty();
            if (owner != null) {
                owner.visits.remove(trader);
                owner.setDirty();
            }
        }
    }
}
