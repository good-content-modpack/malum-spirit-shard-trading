package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.config.EconomyConfig;
import com.goodcontent.spiritshardtrading.diagnostics.PlaytestDiagnostics;
import com.goodcontent.spiritshardtrading.diagnostics.PlaytestLog;
import com.goodcontent.spiritshardtrading.api.event.SpiritAcquiredEvent;
import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ServerLevelData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class WanderingTraderVisits {
    public static final String THEME_TAG = "spirit_shard_trading:wandering_trader_theme";
    static final String EXPIRY_TAG = "spirit_shard_trading:visit_expiry";
    public static final long VISIT_TICKS = 7L * 24_000L;
    public static final int MIN_INTERVAL_TICKS = 5 * 12_000;
    public static final int MAX_INTERVAL_TICKS = 9 * 12_000;
    public static final int PLACEMENT_RETRY_TICKS = 1_200;

    static int nextInterval(net.minecraft.util.RandomSource random) {
        return MIN_INTERVAL_TICKS + random.nextInt(MAX_INTERVAL_TICKS - MIN_INTERVAL_TICKS + 1);
    }

    private WanderingTraderVisits() {
    }

    @SubscribeEvent
    public static void onSpiritAcquired(final SpiritAcquiredEvent event) {
        final ServerPlayer player = event.getPlayer();
        if (!livingParticipant(player)) return;
        final ServerLevel overworld = player.serverLevel().getServer().overworld();
        SpiritCollectionHistory.get(overworld).record(player.getUUID(),
                CurrencyIdentity.fromItemId(event.getSpiritId()), event.getCount(), overworld.getGameTime());
    }

    @SubscribeEvent
    public static void pruneCollectionHistory(final TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        final ServerLevel overworld = event.getServer().overworld();
        final long gameTime = overworld.getGameTime();
        // At most one global sweep per day; check periodically so a skipped boundary can retry.
        if (gameTime % 1200 == 0) SpiritCollectionHistory.get(overworld).pruneExpired(gameTime);
    }

    static ServerPlayer collectionAnchor(final ServerLevel level, final WanderingTrader trader) {
        return collectionAnchor(level.players(), trader);
    }

    static ServerPlayer collectionAnchor(final java.util.List<ServerPlayer> players, final WanderingTrader trader) {
        return players.stream()
                .filter(player -> eligibleAnchor(trader.level(), player))
                .min(Comparator.comparingDouble((ServerPlayer player) -> player.distanceToSqr(trader))
                        .thenComparing(ServerPlayer::getUUID))
                .orElse(null);
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(final EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof WanderingTrader trader) || event.getLevel().isClientSide()) {
            return;
        }
        final String storedId = trader.getPersistentData().getString(THEME_TAG);
        final WanderingTraderTheme storedTheme = WanderingTraderTheme.fromId(storedId);
        if (storedTheme != null) {
            applyTheme(trader, storedTheme, false);
        } else {
            applyTheme(trader, WanderingTraderTheme.forUuid(trader.getUUID()), false);
        }
        TraderCampService.restoreOnJoin(trader);
        if (trader.isRemoved()) event.setCanceled(true);
    }

    public static int tickScheduledVisit(
            final ServerLevel level,
            final ServerLevelData levelData,
            final SpawnAttempt spawnAttempt) {
        if (!level.dimension().equals(Level.OVERWORLD)) {
            return 0;
        }
        final GameRules rules = level.getGameRules();
        if (!rules.getBoolean(GameRules.RULE_DO_TRADER_SPAWNING)
                || !rules.getBoolean(GameRules.RULE_DOMOBSPAWNING)) {
            return 0;
        }

        final long gameTime = level.getGameTime();
        TraderCampService.expireOrdinaryVisits(level);
        if (level.players().stream().noneMatch(player -> eligibleAnchor(level, player))) return 0;
        final WanderingTraderScheduleData schedule = WanderingTraderScheduleData.get(level);
        if (!schedule.initialized()) {
            int interval = nextInterval(level.random);
            schedule.initializeIfNeeded(gameTime, interval);
            if (PlaytestDiagnostics.LOG.enabled("visits")) PlaytestDiagnostics.LOG.event(
                    "visits", "trader.schedule", "server", "initialized", "first_eligible_tick",
                    () -> PlaytestLog.fields("tick", gameTime, "interval_ticks", interval));
        }
        if (!schedule.isVisitDue(gameTime)) return 0;
        // A failed site keeps this arrival pending; never roll another multi-day interval.
        schedule.scheduleRetry(gameTime, PLACEMENT_RETRY_TICKS);
        final UUID previousId = levelData.getWanderingTraderId();
        final SpawnOwnership ownership = new SpawnOwnership();
        boolean committed = false;
        try {
            final WanderingTrader trader = admitVisit(level, levelData, schedule, spawnAttempt, ownership, gameTime);
            if (trader == null) return 0;
            committed = true;
            return 1;
        } finally {
            if (!committed) {
                try {
                    ownership.rollback(level);
                } finally {
                    levelData.setWanderingTraderId(previousId);
                }
            }
        }
    }

    private static WanderingTrader admitVisit(ServerLevel level, ServerLevelData levelData,
            WanderingTraderScheduleData schedule, SpawnAttempt spawnAttempt, SpawnOwnership ownership, long gameTime) {
        if (!spawnAttempt.spawn(level, ownership)) {
            visitOutcome(VisitOutcome.SPAWN_REJECTED, gameTime);
            return null;
        }

        final WanderingTrader trader = ownership.trader;
        final UUID traderId = levelData.getWanderingTraderId();
        if (trader == null || !trader.getUUID().equals(traderId) || !trader.isAlive() || level.getEntity(traderId) != trader) {
            LogUtils.getLogger().warn("Scheduled trader spawn did not publish its own live entity (published UUID: {})", traderId);
            visitOutcome(VisitOutcome.TRADER_MISSING, gameTime);
            return null;
        }

        final ServerPlayer anchor = collectionAnchor(level, trader);
        if (anchor == null || anchor.distanceToSqr(trader) > 256.0D * 256.0D) {
            visitOutcome(VisitOutcome.ANCHOR_MISSING, gameTime);
            return null;
        }
        // The Founders transaction only chooses the first currency. It does not bypass the
        // scheduled date, placement, camp, or finite stock checks above and below.
        final WanderingTraderTheme theme;
        if (schedule.hasPendingFirstCurrency()) {
            theme = schedule.nextTheme();
        } else {
            var affordable = TraderAffordability.affordableThemes(anchor);
            theme = SpiritCollectionHistory.get(level).selectTheme(anchor.getUUID(), gameTime, level.random,
                    affordable.isEmpty() ? java.util.List.of(WanderingTraderTheme.values()) : affordable);
        }
        trader.getPersistentData().putLong(EXPIRY_TAG, gameTime + VISIT_TICKS);
        trader.setDespawnDelay((int) VISIT_TICKS);
        applyTheme(trader, theme, true);
        if (!TraderCampService.createForVisit(trader, theme)) {
            visitOutcome(VisitOutcome.CAMP_REJECTED, gameTime);
            return null;
        }
        TraderCampData.forTrader(trader).begin(anchor.getUUID(), anchor.blockPosition(), gameTime + VISIT_TICKS);
        schedule.completeVisit(gameTime, nextInterval(level.random), trader.getUUID());
        if (PlaytestDiagnostics.LOG.enabled("visits")) PlaytestDiagnostics.LOG.event(
                "visits", "trader.visit", "server", VisitOutcome.COMMITTED.result(), VisitOutcome.COMMITTED.reason(),
                () -> PlaytestLog.fields("trader", trader.getUUID(), "theme", theme.id(), "tick", gameTime, "expiry_tick", gameTime + VISIT_TICKS));
        if (EconomyConfig.wanderingTraderAnnounceArrival()) {
            try {
                announceArrival(level, trader, theme);
            } catch (RuntimeException ex) {
                LogUtils.getLogger().warn("Committed trader arrival notification failed for {}", trader.getUUID(), ex);
            }
        }
        return trader;
    }

    private static void visitOutcome(VisitOutcome outcome, long tick) {
        if (PlaytestDiagnostics.LOG.enabled("visits")) PlaytestDiagnostics.LOG.event(
                "visits", "trader.visit", "server", outcome.result(), outcome.reason(),
                () -> PlaytestLog.fields("tick", tick, "retry_ticks", PLACEMENT_RETRY_TICKS));
    }

    public static ServerPlayer randomEligiblePlayer(final ServerLevel level) {
        final var eligible = level.players().stream()
                .filter(player -> eligibleAnchor(level, player)).toList();
        return eligible.isEmpty() ? null : eligible.get(level.random.nextInt(eligible.size()));
    }

    static boolean eligibleAnchor(Level level, ServerPlayer player) {
        return player.level() == level && livingParticipant(player);
    }

    private static boolean livingParticipant(ServerPlayer player) {
        return livingParticipant(player.isAlive(), player.isSpectator());
    }

    static boolean livingParticipant(boolean alive, boolean spectator) {
        return alive && !spectator;
    }

    /** Exact native allocations, captured before Forge's cancellable insertion hook. */
    public static final class SpawnOwnership {
        private WanderingTrader trader;
        private final List<TraderLlama> llamas = new ArrayList<>(2);

        public void record(Entity entity) {
            if (entity instanceof WanderingTrader created) {
                trader = created;
            } else if (entity instanceof TraderLlama llama) {
                llamas.add(llama);
            }
        }

        private void rollback(ServerLevel level) {
            for (TraderLlama llama : llamas) {
                if (llama.level() != level || llama.isRemoved() || llama.isTamed() || llama.getOwnerUUID() != null) continue;
                Entity leash = llama.getLeashHolder();
                if (leash == null || leash == trader) llama.discard();
            }
            if (trader != null && trader.level() == level && !trader.isRemoved()) {
                // An allocation rejected before publication or in a hidden chunk may not
                // resolve by UUID. Discard only that exact object, never a UUID peer's camp.
                if (level.getEntity(trader.getUUID()) == trader) TraderCampService.depart(trader, level);
                else trader.discard();
            }
        }
    }

    public static void applyTheme(
            final WanderingTrader trader,
            final WanderingTraderTheme theme,
            final boolean replaceCustomName) {
        trader.getPersistentData().putString(THEME_TAG, theme.id());
        ((TraderThemeSync) trader).spiritShardTrading$setThemeId(theme.id());
        if (replaceCustomName || !trader.hasCustomName()) {
            trader.setCustomName(theme.displayName());
            trader.setCustomNameVisible(false);
        }
    }

    static void announceArrival(
            final ServerLevel level,
            final WanderingTrader trader,
            final WanderingTraderTheme theme) {
        final Component message = Component.translatable(
                "message.spirit_shard_trading.wandering_trader.arrival",
                theme.displayName(),
                level.dimension().location().toString(),
                trader.blockPosition().getX(),
                trader.blockPosition().getY(),
                trader.blockPosition().getZ());
        level.getServer().getPlayerList().broadcastSystemMessage(message, false);
    }

    @FunctionalInterface
    public interface SpawnAttempt {
        boolean spawn(ServerLevel level, SpawnOwnership ownership);
    }
}
