package com.goodcontent.spiritshardtrading;

import java.util.Set;

/** Exact TECH-01 exclusions from the pack's removed_items.js; not a namespace ban. */
final class MeteorTradePolicy {
    private static final Set<String> PROTECTED = Set.of(
            "ae2:sky_stone_block", "ae2:certus_quartz_crystal", "ae2:charged_certus_quartz_crystal",
            "ae2:quartz_glass", "ae2:logic_processor", "ae2:engineering_processor",
            "ae2:controller", "ae2:cell_workbench", "ae2:energy_acceptor");

    private MeteorTradePolicy() {}

    static boolean allows(String id) {
        return !PROTECTED.contains(id);
    }
}
