package com.goodcontent.spiritshardtrading.trader;

import net.minecraft.world.entity.ai.goal.Goal;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TraderCampGoalTest {
    @Test void sequentialTargetsAndArrivalDoNotInheritStuckTime() {
        var progress = new TraderCampGoal.Progress();
        var initial = new net.minecraft.core.BlockPos(0, 0, 0);
        assertTrue(progress.retarget(initial));
        assertFalse(progress.stuck(4));
        for (int i = 0; i < 599; i++) assertFalse(progress.stuck(5));
        assertTrue(progress.retarget(initial.east()));
        assertFalse(progress.stuck(100));
        for (int i = 0; i < 599; i++) assertFalse(progress.stuck(101));
        assertTrue(progress.stuck(101));
        progress.resetDistance();
        assertFalse(progress.retarget(initial.east()));
        assertFalse(progress.stuck(100));
    }

    @Test void canonicalAwningTintsAndLegacyAliasesAgree() {
        var colors = new java.util.HashSet<Integer>();
        for (var theme : WanderingTraderTheme.values()) colors.add(TraderCampPostRenderer.colorFor(theme.id()));
        assertEquals(5, colors.size());
        for (String alias : java.util.List.of("arcane", "aerial", "aqueous", "sacred", "wicked", "infernal", "earthen", "tempo")) {
            assertEquals(TraderCampPostRenderer.colorFor(WanderingTraderTheme.fromId(alias).id()), TraderCampPostRenderer.colorFor(alias));
        }
        assertEquals(0xFFF0E7CC, TraderCampPostRenderer.colorFor("no-match"));
    }

    @Test void heldPostsUseTheCorrectClockAtTheExpiryBoundary() {
        var ordinary = new net.minecraft.nbt.CompoundTag();
        ordinary.putLong("VisitExpiry", 100);
        assertFalse(TraderCampPostItem.expiredByClock(ordinary, 99, 1000));
        assertTrue(TraderCampPostItem.expiredByClock(ordinary, 100, 1));
        var fair = new net.minecraft.nbt.CompoundTag();
        fair.putBoolean("SpiritFair", true);
        fair.putLong("FairEnd", 200);
        assertFalse(TraderCampPostItem.expiredByClock(fair, 10_000, 199));
        assertTrue(TraderCampPostItem.expiredByClock(fair, 1, 200));
        fair.putInt("FairEnd", 200);
        assertFalse(TraderCampPostItem.expiredByClock(fair, 1, 200));
    }

    @Test void idlePathsAndFailedRelocationsHaveIndependentBackoffs() {
        var retry = new TraderCampGoal.RetryWindow();
        assertTrue(retry.path(100));
        assertTrue(retry.relocate(100));
        for (long tick = 101; tick < 120; tick++) assertFalse(retry.path(tick));
        assertTrue(retry.path(120));
        assertFalse(retry.relocate(199));
        assertTrue(retry.relocate(200));
        retry.reset();
        assertTrue(retry.path(201));
        assertTrue(retry.relocate(201));
    }

    @Test void campNavigationUsesTheSharedMovementLockAndTicksAtFullRate() {
        // These scheduling contracts are independent of a loaded trader or Forge world.
        var goal = new TraderCampGoal(null);
        assertEquals(Set.of(Goal.Flag.MOVE), goal.getFlags());
        assertTrue(goal.requiresUpdateEveryTick(), "repath and fallback count server ticks, not half-rate AI updates");
    }
}
