package com.goodcontent.spiritshardtrading.recipe;

import com.goodcontent.spiritshardtrading.config.EconomyPolicy;
import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** Removes retired coin and superseded Malum equipment recipes at the reload boundary. */
public final class CoinRecipeFilter {
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private static final java.util.Set<ResourceLocation> RETIRED_RECIPES = java.util.Set.of(
            id("malum:crude_scythe"), id("malum:soul_stained_steel_axe"),
            id("malum:soul_stained_steel_hoe"), id("malum:soul_stained_steel_pickaxe"),
            id("malum:soul_stained_steel_shovel"), id("malum:soul_stained_steel_sword"),
            id("malum:malum/soul_stained_steel_knife"), id("malum:spirit_infusion/soul_stained_steel_scythe"),
            id("malum:spirit_infusion/mnemonic_hex_staff"), id("malum:spirit_infusion/staff_of_the_auric_flame"));

    private CoinRecipeFilter() {}

    public static Map<ResourceLocation, JsonElement> filter(Map<ResourceLocation, JsonElement> recipes) {
        Map<ResourceLocation, JsonElement> filtered = new LinkedHashMap<>();
        recipes.forEach((id, json) -> {
            JsonElement replacement = filterRecipe(id, json);
            if (replacement != null) filtered.put(id, replacement);
        });
        return filtered;
    }

    /** Idempotent final-JSON boundary shared by vanilla reload and KubeJS post-script
     * serialization. KubeJS may add ordinary Malum items to any recipe serializer.
     */
    public static JsonElement canonicalizeSerialized(JsonElement json) {
        return canonicalizeRecipe(replaceOrdinarySpirits(json), "scripted recipe");
    }

    public static JsonObject canonicalizeSerialized(JsonObject json) {
        return canonicalizeSerialized((JsonElement) json).getAsJsonObject();
    }

    /** Same admission policy for the incoming map and for final scripted additions/edits. */
    public static JsonElement filterRecipe(ResourceLocation id, JsonElement json) {
        if (id == null || RETIRED_RECIPES.contains(id)) return null;
        // Old economy->native adapters would turn into self-to-self recipes after conversion.
        if ("spirit_shard_trading".equals(id.getNamespace()) && id.getPath().startsWith("spirit_refinement/")) return null;
        try {
            JsonElement replacement = canonicalizeRecipe(replaceOrdinarySpirits(json), id.toString());
            return hasCoinOutput(replacement) ? null : replacement;
        } catch (InvalidSpiritRecipe invalid) {
            LOGGER.warn("Skipping recipe {}: {}", id, invalid.getMessage());
            return null;
        }
    }

    static boolean hasCoinOutput(JsonElement recipe) {
        if (recipe == null || !recipe.isJsonObject()) return false;
        JsonObject root = recipe.getAsJsonObject();
        return matchesOutput(root.get("result")) || matchesOutput(root.get("output")) || matchesOutput(root.get("results"));
    }

    private static boolean matchesOutput(JsonElement element) {
        if (element == null || element.isJsonNull()) return false;
        if (element.isJsonPrimitive()) {
            ResourceLocation id = ResourceLocation.tryParse(element.getAsString());
            return id != null && EconomyPolicy.isRetired(id);
        }
        if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) if (matchesOutput(child)) return true;
            return false;
        }
        JsonObject object = element.getAsJsonObject();
        for (String key : List.of("item", "id", "result", "output")) {
            if (matchesOutput(object.get(key))) return true;
        }
        return false;
    }

    private static ResourceLocation id(String value) { return new ResourceLocation(value); }

    private static JsonElement canonicalizeRecipe(JsonElement element, String label) {
        if (element == null || !element.isJsonObject()) return element;
        JsonObject object = element.getAsJsonObject();
        if ("forge:conditional".equals(recipeType(object)) && object.get("recipes") instanceof JsonArray alternatives) {
            for (int index = 0; index < alternatives.size(); index++) {
                if (!(alternatives.get(index) instanceof JsonObject branch)
                        || !(branch.get("recipe") instanceof JsonObject inner)) continue;
                String branchLabel = label + " branch " + index;
                try {
                    JsonElement normalized = canonicalizeRecipe(inner, branchLabel);
                    if (hasCoinOutput(normalized)) branch.add("recipe", noRecipe());
                } catch (InvalidSpiritRecipe invalid) {
                    LOGGER.warn("Skipping recipe {} when selected: {}", branchLabel, invalid.getMessage());
                    branch.add("recipe", noRecipe());
                }
            }
        } else if ("recipestages:stage".equals(recipeType(object)) && object.get("recipe") instanceof JsonObject inner) {
            canonicalizeRecipe(inner, label + " staged recipe");
            if (hasCoinOutput(inner)) object.add("recipe", noRecipe());
        } else if (isNativeSpiritRecipe(object) && object.has("spirits")) {
            if (!(object.get("spirits") instanceof JsonArray inputs)) throw new InvalidSpiritRecipe("spirits must be an array");
            mergeSpiritRequirements(object, inputs);
        }
        return object;
    }

    // Pinned Forge returns the first matching branch's deserialized result. An inner
    // conditional with no alternatives returns null without falling through outer branches.
    private static JsonObject noRecipe() {
        var disabled = new JsonObject();
        disabled.addProperty("type", "forge:conditional");
        disabled.add("recipes", new JsonArray());
        return disabled;
    }

    /** Merge convergent native Malum requirements only (not other mods' spirits fields). */
    private static void mergeSpiritRequirements(JsonObject object, JsonArray inputs) {
        Map<String, JsonObject> totals = new LinkedHashMap<>();
        JsonArray result = new JsonArray();
        for (JsonElement input : inputs) {
            if (!(input instanceof JsonObject spirit)) throw new InvalidSpiritRecipe("spirit entry must be an object");
            String nativeName = recipeType(spirit);
            if (nativeName.isBlank()) throw new InvalidSpiritRecipe("spirit type must be a nonempty string");
            // Omitted means one; do not coerce decimal, boolean or string counts.
            int count = spirit.has("count") ? positiveCount(spirit.get("count")) : 1;
            String grouped = switch (nativeName) {
                case "infernal", "arcane" -> "infernal";
                case "aerial" -> "aerial";
                case "aqueous", "earthen" -> "aqueous";
                case "sacred" -> "sacred";
                case "wicked" -> "wicked";
                default -> nativeName; // Eldritch/Umbral retain specialist identity.
            };
            JsonObject earlier = totals.get(grouped);
            if (earlier == null) {
                JsonObject canonical = spirit.deepCopy();
                canonical.addProperty("type", grouped);
                canonical.addProperty("count", count);
                totals.put(grouped, canonical);
                result.add(canonical);
            } else {
                long merged = (long) earlier.get("count").getAsInt() + count;
                if (merged > Integer.MAX_VALUE) throw new InvalidSpiritRecipe("merged spirit count exceeds integer range");
                earlier.addProperty("count", (int) merged);
            }
        }
        object.add("spirits", result);
    }

    private static int positiveCount(JsonElement value) {
        String message = "spirit count must be a positive integer";
        if (!(value instanceof com.google.gson.JsonPrimitive number) || !number.isNumber()) throw new InvalidSpiritRecipe(message);
        try {
            int count = number.getAsBigDecimal().intValueExact();
            if (count > 0) return count;
        } catch (ArithmeticException | NumberFormatException ignored) { }
        throw new InvalidSpiritRecipe(message);
    }

    private static final class InvalidSpiritRecipe extends IllegalArgumentException {
        InvalidSpiritRecipe(String message) { super(message); }
    }

    private static String recipeType(JsonObject object) {
        return object.get("type") instanceof com.google.gson.JsonPrimitive type && type.isString() ? type.getAsString() : "";
    }

    private static boolean isNativeSpiritRecipe(JsonObject object) {
        return switch (recipeType(object)) {
            case "malum:spirit_infusion", "malum:spirit_repair", "malum:spirit_focusing" -> true;
            default -> false;
        };
    }

    private static final java.util.Set<String> STACK_FIELDS = java.util.Set.of(
            "item", "ingredient", "ingredients", "input", "inputs", "secondaryInput", "extra_items",
            "result", "results", "output", "outputs", "addition", "base", "template");
    private static final java.util.Set<String> LITERAL_FIELDS = java.util.Set.of(
            "tag", "tags", "conditions", "forge:conditions", "nbt", "components", "type");

    /** Converts only item-bearing slots, leaving tags, conditions and arbitrary data intact. */
    static JsonElement replaceOrdinarySpirits(JsonElement element) {
        return replaceOrdinarySpirits(element, false, false);
    }

    private static JsonElement replaceOrdinarySpirits(JsonElement element, boolean stackPosition, boolean keyEntries) {
        if (element == null || element.isJsonNull()) return element;
        if (element.isJsonPrimitive()) {
            if (stackPosition && element.getAsJsonPrimitive().isString()) {
                ResourceLocation id = ResourceLocation.tryParse(element.getAsString());
                CurrencyIdentity identity = CurrencyIdentity.fromLegacyNativeSpirit(id);
                if (identity != null) return new com.google.gson.JsonPrimitive(identity.itemId().toString());
            }
            return element.deepCopy();
        }
        if (element.isJsonArray()) {
            JsonArray result = new JsonArray();
            element.getAsJsonArray().forEach(child -> result.add(replaceOrdinarySpirits(child, stackPosition, false)));
            return result;
        }
        JsonObject result = new JsonObject();
        element.getAsJsonObject().entrySet().forEach(entry -> {
            String field = entry.getKey();
            JsonElement value = entry.getValue();
            result.add(field, LITERAL_FIELDS.contains(field) ? value.deepCopy() : replaceOrdinarySpirits(value,
                    keyEntries || STACK_FIELDS.contains(field) || (stackPosition && "id".equals(field)), "key".equals(field)));
        });
        return result;
    }
}
