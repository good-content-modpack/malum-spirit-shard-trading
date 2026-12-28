package com.goodcontent.spiritshardtrading.visualharness;

import com.goodcontent.spiritshardtrading.trader.LocalMarketScreen;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Captures the visible production GUI after its server snapshot has settled. */
final class MarketVisualScreenshot {
    private record Capture(String name, ClientLevel level, Connection origin, int menuId, MarketCapturePolicy policy) {}
    private static Capture pending;
    private static boolean installed;

    private MarketVisualScreenshot() {}

    static void request(Connection origin, String name, int menuId) {
        if (!VisualCaptureNames.market(name)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null || mc.getConnection().getConnection() != origin) return;
        if (!installed) {
            MinecraftForge.EVENT_BUS.register(MarketVisualScreenshot.class);
            installed = true;
        }
        mc.options.hideGui = false;
        pending = new Capture(name, mc.level, origin, menuId, new MarketCapturePolicy());
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { pending = null; }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || pending == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        Capture capture = pending;
        if (minecraft.level != capture.level() || minecraft.getConnection() == null
                || minecraft.getConnection().getConnection() != capture.origin()) {
            pending = null;
            return;
        }
        boolean ready = false;
        if (capture.menuId() > 0 && minecraft.screen instanceof MerchantScreen merchant) {
            ready = merchant.getMenu().containerId == capture.menuId() && !merchant.getMenu().getOffers().isEmpty();
        } else if (capture.menuId() == -1 && minecraft.screen instanceof LocalMarketScreen market
                && MarketVisualClient.isScene(capture.name(), market)) {
            var status = market.snapshotState();
            ready = MarketCapturePolicy.correctRows(capture.name(), status.ready(), status.totalRows(), status.matchingRows(),
                    minecraft.getWindow().getGuiScaledWidth());
        }
        switch (capture.policy().tick(minecraft.screen, ready)) {
            case WAIT -> { return; }
            case CANCEL -> {
                pending = null;
                System.err.println("MARKET_VISUAL capture failed: requested scene not ready " + capture.name());
                return;
            }
            case READY -> { }
        }
        String fileName = capture.name() + ".png";
        pending = null;
        Screenshot.grab(minecraft.gameDirectory, fileName, minecraft.getMainRenderTarget(), message -> {
            Path output = minecraft.gameDirectory.toPath().resolve("screenshots").resolve(fileName);
            if (message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents translated
                    && translated.getKey().equals("screenshot.success") && Files.isRegularFile(output)) {
                System.out.println("MARKET_VISUAL captured " + output.toAbsolutePath());
            } else System.err.println("MARKET_VISUAL capture failed: " + message.getString());
        });
    }
}
