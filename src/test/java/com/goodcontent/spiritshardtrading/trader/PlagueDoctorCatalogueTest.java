package com.goodcontent.spiritshardtrading.trader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.goodcontent.spiritshardtrading.config.EconomyPolicy;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

final class PlagueDoctorCatalogueTest {
    private static final UUID DOCTOR = UUID.fromString("f390b5bd-c3ab-4d1e-9be0-f1f1eb11f69e");

    @Test void dailySelectionIsStableUniqueAndRotates() {
        var first = PlagueDoctorCatalogue.selectRows(DOCTOR, 42L, ignored -> true);
        var repeated = PlagueDoctorCatalogue.selectRows(DOCTOR, 42L, ignored -> true);
        var nextDay = PlagueDoctorCatalogue.selectRows(DOCTOR, 43L, ignored -> true);
        assertEquals(first, repeated);
        assertEquals(8, first.size());
        assertEquals(8, first.stream().map(row -> row.result().id()).distinct().count());
        assertNotEquals(first, nextDay);
    }

    @Test void aDeniedFirstResultIsReplacedRatherThanLeavingAnUnbuyableDailySlot() {
        var original = PlagueDoctorCatalogue.selectRows(DOCTOR, 42L, ignored -> true);
        var filtered = PlagueDoctorCatalogue.selectRows(DOCTOR, 42L, ignored -> true, row -> !row.equals(original.get(0)));
        assertEquals(8, filtered.size());
        assertEquals(original.subList(1, 8), filtered.subList(0, 7));
        assertNotEquals(original.get(0), filtered.get(7));
        assertTrue(PlagueDoctorCatalogue.isAuthoredDailyOffer(0, filtered.size(), PlagueDoctorCatalogue.VERSION,
                42L, 42L, filtered, PlagueDoctorCatalogue.signature(original.get(1))));
    }

    @Test void unavailableOptionalItemsAreSkippedWithoutDuplicates() {
        Set<ResourceLocation> availableResults = EconomyPolicy.plagueDoctorRows().stream().limit(3)
                .map(row -> new ResourceLocation(row.result().id())).collect(Collectors.toSet());
        var selected = PlagueDoctorCatalogue.selectRows(DOCTOR, 7L,
                id -> "spirit_shard_trading".equals(id.getNamespace()) || availableResults.contains(id));
        assertEquals(3, selected.size());
        assertTrue(selected.stream().allMatch(row -> availableResults.contains(new ResourceLocation(row.result().id()))));
    }
}
