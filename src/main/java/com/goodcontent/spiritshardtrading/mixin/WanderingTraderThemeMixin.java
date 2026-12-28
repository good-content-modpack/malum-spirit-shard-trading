package com.goodcontent.spiritshardtrading.mixin;

import com.goodcontent.spiritshardtrading.trader.TraderThemeSync;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(WanderingTrader.class)
abstract class WanderingTraderThemeMixin extends AbstractVillager implements TraderThemeSync {
    @Unique private static final EntityDataAccessor<String> spiritShardTrading$theme =
            SynchedEntityData.defineId(WanderingTrader.class, EntityDataSerializers.STRING);

    protected WanderingTraderThemeMixin(EntityType<? extends AbstractVillager> type, Level level) {
        super(type, level);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        getEntityData().define(spiritShardTrading$theme, "");
    }

    @Override public String spiritShardTrading$themeId() {
        return getEntityData().get(spiritShardTrading$theme);
    }

    @Override public void spiritShardTrading$setThemeId(String id) {
        getEntityData().set(spiritShardTrading$theme, id);
    }
}
