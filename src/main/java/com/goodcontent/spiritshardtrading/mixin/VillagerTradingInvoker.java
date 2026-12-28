package com.goodcontent.spiritshardtrading.mixin;

import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Villager.class)
public interface VillagerTradingInvoker {
    @Invoker("startTrading") void spiritShardTrading$startTrading(Player buyer);
}
