package com.goodcontent.spiritshardtrading.visualharness;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Captures unmodified client framebuffers after server-directed camera changes settle. */
public final class CampVisualScreenshot {
    private record Capture(String name, ClientLevel level, Connection origin, boolean previousHideGui) {}
    private static Capture pending;
    private static int settleTicks;
    private static boolean installed;

    private CampVisualScreenshot() { }

    static void request(Connection origin, String name) {
        if (!VisualCaptureNames.camp(name)) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.getConnection() == null || minecraft.getConnection().getConnection() != origin) return;
        if (!installed) {
            MinecraftForge.EVENT_BUS.register(CampVisualScreenshot.class);
            installed = true;
        }
        clear(minecraft);
        pending = new Capture(name, minecraft.level, origin, minecraft.options.hideGui);
        // Typed harness operation, not simulated Escape/pointer input. Review the world framebuffer.
        minecraft.setScreen(null);
        minecraft.options.hideGui = true;
        settleTicks = 0;
    }

    private static void clear(Minecraft minecraft) {
        if (pending != null) minecraft.options.hideGui = pending.previousHideGui();
        pending = null;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(Minecraft.getInstance()); }

    @SubscribeEvent
    public static void tick(final TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || pending == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        Capture capture = pending;
        if (minecraft.level != capture.level() || minecraft.getConnection() == null
                || minecraft.getConnection().getConnection() != capture.origin()) {
            clear(minecraft);
            return;
        }
        if (++settleTicks < 25) return;
        String fileName = capture.name() + ".png";
        try { Screenshot.grab(minecraft.gameDirectory, fileName, minecraft.getMainRenderTarget(), message -> {
            Path output = minecraft.gameDirectory.toPath().resolve("screenshots").resolve(fileName);
            if (!Files.isRegularFile(output)) {
                throw new IllegalStateException("Camp visual screenshot failed: " + message.getString());
            }
            System.out.println("CAMP_VISUAL captured " + output.toAbsolutePath());
        }); } finally { clear(minecraft); }
    }
}
