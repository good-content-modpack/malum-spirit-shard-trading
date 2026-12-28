package com.goodcontent.spiritshardtrading.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class CoinRecipeFilterTest {
    @Test void identifiesPrimitiveAndStructuredCoinOutputsOnly() {
        assertTrue(CoinRecipeFilter.hasCoinOutput(JsonParser.parseString("{\"result\":\"createdeco:copper_coin\"}")));
        assertTrue(CoinRecipeFilter.hasCoinOutput(JsonParser.parseString("{\"results\":[{\"item\":\"createdeco:gold_coinstack\"}]}")));
        assertFalse(CoinRecipeFilter.hasCoinOutput(JsonParser.parseString("{\"output\":{\"item\":\"malum:arcane_spirit\"}}")));
        assertFalse(CoinRecipeFilter.hasCoinOutput(JsonParser.parseString(
                "{\"ingredient\":{\"item\":\"createdeco:copper_coin\"},\"result\":{\"item\":\"minecraft:stick\"}}")));
    }

    @Test void rewritesMalumRecipeInputsAndOutputsButKeepsExoticSpirits() {
        var recipe = JsonParser.parseString("{\"secondaryInput\":{\"item\":\"malum:arcane_spirit\"},"
                + "\"output\":{\"item\":\"malum:infernal_spirit\"},"
                + "\"spirits\":[\"malum:eldritch_spirit\"]}");
        var result = CoinRecipeFilter.filter(Map.of(new ResourceLocation("malum", "runeworking/test"), recipe))
                .get(new ResourceLocation("malum", "runeworking/test")).getAsJsonObject();
        assertTrue(result.getAsJsonObject("secondaryInput").get("item").getAsString()
                .equals("spirit_shard_trading:power_spirit"));
        assertTrue(result.getAsJsonObject("output").get("item").getAsString()
                .equals("spirit_shard_trading:power_spirit"));
        assertTrue(result.toString().contains("malum:eldritch_spirit"));
    }

    @Test void obsoleteRefinementAdaptersCannotTurnIntoSelfToSelfCostRecipes() {
        var id = new ResourceLocation("spirit_shard_trading", "spirit_refinement/work");
        var recipe = JsonParser.parseString("{\"input\":{\"item\":\"spirit_shard_trading:work_spirit\"},"
                + "\"output\":{\"item\":\"malum:arcane_spirit\"}}");
        assertFalse(CoinRecipeFilter.filter(Map.of(id, recipe)).containsKey(id));
    }

    @Test void nativeArrayMergedCostsAndRuneRawItemCountsAreBothPreserved() {
        var id = new ResourceLocation("malum", "spirit_infusion/merged_test");
        var parsed = JsonParser.parseString("{\"type\":\"malum:spirit_infusion\",\"output\":{\"item\":\"minecraft:stick\"},"
                + "\"secondaryInput\":{\"item\":\"malum:earthen_spirit\",\"count\":32},"
                + "\"spirits\":[{\"type\":\"arcane\",\"count\":2},{\"type\":\"infernal\",\"count\":3},"
                + "{\"type\":\"earthen\",\"count\":4},{\"type\":\"aqueous\",\"count\":5},"
                + "{\"type\":\"eldritch\",\"count\":6}]}");
        var merged = CoinRecipeFilter.filter(Map.of(id, parsed)).get(id).getAsJsonObject();
        assertTrue(merged.getAsJsonObject("secondaryInput").get("item").getAsString()
                .equals("spirit_shard_trading:endurance_spirit"));
        assertTrue(merged.getAsJsonObject("secondaryInput").get("count").getAsInt() == 32);
        var rows = merged.getAsJsonArray("spirits");
        assertTrue(rows.size() == 3);
        assertTrue(rows.get(0).getAsJsonObject().get("type").getAsString().equals("infernal"));
        assertTrue(rows.get(0).getAsJsonObject().get("count").getAsInt() == 5);
        assertTrue(rows.get(1).getAsJsonObject().get("type").getAsString().equals("aqueous"));
        assertTrue(rows.get(1).getAsJsonObject().get("count").getAsInt() == 9);
        assertTrue(rows.get(2).getAsJsonObject().get("type").getAsString().equals("eldritch"));
        assertTrue(rows.get(2).getAsJsonObject().get("count").getAsInt() == 6);
        assertTrue(merged.getAsJsonObject("output").get("item").getAsString().equals("minecraft:stick"));
    }

    @Test void postScriptFinalJsonIncludesNewNonMalumIngredientsAndStillMergesNativeCostsOnce() {
        var scriptedCauldron = JsonParser.parseString("{\"type\":\"hexerei:mixing_cauldron\","
                + "\"ingredients\":[{\"item\":\"malum:sacred_spirit\"},{\"item\":\"malum:wicked_spirit\"}],"
                + "\"output\":{\"item\":\"minecraft:stick\",\"count\":2}}")
                .getAsJsonObject();
        var added = CoinRecipeFilter.canonicalizeSerialized(scriptedCauldron);
        assertEquals("spirit_shard_trading:renewal_spirit", added.getAsJsonArray("ingredients")
                .get(0).getAsJsonObject().get("item").getAsString());
        assertEquals("spirit_shard_trading:control_spirit", added.getAsJsonArray("ingredients")
                .get(1).getAsJsonObject().get("item").getAsString());
        assertEquals(scriptedCauldron.get("output"), added.get("output"));
        assertEquals(added, CoinRecipeFilter.canonicalizeSerialized(added));

        var afterScript = JsonParser.parseString("{\"type\":\"malum:spirit_focusing\",\"time\":100,"
                + "\"durabilityCost\":4,\"input\":{\"item\":\"minecraft:stone\"},"
                + "\"output\":{\"item\":\"minecraft:diamond\",\"count\":3},"
                + "\"spirits\":[{\"type\":\"arcane\",\"count\":2},"
                + "{\"type\":\"infernal\",\"count\":3}]}").getAsJsonObject();
        var finalRecipe = CoinRecipeFilter.canonicalizeSerialized(afterScript);
        assertEquals(1, finalRecipe.getAsJsonArray("spirits").size());
        assertEquals("infernal", finalRecipe.getAsJsonArray("spirits").get(0)
                .getAsJsonObject().get("type").getAsString());
        assertEquals(5, finalRecipe.getAsJsonArray("spirits").get(0)
                .getAsJsonObject().get("count").getAsInt());
        assertEquals(afterScript.get("time"), finalRecipe.get("time"));
        assertEquals(afterScript.get("durabilityCost"), finalRecipe.get("durabilityCost"));
        assertEquals(afterScript.get("output"), finalRecipe.get("output"));
        assertEquals(finalRecipe, CoinRecipeFilter.canonicalizeSerialized(finalRecipe));
    }

    @Test void nativeFinalKubeHookAndIncomingPostHookArePresentWithoutMakingTheScriptAnInputProvider() throws Exception {
        String finalSource = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/com/goodcontent/spiritshardtrading/mixin/KubeRecipeFinalMixin.java"));
        String incomingSource = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/com/goodcontent/spiritshardtrading/mixin/KubeRecipesEventMixin.java"));
        String config = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/resources/spirit_shard_trading.mixins.json"));
        assertTrue(finalSource.contains("method = \"createRecipe\"")
                && finalSource.contains("target = \"Ldev/latvian/mods/kubejs/recipe/RecipeJS;getOrCreateId()")
                && finalSource.contains("ordinal = 0, shift = At.Shift.AFTER")
                && finalSource.contains("ordinal = 1, shift = At.Shift.AFTER")
                && finalSource.contains("CoinRecipeFilter.filterRecipe(id, json)")
                && finalSource.contains("callback.setReturnValue(null)")
                && finalSource.indexOf("betterContentEconomy$admitEffectiveRecipe(callback)")
                < finalSource.lastIndexOf("betterContentEconomy$admitEffectiveRecipe(callback)"),
                "Native final hook must preserve Kube generated IDs then normalize both serializer branches");
        assertTrue(incomingSource.contains("method = \"post\"")
                && incomingSource.contains("argsOnly = true")
                && incomingSource.contains("CoinRecipeFilter.filter(recipes)"));
        assertTrue(config.contains("\"KubeRecipeFinalMixin\"")
                && config.contains("\"KubeRecipesEventMixin\""));
    }

    @Test void malformedCountsAreIsolatedWithoutTruncationOrCheapFallbacks() {
        var badId = new ResourceLocation("example", "invalid_spirits");
        var overflowId = new ResourceLocation("example", "overflow");
        var goodId = new ResourceLocation("example", "good");
        String prefix = "{\"type\":\"malum:spirit_infusion\",\"spirits\":";
        var good = JsonParser.parseString(prefix + "[{\"type\":\"infernal\"}]}");
        for (String bad : java.util.List.of("{\"type\":null}", "{\"type\":{}}", "{\"type\":\"infernal\",\"count\":1.5}",
                "{\"type\":\"infernal\",\"count\":\"2\"}", "{\"type\":\"infernal\",\"count\":0}")) {
            var overflow = JsonParser.parseString(prefix
                    + "[{\"type\":\"arcane\",\"count\":2147483647},{\"type\":\"infernal\"}]}");
            var result = CoinRecipeFilter.filter(Map.of(goodId, good, badId, JsonParser.parseString(prefix + "[" + bad + "]}"),
                    overflowId, overflow));
            assertEquals(java.util.Set.of(goodId), result.keySet());
            assertEquals(1, result.get(goodId).getAsJsonObject().getAsJsonArray("spirits").get(0).getAsJsonObject().get("count").getAsInt());
        }
    }

    @Test void conditionalRetirementPreservesSelectionOrderAndUnrelatedBranches() {
        var id = new ResourceLocation("example", "conditional");
        var original = JsonParser.parseString("""
                {"type":"forge:conditional","recipes":[
                  {"conditions":[{"type":"forge:false"}],"recipe":{"type":"malum:spirit_infusion","spirits":[{"type":null}]}},
                  {"conditions":[],"recipe":{"type":"minecraft:smelting","result":"createdeco:gold_coinstack"}},
                  {"conditions":[],"recipe":{"type":"minecraft:smelting","result":"minecraft:gold_ingot"}}
                ]}
                """);
        var normalized = CoinRecipeFilter.filterRecipe(id, original).getAsJsonObject().getAsJsonArray("recipes");
        var old = original.getAsJsonObject().getAsJsonArray("recipes");
        assertEquals(3, normalized.size());
        for (int i = 0; i < 2; i++) {
            var branch = normalized.get(i).getAsJsonObject();
            assertEquals(old.get(i).getAsJsonObject().get("conditions"), branch.get("conditions"));
            var disabled = branch.getAsJsonObject("recipe");
            assertEquals("forge:conditional", disabled.get("type").getAsString());
            assertTrue(disabled.getAsJsonArray("recipes").isEmpty());
        }
        assertEquals(old.get(2), normalized.get(2));
        var retired = new ResourceLocation("malum", "crude_scythe");
        assertFalse(CoinRecipeFilter.filter(Map.of(retired, old.get(2).getAsJsonObject().get("recipe"))).containsKey(retired));
    }

    @Test void exactItemIdentityDoesNotRewriteTagsConditionsOrPlainData() {
        var original = JsonParser.parseString("""
                {"type":"example:mixer","inputs":[{"item":"malum:arcane_spirit","nbt":{"item":"malum:arcane_spirit"}},
                {"tag":"malum:arcane_spirit"}],"conditions":[{"type":"example:condition","item":"malum:arcane_spirit"}],
                "label":"malum:arcane_spirit","output":{"id":"malum:arcane_spirit"}}
                """).getAsJsonObject();
        var result = CoinRecipeFilter.canonicalizeSerialized(original);
        var inputs = result.getAsJsonArray("inputs");
        assertEquals("spirit_shard_trading:power_spirit", inputs.get(0).getAsJsonObject().get("item").getAsString());
        assertEquals("spirit_shard_trading:power_spirit", result.getAsJsonObject("output").get("id").getAsString());
        assertEquals(original.getAsJsonArray("inputs").get(0).getAsJsonObject().get("nbt"), inputs.get(0).getAsJsonObject().get("nbt"));
        assertEquals(original.getAsJsonArray("inputs").get(1), inputs.get(1));
        assertEquals(original.get("conditions"), result.get("conditions"));
        assertEquals(original.get("label"), result.get("label"));
    }

    @Test void nestedNativeRecipeRequirementsMergeWithoutTouchingOtherSerializersOrChangingOutput() {
        var id = new ResourceLocation("malum", "conditional_grouping");
        var original = JsonParser.parseString("{\"type\":\"forge:conditional\",\"recipes\":["
                + "{\"conditions\":[],\"recipe\":{\"type\":\"malum:spirit_infusion\","
                + "\"input\":{\"item\":\"minecraft:iron_ingot\"},\"spirits\":["
                + "{\"type\":\"arcane\",\"count\":4},{\"type\":\"infernal\",\"count\":6}],"
                + "\"output\":{\"item\":\"minecraft:diamond\",\"count\":3}}},"
                + "{\"conditions\":[],\"recipe\":{\"type\":\"example:other\",\"spirits\":["
                + "{\"type\":\"arcane\",\"count\":4},{\"type\":\"infernal\",\"count\":6}],"
                + "\"output\":{\"item\":\"minecraft:gold_ingot\"}}}]}");
        var once = CoinRecipeFilter.filter(Map.of(id, original));
        var twice = CoinRecipeFilter.filter(once);
        assertEquals(once, twice, "Reapplying the pre-deserialization filter must be idempotent");
        var recipes = once.get(id).getAsJsonObject().getAsJsonArray("recipes");
        var nativeRecipe = recipes.get(0).getAsJsonObject().getAsJsonObject("recipe");
        assertEquals(1, nativeRecipe.getAsJsonArray("spirits").size());
        assertEquals("infernal", nativeRecipe.getAsJsonArray("spirits").get(0).getAsJsonObject().get("type").getAsString());
        assertEquals(10, nativeRecipe.getAsJsonArray("spirits").get(0).getAsJsonObject().get("count").getAsInt());
        assertEquals(original.getAsJsonObject().getAsJsonArray("recipes").get(0).getAsJsonObject()
                .getAsJsonObject("recipe").getAsJsonObject("output"), nativeRecipe.getAsJsonObject("output"));
        assertEquals(original.getAsJsonObject().getAsJsonArray("recipes").get(0).getAsJsonObject()
                .getAsJsonObject("recipe").getAsJsonObject("input"), nativeRecipe.getAsJsonObject("input"));
        assertEquals(original.getAsJsonObject().getAsJsonArray("recipes").get(1).getAsJsonObject()
                .getAsJsonObject("recipe").getAsJsonArray("spirits"), recipes.get(1).getAsJsonObject()
                .getAsJsonObject("recipe").getAsJsonArray("spirits"));
    }
}
