package com.goodcontent.spiritshardtrading.client;

import com.goodcontent.spiritshardtrading.BetterSpiritCommerce;
import com.goodcontent.spiritshardtrading.trader.TraderCampPostRenderer;
import com.goodcontent.spiritshardtrading.trader.TraderCampRegistries;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = BetterSpiritCommerce.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class TraderCampPostRendererRegistration {
    private TraderCampPostRendererRegistration() { }

    @SubscribeEvent
    public static void register(final EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(TraderCampRegistries.POST_ENTITY.get(), TraderCampPostRenderer::new);
    }
}
