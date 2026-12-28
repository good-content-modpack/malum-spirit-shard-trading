package com.goodcontent.spiritshardtrading.visualharness;

import com.goodcontent.spiritshardtrading.trader.TraderCampService;
import com.goodcontent.spiritshardtrading.trader.VisualCampFixture;
import com.goodcontent.spiritshardtrading.trader.WanderingTraderTheme;
import com.goodcontent.spiritshardtrading.trader.WanderingTraderVisits;

import com.mojang.brigadier.arguments.StringArgumentType;
import java.util.List;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Console-controlled real client screenshots of the production post renderer. */
@Mod(CampVisualHarness.MOD_ID)
public final class CampVisualHarness {
    public static final String MOD_ID = "spirit_shard_trading_visual_harness";
    private static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath(MOD_ID, "capture"))
            .networkProtocolVersion(() -> "1")
            .clientAcceptedVersions("1"::equals).serverAcceptedVersions("1"::equals).simpleChannel();
    private record Scene(ServerLevel level, BlockPos origin) {}
    private static Scene ready;

    @SubscribeEvent
    public void stopped(ServerStoppedEvent event) {
        if (ready != null && ready.level().getServer() == event.getServer()) ready = null;
    }

    public CampVisualHarness() {
        CHANNEL.messageBuilder(CapturePacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CapturePacket::encode).decoder(CapturePacket::decode)
                .consumerMainThread(CapturePacket::handle).add();
        MinecraftForge.EVENT_BUS.register(this);
        MarketVisualHarness.register();
    }

    @SubscribeEvent
    public void registerCommands(final RegisterCommandsEvent event) {
        MarketVisualHarness.registerCommands(event);
        event.getDispatcher().register(Commands.literal("campvisual").requires(source -> source.hasPermission(2))
                .then(Commands.literal("prepare").then(Commands.argument("player", EntityArgument.player())
                        .executes(context -> prepare(EntityArgument.getPlayer(context, "player")))))
                .then(Commands.literal("scene").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("variant", StringArgumentType.word()).executes(context -> scene(
                                EntityArgument.getPlayer(context, "player"),
                                StringArgumentType.getString(context, "variant"))))))
                .then(Commands.literal("view").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("angle", StringArgumentType.word()).executes(context -> view(
                                EntityArgument.getPlayer(context, "player"),
                                StringArgumentType.getString(context, "angle"))))))
                .then(Commands.literal("capture").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("name", StringArgumentType.word()).executes(context -> capture(
                                EntityArgument.getPlayer(context, "player"),
                                StringArgumentType.getString(context, "name")))))));
    }

    private static int prepare(final ServerPlayer player) {
        return scene(player, "day");
    }

    private static int scene(final ServerPlayer player, final String variant) {
        if (!List.of("day", "night", "facings", "uneven").contains(variant)) return 0;
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD)) {
            player.sendSystemMessage(Component.literal("Run campvisual from the Overworld."));
            return 0;
        }
        if (!VisualCampFixture.authorizedWorld(level)) {
            player.sendSystemMessage(Component.literal("Camp scene requires an explicitly authorized disposable visual world; see the visual harness instructions."));
            return 0;
        }
        if (!player.isSpectator()) {
            player.sendSystemMessage(Component.literal("Put the visual observer in spectator mode before preparing a scene."));
            return 0;
        }
        // Identical authored scene coordinates for baseline/candidate and repeated views.
        BlockPos sceneOrigin = new BlockPos(0, 81, 0);
        BlockPos floorMin = sceneOrigin.offset(-2, -1, -2);
        BlockPos sceneMax = sceneOrigin.offset(19, 6, 23);
        var sceneBounds = new net.minecraft.world.phys.AABB(floorMin.getCenter(), sceneMax.getCenter()).inflate(.5);
        if (!level.hasChunksAt(floorMin, sceneMax) || !level.getWorldBorder().isWithinBounds(floorMin)
                || !level.getWorldBorder().isWithinBounds(sceneMax)) {
            player.sendSystemMessage(Component.literal("Camp scene requires its entire footprint to be loaded inside the world border."));
            return 0;
        }
        if (!level.getEntitiesOfClass(WanderingTrader.class, sceneBounds, trader -> !VisualCampFixture.owns(trader)).isEmpty()) {
            player.sendSystemMessage(Component.literal("Camp scene overlaps an unrelated trader; no terrain or time was changed."));
            return 0;
        }
        var owned = level.getEntitiesOfClass(WanderingTrader.class,
                new net.minecraft.world.phys.AABB(sceneOrigin).inflate(35), VisualCampFixture::owns);
        var owners = owned.stream().map(WanderingTrader::getUUID).toList();
        for (BlockPos pos : BlockPos.betweenClosed(floorMin, sceneMax)) {
            var blockEntity = level.getBlockEntity(pos);
            if (blockEntity == null) continue;
            if (blockEntity instanceof com.goodcontent.spiritshardtrading.trader.TraderCampPostBlockEntity post
                    && owners.contains(post.traderId())) continue;
            if (blockEntity instanceof com.goodcontent.spiritshardtrading.trader.SpiritCampfireBlockEntity fire
                    && owners.stream().anyMatch(fire::ownedBy)) continue;
            player.sendSystemMessage(Component.literal("Camp scene overlaps an unrelated block entity at " + pos.toShortString()));
            return 0;
        }
        ready = null;
        BlockPos origin = sceneOrigin;
        int floorY = sceneOrigin.getY() - 1;
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
        level.setDayTime(variant.equals("night") ? 18000L : 6000L);
        level.setWeatherParameters(100000, 0, false, false);
        for (WanderingTrader trader : owned) {
            VisualCampFixture.retire(trader, level);
        }
        for (int x = -2; x <= 19; x++) {
            for (int z = -2; z <= 23; z++) {
                BlockPos floor = origin.offset(x, -1, z);
                level.setBlock(floor, Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                for (int y = 0; y < 7; y++) level.setBlock(floor.above(y + 1), Blocks.AIR.defaultBlockState(), 3);
            }
        }

        WanderingTraderTheme[] themes = WanderingTraderTheme.values();
        for (int index = 0; index < themes.length; index++) {
            int column = index % 4;
            int row = index / 4;
            double x = origin.getX() + 2.0D + column * 4.0D;
            double z = origin.getZ() + 4.0D + row * 8.0D;
            WanderingTrader trader = EntityType.WANDERING_TRADER.create(level);
            if (trader == null) continue;
            Direction facing = variant.equals("facings")
                    ? List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST).get(column)
                    : Direction.NORTH;
            int rise = variant.equals("uneven") ? index % 2 : 0;
            int traderY = origin.getY() + rise;
            if (rise > 0) {
                for (int dx = -1; dx <= 1; dx++) for (int dz = -2; dz <= 3; dz++) {
                    level.setBlock(new BlockPos((int) x + dx, floorY + 1, (int) z + dz),
                            Blocks.GRASS_BLOCK.defaultBlockState(), 3);
                }
            }
            trader.moveTo(x, traderY, z, facing.toYRot(), 0.0F);
            VisualCampFixture.mark(trader);
            if (!level.addFreshEntity(trader)) continue;
            WanderingTraderVisits.applyTheme(trader, themes[index], true);
            if (TraderCampService.createForVisit(trader, themes[index])) {
                BlockPos target = BlockPos.of(trader.getPersistentData()
                        .getLong("spirit_shard_trading:camp_pos")).relative(facing);
                trader.moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, facing.toYRot(), 0.0F);
                System.out.println("CAMP_VISUAL fixture theme=" + themes[index].id() + " facing=" + facing
                        + " post=" + target.relative(facing.getOpposite()) + " trader=" + target);
            } else {
                VisualCampFixture.retire(trader, level);
                throw new IllegalStateException("Camp fixture placement failed for " + themes[index].id());
            }
            trader.setNoAi(true);
        }
        ready = new Scene(level, sceneOrigin);
        view(player, "overview");
        player.sendSystemMessage(Component.literal("Camp scene ready. Capture overview, profile, and detail views with /campvisual capture."));
        return 1;
    }

    private static int view(final ServerPlayer player, final String angle) {
        Scene scene = ready;
        if (scene == null || scene.level() != player.serverLevel() || !VisualCampFixture.authorizedWorld(scene.level())) {
            player.sendSystemMessage(Component.literal("Run /campvisual prepare in the authorized disposable visual world first."));
            return 0;
        }
        if (!player.isSpectator()) return 0;
        BlockPos origin = scene.origin();
        int floorY = origin.getY() - 1;
        double x;
        double y;
        double z;
        float yaw;
        float pitch;
        switch (angle) {
            case "profile" -> {
                x = origin.getX() - 4.5D; y = floorY + 1.0D; z = origin.getZ() + 5.0D;
                yaw = 270.0F; pitch = -5.0F;
            }
            case "detail" -> {
                x = origin.getX() + 0.2D; y = floorY + 1.5D; z = origin.getZ() + 2.0D;
                yaw = -30.0F; pitch = -8.0F;
            }
            case "front" -> {
                x = origin.getX() + 2.5D; y = floorY + 1.0D; z = origin.getZ() + 0.5D;
                yaw = 0.0F; pitch = -6.0F;
            }
            case "distant" -> {
                x = origin.getX() + 6.0D; y = floorY + 12.0D; z = origin.getZ() + 45.0D;
                yaw = 180.0F; pitch = 16.0F;
            }
            case "overview" -> {
                x = origin.getX() + 6.0D; y = floorY + 9.0D; z = origin.getZ() + 25.0D;
                yaw = 180.0F; pitch = 23.0F;
            }
            default -> {
                player.sendSystemMessage(Component.literal("Angles: overview, profile, front, detail, distant."));
                return 0;
            }
        }
        player.connection.teleport(x, y, z, yaw, pitch);
        return 1;
    }

    private static int capture(final ServerPlayer player, final String name) {
        if (!VisualCaptureNames.camp(name)) {
            player.sendSystemMessage(Component.literal("Capture name must use lowercase letters, digits and hyphens (max 60)."));
            return 0;
        }
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new CapturePacket(name));
        player.sendSystemMessage(Component.literal("Camp screenshot requested: " + name));
        return 1;
    }

    private record CapturePacket(String name) {
        private static void encode(final CapturePacket packet, final FriendlyByteBuf buffer) {
            buffer.writeUtf(packet.name(), 64);
        }
        private static CapturePacket decode(final FriendlyByteBuf buffer) {
            String name = buffer.readUtf(60);
            if (!VisualCaptureNames.camp(name)) throw new IllegalArgumentException("Invalid camp capture name");
            return new CapturePacket(name);
        }
        private static void handle(final CapturePacket packet,
                                   final java.util.function.Supplier<net.minecraftforge.network.NetworkEvent.Context> context) {
            var packetContext = context.get();
            packetContext.setPacketHandled(true);
            CampVisualScreenshot.request(packetContext.getNetworkManager(), packet.name());
        }
    }
}
