package com.goodcontent.spiritshardtrading.trader;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Only compiled into the visual harness; never part of the mod's ordinary admission path. */
public final class VisualCampFixture {
    private static final String TAG = "spirit_shard_trading_camp_visual";
    public static final String WORLD_PROPERTY = "spirit_shard_trading.visual.disposableWorld";
    private static final String ACKNOWLEDGMENT = "Disposable Spirit Shard Trading camp scene";

    private VisualCampFixture() {}

    public static boolean authorizedWorld(ServerLevel level) {
        if (!level.getServer().isDedicatedServer()) return false;
        String allowed = System.getProperty(WORLD_PROPERTY, "");
        if (allowed.isBlank()) return false;
        try {
            Path world = level.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            Path requested = Path.of(allowed);
            if (!requested.isAbsolute() || !world.equals(requested.normalize()) || !world.equals(world.toRealPath())) return false;
            Path receipt = world.resolve(".allow-spirit-camp-visual-writes");
            if (!Files.isRegularFile(receipt, LinkOption.NOFOLLOW_LINKS)) return false;
            try (var input = Files.newInputStream(receipt, LinkOption.NOFOLLOW_LINKS)) {
                return ACKNOWLEDGMENT.equals(new String(input.readNBytes(128), StandardCharsets.UTF_8).strip());
            }
        } catch (IOException | IllegalArgumentException denied) {
            return false;
        }
    }

    public static boolean owns(WanderingTrader trader) {
        return trader.getTags().contains(TAG) && !SpiritFairVisits.isFair(trader);
    }

    public static void mark(WanderingTrader trader) { trader.addTag(TAG); }

    public static void retire(WanderingTrader trader, ServerLevel level) {
        if (owns(trader) && trader.level() == level) TraderCampService.depart(trader, level);
    }
}
