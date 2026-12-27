package com.goodcontent.spiritshardtrading.trader;

import net.minecraft.world.entity.ai.goal.Goal;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TraderCampGoalTest {
    @Test void campNavigationUsesTheSharedMovementLockAndTicksAtFullRate() {
        // These scheduling contracts are independent of a loaded trader or Forge world.
        var goal = new TraderCampGoal(null);
        assertEquals(Set.of(Goal.Flag.MOVE), goal.getFlags());
        assertTrue(goal.requiresUpdateEveryTick(), "repath and fallback count server ticks, not half-rate AI updates");
    }
}
