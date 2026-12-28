package com.goodcontent.spiritshardtrading.visualharness;

import com.goodcontent.spiritshardtrading.trader.LocalMarketNetwork;
import com.goodcontent.spiritshardtrading.trader.LocalMarketScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.tutorial.TutorialSteps;

/** Client-only half of the non-shipping visual fixture. */
final class MarketVisualClient {
    private static String currentScene;
    private static java.lang.ref.WeakReference<LocalMarketScreen> currentScreen = new java.lang.ref.WeakReference<>(null);
    private MarketVisualClient() {}

    static boolean isScene(String name, LocalMarketScreen screen) {
        String expected = "market-" + currentScene;
        return currentScreen.get() == screen && name.equals(expected.replace('_', '-'));
    }

    static void show(String scene) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.getTutorial().setStep(TutorialSteps.NONE);
        minecraft.getWindow().setWindowed(scene.equals("narrow") ? 960 : 1600,
                scene.equals("narrow") ? 720 : 900);
        minecraft.options.guiScale().set(scene.equals("narrow") ? 3 : 2);
        minecraft.resizeDisplay();
        LocalMarketScreen screen = scene.equals("empty") ? LocalMarketScreen.emptyPreview() : new LocalMarketScreen(null);
        minecraft.setScreen(screen);
        currentScene = scene;
        currentScreen = new java.lang.ref.WeakReference<>(screen);
        if (!scene.equals("empty")) {
            if (scene.equals("filtered")) screen.setSearchText("lantern");
            if (scene.equals("no_matches")) screen.setSearchText("unobtainium");
            LocalMarketNetwork.request();
        }
    }
}
