package com.goodcontent.spiritshardtrading.trader;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TraderCampRendererRegistrationSourceTest {
    @Test
    void forgeClientSubscriberIsOutsideMixinOwnedPackage() throws Exception {
        Path source = Path.of("src/main/java/com/goodcontent/spiritshardtrading/client/TraderCampPostRendererRegistration.java");
        String contents = Files.readString(source);

        assertTrue(contents.startsWith("package com.goodcontent.spiritshardtrading.client;"));
        assertTrue(contents.contains("@Mod.EventBusSubscriber"));
        assertTrue(contents.contains("@SubscribeEvent"));
        assertFalse(Files.exists(Path.of(
                "src/main/java/com/goodcontent/spiritshardtrading/mixin/client/TraderCampPostRendererRegistration.java")));
    }
}
