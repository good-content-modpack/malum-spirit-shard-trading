package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.config.WanderingPool;
import com.goodcontent.spiritshardtrading.config.WanderingPool.Bucket;
import com.goodcontent.spiritshardtrading.config.WanderingPool.Row;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;

/** UUID-stable bucket sampling with companion offers, independent of customers and advertising. */
public final class WanderingOfferSelector {
    private WanderingOfferSelector() {}

    static List<String> companions(String item) {
        return switch (item) {
            case "create:millstone" -> List.of("create:hand_crank", "create:cogwheel");
            case "create:mechanical_pump" -> List.of("create:fluid_pipe");
            case "create:copper_backtank" -> List.of("create:copper_diving_helmet");
            case "sophisticatedstorage:stack_upgrade_tier_1" -> List.of("sophisticatedstorage:barrel");
            case "exposure:camera" -> List.of("exposure:black_and_white_film");
            case "create:display_link" -> List.of("create:display_board");
            case "farmersdelight:rich_soil" -> List.of("minecraft:bone_meal");
            default -> List.of();
        };
    }

    public static List<Row> select(final List<Row> pool, final UUID traderId,
                                    final Predicate<Row> available) {
        if (pool.isEmpty()) return List.of();
        String theme = pool.get(0).spirit();
        if (pool.stream().anyMatch(row -> !theme.equals(row.spirit()))
                || pool.stream().map(Row::id).distinct().count() != pool.size()
                || pool.stream().map(row -> row.result().id()).distinct().count() != pool.size()) {
            throw new IllegalArgumentException("Selection requires one identity with distinct rows and outputs");
        }
        Random random = new Random(traderId.getMostSignificantBits()
                ^ Long.rotateLeft(traderId.getLeastSignificantBits(), 23)
                ^ ((long) theme.hashCode() << 32) ^ 0x5350495249540001L);
        List<Row> registered = pool.stream().filter(available)
                .sorted(Comparator.comparing(Row::id)).toList();
        List<Row> result = new ArrayList<>();
        HashSet<String> chosen = new HashSet<>();
        for (Bucket bucket : List.of(Bucket.STAPLE, Bucket.SUPPLY, Bucket.EQUIPMENT, Bucket.STANDOUT)) {
            List<Row> candidates = new ArrayList<>(registered.stream()
                    .filter(row -> row.bucket() == bucket).toList());
            // A merged market has two prior staple templates. Sample all eight
            // available goods; a one-source market keeps its original fixed four.
            if (bucket != Bucket.STAPLE || candidates.size() > bucket.picks()) Collections.shuffle(candidates, random);
            for (Row row : candidates.stream().limit(bucket.picks()).toList()) {
                result.add(row);
                chosen.add(row.id());
            }
        }
        // Commerce also supports smaller optional-mod profiles. Fill a missing category from
        // other registered goods, never mint a replacement item or include an absent/air output.
        if (result.size() < WanderingPool.GOODS_PER_VISIT) {
            List<Row> spare = new ArrayList<>(registered.stream()
                    .filter(row -> row.bucket() != Bucket.CAMPFIRE && !chosen.contains(row.id())).toList());
            Collections.shuffle(spare, random);
            result.addAll(spare.stream().limit(WanderingPool.GOODS_PER_VISIT - result.size()).toList());
        }
        // Complete sets with separately priced, independently limited offers. Never invent an
        // unavailable output or displace another kit, staple, or the matching fire.
        for (Row anchor : List.copyOf(result)) {
            for (String id : companions(anchor.result().id())) {
                Row companion = registered.stream().filter(row -> row.result().id().equals(id)).findFirst().orElse(null);
                if (companion == null || result.contains(companion)) continue;
                for (int i = result.size() - 1; i >= 0; --i) {
                    Row candidate = result.get(i);
                    if (candidate.bucket() != companion.bucket() || !companions(candidate.result().id()).isEmpty()) continue;
                    if (result.stream().anyMatch(row -> companions(row.result().id()).contains(candidate.result().id()))) continue;
                    result.set(i, companion);
                    break;
                }
            }
        }
        registered.stream().filter(row -> row.bucket() == Bucket.CAMPFIRE).findFirst().ifPresent(result::add);
        return List.copyOf(result);
    }
}
