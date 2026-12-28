package com.goodcontent.spiritshardtrading.api;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MerchantPreviewPolicyTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        try {
            Bootstrap.bootStrap();
        } catch (ExceptionInInitializerError error) {
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                if (cause instanceof NoSuchMethodException && cause.getMessage() != null
                        && cause.getMessage().startsWith("net.minecraftforge.network.NetworkEvent")) return;
            }
            throw error;
        }
    }

    @Test void evaluatesBothStacksAtTheirPreTransferCounts() {
        var allowed = new ItemStack(Items.STICK, 4);
        var denied = new ItemStack(Items.STICK, 1);
        assertFalse(RenewableAcquisitionPolicy.allowsPreview(denied, allowed, stack -> stack.getCount() == 4));
        assertFalse(RenewableAcquisitionPolicy.allowsPreview(allowed, denied, stack -> stack.getCount() == 4));
        assertTrue(RenewableAcquisitionPolicy.allowsPreview(allowed, allowed.copy(), stack -> stack.getCount() == 4));
    }
}
