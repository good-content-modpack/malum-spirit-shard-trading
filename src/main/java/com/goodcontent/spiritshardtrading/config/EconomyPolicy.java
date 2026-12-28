package com.goodcontent.spiritshardtrading.config;

import com.goodcontent.spiritshardtrading.spirit.SpiritKind;
import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;

/** Legacy/acquisition/Doctor authority and facade onto the separately authored active wandering pool. */
public final class EconomyPolicy {
    public static final String SCHEMA = "bc.economy_policy.v5";
    private static final Document DOCUMENT = load();
    private static final Set<ResourceLocation> RETIRED = DOCUMENT.retiredItems().stream()
            .map(ResourceLocation::new).collect(Collectors.toUnmodifiableSet());
    private static final Map<SpiritKind, List<VillagerRow>> VILLAGERS = groupVillagers();
    private static final Map<SpiritKind, List<WanderingRow>> WANDERERS = groupWanderers();

    private EconomyPolicy() {}

    public static Acquisition acquisition() { return DOCUMENT.acquisition(); }
    public static Set<ResourceLocation> retiredItems() { return RETIRED; }
    public static boolean isRetired(final ResourceLocation id) { return RETIRED.contains(id); }
    public static List<VillagerRow> villagerRows(final SpiritKind spirit) { return VILLAGERS.get(spirit); }
    public static List<WanderingRow> wanderingRows(final SpiritKind spirit) { return WANDERERS.get(spirit); }
    public static List<PlagueDoctorRow> plagueDoctorRows() { return java.util.stream.Stream.concat(DOCUMENT.plagueDoctorRows().stream(), tempoDoctorRows().stream()).toList(); }
    public static int villagerRowCount() { return 280; }
    public static int wanderingRowCount() { return WANDERERS.values().stream().mapToInt(List::size).sum(); }
    public static int plagueDoctorRowCount() { return 48; }

    private static Document load() {
        var stream = EconomyPolicy.class.getResourceAsStream(
                "/data/spirit_shard_trading/spiritcommerce/spirit_economy_policy.json");
        try (var reader = new InputStreamReader(Objects.requireNonNull(stream), StandardCharsets.UTF_8)) {
            Document document = new Gson().fromJson(reader, Document.class);
            validate(document);
            return document;
        } catch (Exception exception) {
            throw new IllegalStateException("Could not load Good Content spirit economy policy", exception);
        }
    }

    private static void validate(final Document document) {
        if (document == null || !SCHEMA.equals(document.schema())) throw new IllegalArgumentException("Unsupported economy policy schema");
        if (document.legacyCurrencyMapping() == null || document.legacyCurrencyMapping().size() != 7) {
            throw new IllegalArgumentException("Economy policy must map the seven legacy native spirits once");
        }
        for (var entry : document.legacyCurrencyMapping().entrySet()) {
            CurrencyIdentity identity = CurrencyIdentity.fromLegacyNativeSpirit(new ResourceLocation(entry.getKey()));
            if (identity == null || !identity.id().equals(entry.getValue()))
                throw new IllegalArgumentException("Incorrect native spirit mapping for " + entry.getKey());
        }
        if (document.acquisition() == null || !document.acquisition().creditedPlayerKillsOnly()
                || !document.acquisition().excludeSpawnerOrigin() || !document.acquisition().excludeEconomyActors()) {
            throw new IllegalArgumentException("Economy acquisition must be player-kill-only with the defined exclusions");
        }
        if (document.retiredItems() == null || document.retiredItems().size() != 24
                || new HashSet<>(document.retiredItems()).size() != 24) {
            throw new IllegalArgumentException("Economy policy must list exactly 24 unique retired items");
        }
        if (document.villagerRows() == null || document.villagerRows().size() != 245) {
            throw new IllegalArgumentException("Economy policy must contain exactly 245 villager rows");
        }
        if (document.wanderingRows() == null || document.wanderingRows().size() != 91) {
            throw new IllegalArgumentException("Economy policy must contain exactly 91 wandering goods");
        }
        if (document.plagueDoctorRows() == null || document.plagueDoctorRows().size() != 42) {
            throw new IllegalArgumentException("Economy policy must contain exactly 42 plague doctor oddities");
        }
        // Validate the unchanged seven-source stock templates separately from five
        // live payment identities; no row, result, price or stock amount is rewritten.
        for (String source : List.of("sacred", "wicked", "arcane", "aerial", "aqueous", "earthen", "infernal")) {
            List<VillagerRow> villagers = document.villagerRows().stream().filter(row -> row.spirit().equals(source)).toList();
            if (villagers.size() != 35) throw new IllegalArgumentException(source + " must have 35 villager rows");
            for (int level = 1; level <= 5; level++) {
                final int currentLevel = level;
                if (villagers.stream().filter(row -> row.level() == currentLevel).count() != 7)
                    throw new IllegalArgumentException(source + " must have seven offers at level " + level);
            }
            if (document.wanderingRows().stream().filter(row -> row.spirit().equals(source)).count() != 13)
                throw new IllegalArgumentException(source + " must have 13 wandering goods");
            if (document.plagueDoctorRows().stream().filter(row -> row.spirit().equals(source)).count() != 6)
                throw new IllegalArgumentException(source + " must have six plague doctor oddities");
        }
        document.villagerRows().forEach(EconomyPolicy::validateRow);
        document.wanderingRows().forEach(EconomyPolicy::validateRow);
        document.plagueDoctorRows().forEach(EconomyPolicy::validatePlagueDoctorRow);
    }

    private static void validateRow(final TradeRow row) {
        if (row.kind() == null || row.cost() < 1 || row.cost() > 8 || row.result() == null
                || row.result().id() == null || row.result().id().isBlank() || row.result().count() < 1
                || row.maxUses() < 1 || row.xp() < 0) throw new IllegalArgumentException("Invalid spirit trade row");
        new ResourceLocation(row.result().id());
    }

    private static void validatePlagueDoctorRow(final PlagueDoctorRow row) {
        validateRow(row);
        if (row.result().count() != 1 || row.maxUses() != plagueDoctorMaxUses(row.cost())
                || row.xp() != row.cost() * 2) {
            throw new IllegalArgumentException("Invalid plague doctor stock policy for " + row.result().id());
        }
    }

    public static int plagueDoctorMaxUses(final int cost) {
        if (cost <= 2) return 6;
        if (cost <= 4) return 3;
        if (cost <= 6) return 2;
        return 1;
    }

    private static Map<SpiritKind, List<VillagerRow>> groupVillagers() {
        Map<SpiritKind, List<VillagerRow>> rows = new EnumMap<>(SpiritKind.class);
        for (SpiritKind kind : SpiritKind.values()) {
            var combined = new java.util.ArrayList<>(DOCUMENT.villagerRows().stream()
                    .filter(row -> row.kind() == kind).toList());
            if (kind == SpiritKind.MOTION) combined.addAll(tempoVillagerRows());
            rows.put(kind, List.copyOf(combined));
        }
        return Map.copyOf(rows);
    }

    private static Map<SpiritKind, List<WanderingRow>> groupWanderers() {
        Map<SpiritKind, List<WanderingRow>> rows = new EnumMap<>(SpiritKind.class);
        for (SpiritKind kind : SpiritKind.values()) {
            rows.put(kind, WanderingPool.rows(kind).stream().map(WanderingPool.Row::trade).toList());
        }
        return Map.copyOf(rows);
    }

    private static List<VillagerRow> tempoVillagerRows() {
        // Economy/tier metadata follows the template, but quantities belong to the actual goods.
        List<StackSpec> results = List.of(
                vanillaStack("clock", 1), vanillaStack("compass", 8), vanillaStack("repeater", 1),
                vanillaStack("comparator", 8), vanillaStack("redstone", 3), vanillaStack("redstone_torch", 2),
                vanillaStack("daylight_detector", 1), vanillaStack("observer", 8), vanillaStack("piston", 2),
                vanillaStack("sticky_piston", 1), vanillaStack("slime_ball", 8), vanillaStack("honey_bottle", 2),
                vanillaStack("sugar", 1), vanillaStack("rabbit_foot", 8), vanillaStack("feather", 2),
                vanillaStack("ender_pearl", 1), vanillaStack("chorus_fruit", 1), vanillaStack("firework_rocket", 1),
                vanillaStack("oak_boat", 1), vanillaStack("minecart", 1), vanillaStack("rail", 12),
                vanillaStack("powered_rail", 4), vanillaStack("detector_rail", 4), vanillaStack("activator_rail", 2),
                vanillaStack("tripwire_hook", 8), vanillaStack("lead", 2), vanillaStack("saddle", 1),
                vanillaStack("carrot_on_a_stick", 1), vanillaStack("warped_fungus_on_a_stick", 1), vanillaStack("map", 4),
                vanillaStack("recovery_compass", 1), vanillaStack("spyglass", 1), vanillaStack("lightning_rod", 2),
                vanillaStack("amethyst_shard", 16), vanillaStack("echo_shard", 32));
        List<VillagerRow> template = DOCUMENT.villagerRows().stream().filter(row -> row.spirit().equals("arcane")).toList();
        if (template.size() != results.size()) throw new IllegalStateException("Motion villager goods/template size mismatch");
        return java.util.stream.IntStream.range(0, results.size()).mapToObj(index -> {
            VillagerRow row = template.get(index);
            return new VillagerRow("tempo", row.level(), row.cost(), results.get(index), row.maxUses(), row.xp());
        }).toList();
    }
    private static StackSpec vanillaStack(String path, int count) {
        return new StackSpec("minecraft:" + path, count);
    }

    private static List<WanderingRow> tempoWanderingRows() {
        String[] results = {"minecraft:clock", "minecraft:repeater", "minecraft:comparator", "minecraft:observer", "minecraft:slime_ball", "minecraft:ender_pearl", "minecraft:chorus_fruit", "minecraft:firework_rocket", "minecraft:rail", "minecraft:powered_rail", "minecraft:lead", "minecraft:saddle", "minecraft:spyglass"};
        java.util.concurrent.atomic.AtomicInteger index = new java.util.concurrent.atomic.AtomicInteger();
        return DOCUMENT.wanderingRows().stream().filter(row -> row.spirit().equals("arcane"))
                .map(row -> new WanderingRow("tempo", row.cost(),
                        new StackSpec(results[index.getAndIncrement()], row.result().count()), row.maxUses(), row.xp())).toList();
    }
    private static List<PlagueDoctorRow> tempoDoctorRows() {
        String[] results = {"minecraft:rabbit_foot", "minecraft:chorus_fruit", "minecraft:ender_pearl", "minecraft:echo_shard", "minecraft:recovery_compass", "minecraft:clock"};
        java.util.concurrent.atomic.AtomicInteger index = new java.util.concurrent.atomic.AtomicInteger();
        return DOCUMENT.plagueDoctorRows().stream().filter(row -> row.spirit().equals("arcane"))
                .map(row -> new PlagueDoctorRow("tempo", row.cost(),
                        new StackSpec(results[index.getAndIncrement()], 1), row.maxUses(), row.xp())).toList();
    }

    private interface TradeRow {
        String spirit();
        int cost();
        StackSpec result();
        int maxUses();
        int xp();
        default SpiritKind kind() { return SpiritKind.fromId(spirit()); }
    }

    public record Acquisition(boolean creditedPlayerKillsOnly,
                              boolean excludeSpawnerOrigin, boolean excludeEconomyActors) {}
    public record StackSpec(String id, int count) {}
    public record VillagerRow(String spirit, int level, int cost, StackSpec result, int maxUses, int xp)
            implements TradeRow {}
    public record WanderingRow(String spirit, int cost, StackSpec result, int maxUses, int xp)
            implements TradeRow {}
    public record PlagueDoctorRow(String spirit, int cost, StackSpec result, int maxUses, int xp)
            implements TradeRow {}
    private record Document(String schema, Map<String, String> legacyCurrencyMapping, Acquisition acquisition, List<String> retiredItems,
                            List<VillagerRow> villagerRows, List<WanderingRow> wanderingRows,
                            List<PlagueDoctorRow> plagueDoctorRows) {}
}
