package com.goodcontent.spiritshardtrading.visualharness;

import java.util.Set;
import java.util.regex.Pattern;

final class VisualCaptureNames {
    private static final Pattern CAMP = Pattern.compile("[a-z0-9-]{1,60}");
    private static final Set<String> MARKET = Set.of("market-populated", "market-filtered", "market-empty",
            "market-no-matches", "market-narrow", "market-selected");

    private VisualCaptureNames() {}

    static boolean camp(String name) { return name != null && CAMP.matcher(name).matches(); }
    static boolean market(String name) { return name != null && MARKET.contains(name); }
}
