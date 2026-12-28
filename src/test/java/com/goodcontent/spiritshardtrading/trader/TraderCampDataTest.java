package com.goodcontent.spiritshardtrading.trader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

final class TraderCampDataTest {
    @Test
    void relocatedTargetAndFacingSurviveSaveAndReload() {
        UUID trader = UUID.fromString("4b45b814-1015-4536-89c7-5aadd21917e3");
        BlockPos original = new BlockPos(321, 72, -654);
        BlockPos moved = new BlockPos(-98, 68, 207);
        TraderCampData data = new TraderCampData();

        data.setTarget(trader, "minecraft:overworld", original, Direction.SOUTH);
        data.setTarget(trader, "minecraft:overworld", moved, Direction.EAST);
        TraderCampData reloaded = TraderCampData.load(data.save(new CompoundTag()));

        assertTrue(reloaded.belongsTo(trader));
        assertEquals("minecraft:overworld", reloaded.dimension());
        assertEquals(moved, reloaded.targetPos());
        assertEquals(Direction.EAST, reloaded.facing());
    }

    @Test
    void firePositionPersistsButRelocationOrDepartureInvalidatesIt() {
        UUID trader = UUID.randomUUID();
        TraderCampData data = new TraderCampData();
        BlockPos post = new BlockPos(10, 65, 10);
        BlockPos fire = post.east(2);
        data.setTarget(trader, "minecraft:overworld", post, Direction.NORTH);
        data.setFirePos(fire);
        TraderCampData loaded = TraderCampData.load(data.save(new CompoundTag()));
        assertEquals(fire, loaded.firePos());
        loaded.setTarget(trader, "minecraft:overworld", post.east(20), Direction.NORTH);
        assertEquals(null, loaded.firePos(), "An unloaded old fire must become obsolete on retarget");
        loaded.setFirePos(fire);
        loaded.clear(trader);
        assertEquals(null, loaded.firePos());
    }

    @Test
    void visitOwnerLocalityAndDeadlineSurviveRestartAndRelocation() {
        UUID trader = UUID.randomUUID(), player = UUID.randomUUID();
        TraderCampData data = new TraderCampData();
        BlockPos anchor = new BlockPos(100, 70, 100);
        data.setTarget(trader, "minecraft:overworld", anchor, Direction.NORTH);
        data.begin(player, anchor, 12_345);
        data.setTarget(trader, "minecraft:overworld", anchor.east(600), Direction.WEST);
        TraderCampData loaded = TraderCampData.load(data.save(new CompoundTag()));
        assertEquals(player, loaded.anchorOwner());
        assertEquals(12_345, loaded.expiresAt());
        assertFalse(loaded.expired(12_344));
        assertTrue(loaded.expired(12_345));
        assertTrue(loaded.near(anchor.east(256)));
        assertTrue(loaded.near(anchor.east(600)));
        assertFalse(loaded.near(anchor.east(300)));
    }

    @Test
    void fairWindowCanExpireWithoutAnEntityOrLoadedChunk() {
        UUID trader = UUID.randomUUID();
        var camp = new TraderCampData();
        camp.setTarget(trader, "minecraft:overworld", new BlockPos(40000, 80, 40000), Direction.NORTH);
        camp.setFairWindow(12000, 24000, 7);
        var reloaded = TraderCampData.load(camp.save(new CompoundTag()));
        assertEquals(7, reloaded.fairWindow().occurrence());
        assertFalse(reloaded.fairWindow().expired(23999));
        assertTrue(reloaded.fairWindow().expired(24000));
        reloaded.clear(trader);
        assertEquals(null, TraderCampData.load(reloaded.save(new CompoundTag())).fairWindow());
    }

    @Test
    void mismatchedDuplicateAndRootShadowVisitsAreQuarantined() {
        UUID original = UUID.randomUUID(), child = UUID.randomUUID(), bad = UUID.randomUUID();
        var root = visit(original, original, 12);
        var entries = new net.minecraft.nbt.ListTag();
        entries.add(visit(child, child, 24));
        entries.add(visit(child, child, 27));
        entries.add(visit(bad, child, 30));
        entries.add(visit(original, original, 40));
        root.put("Visits", entries);
        var loaded = TraderCampData.load(root);
        loaded.clear(original);
        var saved = loaded.save(new CompoundTag());
        var active = saved.getList("Visits", net.minecraft.nbt.Tag.TAG_COMPOUND);
        assertEquals(1, active.size());
        assertEquals(child, active.getCompound(0).getUUID("Trader"));
        assertEquals(new BlockPos(24, 72, 24).asLong(), active.getCompound(0).getLong("TargetPos"));
        assertEquals(3, saved.getList("RejectedVisits", net.minecraft.nbt.Tag.TAG_COMPOUND).size());
        assertEquals(saved, TraderCampData.load(saved).save(new CompoundTag()));
    }

    private static CompoundTag visit(UUID index, UUID owner, int location) {
        var camp = new TraderCampData();
        camp.setTarget(owner, "minecraft:overworld", new BlockPos(location, 72, location), Direction.WEST);
        var stored = camp.save(new CompoundTag());
        stored.putUUID("VisitId", index);
        return stored;
    }

    @Test
    void clearOnlyRemovesTheMatchingTraderLink() {
        UUID trader = UUID.fromString("843c67c3-7eb8-4f47-8b14-646c7c13aade");
        TraderCampData data = new TraderCampData();
        data.setTarget(trader, "minecraft:overworld", new BlockPos(4, 65, 9), Direction.SOUTH);

        data.clear(UUID.randomUUID());
        assertTrue(data.belongsTo(trader));

        data.clear(trader);
        TraderCampData reloaded = TraderCampData.load(data.save(new CompoundTag()));
        assertFalse(reloaded.belongsTo(trader));
    }
}
