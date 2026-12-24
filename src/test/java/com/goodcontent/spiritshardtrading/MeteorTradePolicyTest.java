package com.goodcontent.spiritshardtrading;

import com.goodcontent.spiritshardtrading.api.OutputPolicyRegistry;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MeteorTradePolicyTest {
    @Test void protectedNpcOutputsCannotBePurchasedButPlayerStockRemainsTransferable() {
        var registry = new OutputPolicyRegistry<String, String>(id -> id);
        registry.register("meteor_progression", MeteorTradePolicy::allows);
        for (String path : new String[]{"sky_stone_block", "certus_quartz_crystal", "charged_certus_quartz_crystal",
                "quartz_glass", "logic_processor", "engineering_processor", "controller", "cell_workbench", "energy_acceptor"}) {
            String id = "ae2:" + path;
            assertFalse(registry.allowsForOwner(true, id), id);
            assertTrue(registry.allowsForOwner(false, id), id);
        }
        for (String id : new String[]{"ae2:fluix_crystal", "ae2:meteorite_compass", "create:electron_tube", "other:controller"})
            assertTrue(registry.allowsForOwner(true, id), id);
    }
}
