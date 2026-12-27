package com.goodcontent.spiritshardtrading.trader;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class EmptyFixtureTerrainTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        try {
            Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError error) {
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof NoSuchMethodException && cause.getMessage().startsWith("net.minecraftforge.network.NetworkEvent")) return;
            }
            throw error;
        }
    }

    @Test void occupiedOrUnavailableVolumeIsNeverClaimedPartially() {
        BlockPos base = BlockPos.ZERO;
        var restored = new ArrayList<BlockPos>();
        try (var terrain = new EmptyFixtureTerrain(pos -> pos.equals(base.above()) ? Blocks.CHEST.defaultBlockState() : Blocks.AIR.defaultBlockState(),
                (pos, state) -> restored.add(pos))) {
            assertThrows(IllegalStateException.class, () -> terrain.reserve(base, base.above()));
            terrain.reserve(base, base);
        }
        assertEquals(List.of(base), restored);
        try (var unavailable = new EmptyFixtureTerrain(pos -> null, (pos, state) -> fail("unavailable cells must not be restored"))) {
            assertThrows(IllegalStateException.class, () -> unavailable.reserve(base, base));
        }
    }

    @Test void failureInSetupRestoresExactEmptyStatesTopDown() {
        BlockPos base = BlockPos.ZERO;
        var initial = Map.of(base, Blocks.CAVE_AIR.defaultBlockState(), base.above(), Blocks.AIR.defaultBlockState());
        Map<BlockPos, BlockState> cells = new HashMap<>(initial);
        var restored = new ArrayList<BlockPos>();
        assertThrows(IllegalArgumentException.class, () -> {
            try (var terrain = new EmptyFixtureTerrain(cells::get, (pos, state) -> {
                restored.add(pos);
                cells.put(pos, state);
                return true;
            })) {
                terrain.reserve(base, base.above());
                cells.put(base, Blocks.STONE.defaultBlockState());
                cells.put(base.above(), Blocks.DIAMOND_BLOCK.defaultBlockState());
                throw new IllegalArgumentException("test fixture setup failure");
            }
        });
        assertEquals(initial, cells);
        assertEquals(List.of(base.above(), base), restored);
    }
}
