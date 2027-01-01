package com.goodcontent.spiritshardtrading.mixin.client;

import com.goodcontent.spiritshardtrading.trader.SpiritCampfireBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Only spirit-campfire smoke is cosmetic. Ordinary chimney poisoning remains unchanged. */
@Pseudo
@Mixin(targets = "com.endertech.minecraft.mods.adchimneys.particles.AbstractSmokeParticle$Instance", remap = false)
public abstract class SpiritSmokeSafetyMixin {
    @Shadow @Final protected BlockPos startPos;
    @Unique private boolean betterSpiritCommerce$harmless;
    @Inject(method = "<init>", at = @At("RETURN"), remap = false)
    private void betterSpiritCommerce$rememberSource(CallbackInfo ci) {
        var level = Minecraft.getInstance().level;
        if (level == null || !level.hasChunkAt(startPos)) return;
        // SmokeLocations tries the open outlet above the emitter before its own block.
        // Never look through a second emitter, solid block or chimney outlet.
        var outlet = level.getBlockState(startPos);
        var source = outlet.isAir() ? level.getBlockState(startPos.below()) : outlet;
        betterSpiritCommerce$harmless = source.getBlock() instanceof SpiritCampfireBlock
                && source.getValue(SpiritCampfireBlock.LIT);
    }
    // The verified upstream versions each have exactly one exposure-packet sender. Reject
    // an update retaining both names: cancelling only one could leave spirit smoke harmful.
    @Inject(method = {"updatePoisonEffect", "updateSmokeInhalation"}, at = @At("HEAD"),
            cancellable = true, require = 1, allow = 1, remap = false)
    private void betterSpiritCommerce$cosmeticSmoke(CallbackInfo ci) {
        if (betterSpiritCommerce$harmless) ci.cancel();
    }
}
