package com.goodcontent.spiritshardtrading.trader;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Carries the trader link while the player moves the campsite post. */
public final class TraderCampPostItem extends BlockItem {
    public TraderCampPostItem(final TraderCampPostBlock block, final Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(final ItemStack stack, final Level level,
                                final List<Component> tooltip, final TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        CompoundTag tag = BlockItem.getBlockEntityData(stack);
        if (tag != null && tag.hasUUID(TraderCampPostBlockEntity.TRADER_TAG)) {
            Level clock = level instanceof net.minecraft.server.level.ServerLevel server ? server.getServer().overworld()
                    : level != null && level.dimension().equals(Level.OVERWORLD) ? level : null;
            boolean expired = clock != null && expiredByClock(tag, clock.getGameTime(), clock.getDayTime());
            tooltip.add(Component.translatable("tooltip.spirit_shard_trading.trader_camp_post." + (expired ? "expired" : "linked"))
                    .withStyle(expired ? ChatFormatting.RED : ChatFormatting.GRAY));
        }
    }

    static boolean expiredByClock(CompoundTag binding, long gameTime, long overworldDayTime) {
        boolean fair = binding.getBoolean("SpiritFair");
        String key = fair ? "FairEnd" : "VisitExpiry";
        if (!binding.contains(key, net.minecraft.nbt.Tag.TAG_LONG)) return false;
        long end = binding.getLong(key);
        return end > 0 && (fair ? overworldDayTime : gameTime) >= end;
    }
}
