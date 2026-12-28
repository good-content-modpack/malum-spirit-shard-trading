package com.goodcontent.spiritshardtrading.testutil;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

/** Initialize item registries for direct JUnit tests without launching Forge. */
public final class VanillaBootstrap {
    private VanillaBootstrap() {}

    public static void initialize() {
        SharedConstants.tryDetectVersion();
        try {
            Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof NoSuchMethodException && cause.getMessage() != null
                        && cause.getMessage().startsWith("net.minecraftforge.network.NetworkEvent")) return;
            }
            throw failure;
        }
    }
}
