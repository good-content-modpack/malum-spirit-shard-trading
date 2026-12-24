package com.goodcontent.spiritshardtrading;

import com.goodcontent.spiritshardtrading.api.RenewableAcquisitionPolicy;
import com.goodcontent.spiritshardtrading.config.EconomyConfig;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import com.goodcontent.spiritshardtrading.registry.CurrencyItems;
import com.goodcontent.spiritshardtrading.spirit.SpiritAcquisition;
import com.goodcontent.spiritshardtrading.spirit.SpiritPouchAccess;
import com.goodcontent.spiritshardtrading.spirit.SpiritPouchGameTests;
import com.goodcontent.spiritshardtrading.spirit.EconomySpiritTypes;
import com.goodcontent.spiritshardtrading.trader.AuthoredTradeSignals;
import com.goodcontent.spiritshardtrading.trader.VillagerCatalogue;
import com.goodcontent.spiritshardtrading.trader.WanderingTraderGameTests;
import com.goodcontent.spiritshardtrading.trader.WanderingTraderCatalogue;
import com.goodcontent.spiritshardtrading.trader.WanderingTraderVisits;
import com.goodcontent.spiritshardtrading.trader.LocalMarketNetwork;
import com.goodcontent.spiritshardtrading.trader.TraderCampRegistries;
import com.goodcontent.spiritshardtrading.ops.ObservationalExportCommand;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterGameTestsEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(BetterSpiritCommerce.MOD_ID)
public final class BetterSpiritCommerce {
    public static final String MOD_ID = "spirit_shard_trading";
    public BetterSpiritCommerce() {
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, EconomyConfig.SPEC);
        modBus.addListener(this::registerGameTests);
        LocalMarketNetwork.register();
        com.goodcontent.spiritshardtrading.trader.SpiritCampfires.register(modBus);
        TraderCampRegistries.register(modBus);
        EconomySpiritTypes.initialize();
        CurrencyItems.register(modBus);
        // Filter custom listings, saved NPC offers and final debits through the same policy.
        RenewableAcquisitionPolicy.register(new ResourceLocation(MOD_ID, "meteor_progression"), stack ->
                MeteorTradePolicy.allows(String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem()))));
        MinecraftForge.EVENT_BUS.register(WanderingTraderVisits.class);
        MinecraftForge.EVENT_BUS.register(WanderingTraderCatalogue.class);
        MinecraftForge.EVENT_BUS.register(VillagerCatalogue.class);
        MinecraftForge.EVENT_BUS.register(SpiritAcquisition.class);
        MinecraftForge.EVENT_BUS.register(AuthoredTradeSignals.class);
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> {
            SpiritPouchAccess.register(event.getDispatcher());
            ObservationalExportCommand.register(event.getDispatcher());
        });
    }

    private void registerGameTests(RegisterGameTestsEvent event) {
        event.register(WanderingTraderGameTests.class);
        event.register(com.goodcontent.spiritshardtrading.trader.VillageJobGameTests.class);
        event.register(com.goodcontent.spiritshardtrading.trader.SpiritCampfireGameTests.class);
        event.register(com.goodcontent.spiritshardtrading.trader.SpiritCollectionGameTests.class);
        event.register(com.goodcontent.spiritshardtrading.trader.SpiritFairGameTests.class);
        event.register(SpiritPouchGameTests.class);
    }
}
