package com.goodcontent.spiritshardtrading.trader;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.npc.WanderingTrader;

/** Keeps a scheduled trader at its post and walks it to a relocated post. */
final class TraderCampGoal extends Goal {
    private final WanderingTrader trader;
    private final Progress progress = new Progress();
    private final RetryWindow retry = new RetryWindow();

    TraderCampGoal(final WanderingTrader trader) {
        this.trader = trader;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return TraderCampService.isActiveScheduledTrader(trader)
                && trader.getPersistentData().contains(TraderCampService.CAMP_POS_TAG);
    }

    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        if (trader.isLeashed()) {
            trader.getNavigation().stop();
            progress.resetDistance();
            return;
        }
        if (!(trader.level() instanceof ServerLevel level)) return;
        var target = TraderCampService.targetPosition(trader);
        if (progress.retarget(target)) {
            trader.getNavigation().stop();
            retry.reset();
        }
        if (TraderCampService.hasReachedCamp(trader)) {
            trader.getNavigation().stop();
            progress.resetDistance();
            return;
        }
        boolean stuck = progress.stuck(trader.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(target)));
        long now = level.getGameTime();
        if (retry.path(now) && level.hasChunkAt(target)) {
            trader.getNavigation().moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, 0.8D);
        }
        if (stuck && retry.relocate(now) && TraderCampService.moveToCamp(trader)) progress.resetDistance();
    }

    @Override
    public void start() {
        progress.reset();
        retry.reset();
    }

    @Override public void stop() { trader.getNavigation().stop(); }

    static final class Progress {
        private BlockPos target;
        private int stuckTicks;
        private double bestDistance = Double.MAX_VALUE;

        boolean retarget(BlockPos next) {
            if (next.equals(target)) return false;
            target = next.immutable();
            resetDistance();
            return true;
        }

        boolean stuck(double distance) {
            if (distance + 0.04D < bestDistance) {
                bestDistance = distance;
                stuckTicks = 0;
            } else if (stuckTicks < 600) stuckTicks++;
            return stuckTicks >= 600;
        }

        void resetDistance() { stuckTicks = 0; bestDistance = Double.MAX_VALUE; }
        void reset() { target = null; resetDistance(); }
    }

    static final class RetryWindow {
        private long nextPath = Long.MIN_VALUE;
        private long nextRelocation = Long.MIN_VALUE;
        boolean path(long now) {
            if (now < nextPath) return false;
            nextPath = now + 20;
            return true;
        }
        boolean relocate(long now) {
            if (now < nextRelocation) return false;
            nextRelocation = now + 100;
            return true;
        }
        void reset() { nextPath = nextRelocation = Long.MIN_VALUE; }
    }
}
