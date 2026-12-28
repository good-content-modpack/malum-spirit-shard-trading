package com.goodcontent.spiritshardtrading.trader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

final class WanderingTraderScheduleDataTest {
    @Test
    void initializesAfterTwoAndAHalfDaysAndRepeatsFourAndAHalfDaysAfterSuccess() {
        final WanderingTraderScheduleData schedule = new WanderingTraderScheduleData();
        schedule.initializeIfNeeded(100L, WanderingTraderVisits.MIN_INTERVAL_TICKS);
        schedule.initializeIfNeeded(200L, 0); // Rechecks must not renew or shorten the initial wait.

        assertFalse(schedule.isVisitDue(60_099L));
        assertTrue(schedule.isVisitDue(60_100L));
        assertEquals(WanderingTraderTheme.POWER, schedule.nextTheme());
        assertEquals(CurrencyIdentity.POWER, schedule.nextCurrencyIdentity());

        final UUID traderId = UUID.fromString("00000000-0000-0000-0000-000000000019");
        schedule.completeVisit(60_100L, WanderingTraderVisits.MAX_INTERVAL_TICKS, traderId);
        assertEquals(168_100L, schedule.nextAttemptGameTime());
        assertEquals(traderId, schedule.activeTraderId());
        assertEquals(WanderingTraderTheme.MOTION, schedule.nextTheme());
        assertEquals(CurrencyIdentity.MOTION, schedule.nextCurrencyIdentity());
    }

    @Test
    void currentSaveRequiresATypedDeadlineButKeepsAnOverdueVisit() {
        var initial = new WanderingTraderScheduleData();
        initial.initializeIfNeeded(100, 60_000);
        for (int bad = 0; bad < 3; bad++) {
            var nbt = initial.save(new CompoundTag());
            if (bad == 0) nbt.remove("NextAttemptGameTime");
            if (bad == 1) nbt.putInt("NextAttemptGameTime", 60_100);
            if (bad == 2) nbt.putLong("NextAttemptGameTime", -1);
            var restored = WanderingTraderScheduleData.load(nbt);
            assertFalse(restored.initialized());
            assertFalse(restored.isVisitDue(100_000));
            restored.initializeIfNeeded(100_000, 60_000);
            assertEquals(160_000, restored.nextAttemptGameTime());
        }
        var overdue = WanderingTraderScheduleData.load(initial.save(new CompoundTag()));
        assertTrue(overdue.isVisitDue(100_000));
        assertEquals(60_100, overdue.nextAttemptGameTime());
    }

    @Test
    void clearingAnOlderVisitDoesNotChangeTheLatestTraderOrDeadline() {
        var schedule = new WanderingTraderScheduleData();
        var old = UUID.randomUUID();
        var latest = UUID.randomUUID();
        schedule.completeVisit(100, 60_000, old);
        schedule.completeVisit(200, 60_000, latest);
        schedule.clearActiveTraderIf(old);
        assertEquals(latest, schedule.activeTraderId());
        schedule.clearActiveTraderIf(latest);
        var saved = WanderingTraderScheduleData.load(schedule.save(new CompoundTag()));
        assertNull(saved.activeTraderId());
        assertEquals(60_200, saved.nextAttemptGameTime());
    }

    @Test
    void retryDoesNotAdvanceThemeAndSavedStateRoundTrips() {
        final WanderingTraderScheduleData schedule = new WanderingTraderScheduleData();
        schedule.initializeIfNeeded(0L, 48_000);
        schedule.scheduleRetry(48_000L, 1_200);

        final WanderingTraderScheduleData loaded = WanderingTraderScheduleData.load(schedule.save(new CompoundTag()));
        assertEquals(49_200L, loaded.nextAttemptGameTime());
        assertEquals(WanderingTraderTheme.POWER, loaded.nextTheme());
        assertEquals(CurrencyIdentity.POWER, loaded.nextCurrencyIdentity());
        assertNull(loaded.activeTraderId());
    }

    @Test
    void intervalRollsStayWithinTwoAndAHalfToFourAndAHalfDaysAndV2TimersAreReinitialized() {
        var random = net.minecraft.util.RandomSource.create(12345L);
        int min = Integer.MAX_VALUE, max = 0;
        for (int i = 0; i < 10000; i++) {
            int interval = WanderingTraderVisits.nextInterval(random);
            assertTrue(interval >= 60_000 && interval <= 108_000);
            min = Math.min(min, interval);
            max = Math.max(max, interval);
        }
        assertTrue(min < 61_000 && max > 107_000);
        CompoundTag legacy = new CompoundTag();
        legacy.putInt("SchemaVersion", 2);
        legacy.putBoolean("Initialized", true);
        legacy.putLong("NextAttemptGameTime", Long.MAX_VALUE);
        var migrated = WanderingTraderScheduleData.load(legacy);
        assertFalse(migrated.initialized());
        migrated.initializeIfNeeded(500, 60_000);
        var loaded = WanderingTraderScheduleData.load(migrated.save(new CompoundTag()));
        assertTrue(loaded.initialized());
        assertEquals(60_500, loaded.nextAttemptGameTime());
        loaded.clearActiveTrader();
        assertEquals(60_500, loaded.nextAttemptGameTime());
        assertEquals(168_000, WanderingTraderVisits.VISIT_TICKS);
    }

    @Test
    void savedThemeAliasesRequireAnOwnedNamespace() {
        var expected = com.goodcontent.spiritshardtrading.spirit.SpiritKind.POWER;
        assertEquals(expected, com.goodcontent.spiritshardtrading.spirit.SpiritKind.fromId("malum:arcane_spirit"));
        assertEquals(expected, com.goodcontent.spiritshardtrading.spirit.SpiritKind.fromId("spirit_shard_trading:power_spirit"));
        for (String invalid : java.util.List.of("othermod:power_spirit", ":power", "malum::arcane", "Malum:arcane")) {
            assertNull(com.goodcontent.spiritshardtrading.spirit.SpiritKind.fromId(invalid));
        }
    }

    @Test
    void themeCycleIsStable() {
        assertEquals(WanderingTraderTheme.MOTION, WanderingTraderTheme.POWER.next());
        assertEquals(WanderingTraderTheme.ENDURANCE, WanderingTraderTheme.MOTION.next());
        assertEquals(WanderingTraderTheme.RENEWAL, WanderingTraderTheme.ENDURANCE.next());
        assertEquals(WanderingTraderTheme.CONTROL, WanderingTraderTheme.RENEWAL.next());
        assertEquals(WanderingTraderTheme.POWER, WanderingTraderTheme.CONTROL.next());
    }

    @Test
    void schemaTwoSavedFirstOverrideAndNextThemeMigrateWithoutLosingIdentity() {
        final CompoundTag legacy = new CompoundTag();
        legacy.putInt("SchemaVersion", 2);
        legacy.putInt("NextThemeIndex", 7); // tempo in the original eight-theme cycle
        legacy.putString("NextCurrencyIdentity", "tempo");
        legacy.putString("FirstCurrency", "work");
        legacy.putString("FoundersTransaction", "old-visit");
        legacy.putLong("NextAttemptGameTime", 48000);

        var migrated = WanderingTraderScheduleData.load(legacy);
        assertEquals(WanderingTraderTheme.POWER, migrated.nextTheme()); // pending first override
        assertEquals(CurrencyIdentity.POWER, migrated.nextCurrencyIdentity());
        var saved = migrated.save(new CompoundTag());
        assertEquals("power", saved.getString("FirstCurrency"));
        assertEquals("motion", saved.getString("NextCurrencyIdentity"));
        assertEquals(1, saved.getInt("NextThemeIndex"));
        assertEquals(48000, migrated.nextAttemptGameTime());
    }

    @Test
    void malformedOrConsumedFirstCurrencyCannotOverrideTheSchedule() {
        var initial = new WanderingTraderScheduleData();
        initial.chooseFirst("retained-transaction", "tempo");
        initial.initializeIfNeeded(100, 60_000);
        for (int kind = 0; kind < 3; kind++) {
            var nbt = initial.save(new CompoundTag());
            if (kind == 0) nbt.putString("FirstCurrency", "removed_currency");
            if (kind == 1) nbt.putInt("FirstCurrency", 2);
            if (kind == 2) nbt.putBoolean("FirstVisitCompleted", true);
            var loaded = WanderingTraderScheduleData.load(nbt);
            assertFalse(loaded.hasPendingFirstCurrency());
            assertEquals(WanderingTraderTheme.POWER, loaded.nextTheme());
            assertEquals(CurrencyIdentity.POWER, loaded.nextCurrencyIdentity());
            assertEquals(60_100, loaded.nextAttemptGameTime());
            assertTrue(loaded.isDirty());
            var saved = loaded.save(new CompoundTag());
            assertEquals("retained-transaction", saved.getString("FoundersTransaction"));
            assertEquals("", saved.getString("FirstCurrency"));
        }
    }

    @Test
    void schemaOneScheduleDerivesItsCurrencyIdentityWithoutChangingLegacyThemeOrder() {
        final CompoundTag legacy = new CompoundTag();
        legacy.putInt("SchemaVersion", 1);
        legacy.putInt("NextThemeIndex", 2);

        final WanderingTraderScheduleData migrated = WanderingTraderScheduleData.load(legacy);

        assertEquals(WanderingTraderTheme.POWER, migrated.nextTheme());
        assertEquals(CurrencyIdentity.POWER, migrated.nextCurrencyIdentity());
        assertEquals("power", migrated.save(new CompoundTag()).getString("NextCurrencyIdentity"));
    }
}
