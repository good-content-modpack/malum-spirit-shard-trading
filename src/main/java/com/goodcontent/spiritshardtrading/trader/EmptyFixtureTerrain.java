package com.goodcontent.spiritshardtrading.trader;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;

/** Synchronous native fixtures can borrow a loaded, empty terrain volume, never an occupied one. */
final class EmptyFixtureTerrain implements AutoCloseable {
    private final Function<BlockPos, BlockState> readEmpty;
    private final BiPredicate<BlockPos, BlockState> restore;
    private final Map<BlockPos, BlockState> original = new LinkedHashMap<>();

    EmptyFixtureTerrain(ServerLevel level) {
        this(pos -> {
            if (!level.hasChunkAt(pos) || !level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return null;
            var state = level.getBlockState(pos);
            var chunk = level.getChunkAt(pos);
            return state.isAir() && !chunk.getBlockEntities().containsKey(pos) && chunk.getBlockEntityNbt(pos) == null ? state : null;
        }, (pos, state) -> level.hasChunkAt(pos) && (level.getBlockState(pos) == state
                || level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS)
                && level.getBlockState(pos) == state));
    }

    EmptyFixtureTerrain(Function<BlockPos, BlockState> readEmpty, BiPredicate<BlockPos, BlockState> restore) {
        this.readEmpty = readEmpty;
        this.restore = restore;
    }

    void reserve(BlockPos min, BlockPos max) {
        var staged = new LinkedHashMap<BlockPos, BlockState>();
        for (BlockPos cursor : BlockPos.betweenClosed(min, max)) {
            BlockPos pos = cursor.immutable();
            BlockState state = readEmpty.apply(pos);
            if (state == null || !state.isAir() || original.containsKey(pos)) {
                throw new IllegalStateException("Native fixture terrain must be loaded, empty and unclaimed: " + pos);
            }
            staged.put(pos, state);
        }
        original.putAll(staged);
    }

    @Override public void close() {
        IllegalStateException failure = null;
        var topDown = original.entrySet().stream().sorted(Comparator.comparingInt(
                (Map.Entry<BlockPos, BlockState> entry) -> entry.getKey().getY()).reversed()).toList();
        for (var entry : topDown) {
            try {
                if (!restore.test(entry.getKey(), entry.getValue())) {
                    throw new IllegalStateException("Could not restore native fixture cell " + entry.getKey());
                }
            } catch (RuntimeException restoreFailure) {
                if (failure == null) failure = new IllegalStateException("Native fixture terrain rollback failed");
                failure.addSuppressed(restoreFailure);
            }
        }
        original.clear();
        if (failure != null) throw failure;
    }
}
