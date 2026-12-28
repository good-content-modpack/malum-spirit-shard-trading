package com.goodcontent.spiritshardtrading.spirit;

import com.goodcontent.spiritshardtrading.BetterSpiritCommerce;
import com.goodcontent.spiritshardtrading.ops.ObservationalEconomyData;
import com.goodcontent.spiritshardtrading.registry.CurrencyItems;
import com.sammy.malum.common.capability.MalumLivingEntityDataCapability;
import com.sammy.malum.common.entity.spirit.SpiritItemEntity;
import com.sammy.malum.core.handlers.SpiritHarvestHandler;
import com.sammy.malum.registry.common.SoundRegistry;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** Releases Malum's actual mob-specific spirit results at the dying mob for credited players. */
public final class SpiritAcquisition {
    public static final String GROUPED_PICKUP_MARKER = "BetterContentGroupedSpiritPickup";
    private static final int MAX_GROUPED_STACKS = 1024;
    private static final AtomicBoolean WARNED_INVALID_DROPS = new AtomicBoolean();
    private static final TagKey<net.minecraft.world.entity.EntityType<?>> SPIRITLESS_ACTORS =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(BetterSpiritCommerce.MOD_ID, "spiritless_economy_actors"));

    private SpiritAcquisition() {}

    // Claim the death before Malum's own exposed-soul listener can emit a second drop.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(final LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        Level level = victim.level();
        if (event.isCanceled() || level.isClientSide || victim instanceof ServerPlayer || isEconomyActor(victim)) return;
        ServerPlayer recipient = playerSource(event.getSource().getEntity());
        if (recipient == null) return;

        var capability = MalumLivingEntityDataCapability.getCapability(victim);
        if (capability.soulData.spawnerSpawned || capability.soulData.soulless) return;

        List<ItemStack> nativeDrops = SpiritHarvestHandler.getSpawnedSpirits(victim, recipient, ItemStack.EMPTY);
        final List<ItemStack> drops;
        try {
            drops = mapDrops(nativeDrops, item -> {
                ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
                CurrencyIdentity alreadyCore = CurrencyIdentity.fromItemId(id);
                return alreadyCore != null ? alreadyCore : CurrencyIdentity.fromLegacyNativeSpirit(id);
            }, identity -> CurrencyItems.item(identity).get());
        } catch (UnsafeGroupedDrops invalid) {
            if (WARNED_INVALID_DROPS.compareAndSet(false, true)) {
                com.mojang.logging.LogUtils.getLogger().warn("Skipping grouped spirit conversion; leaving native drops to Malum: {}", invalid.getMessage());
            }
            // Do not spawn a partial conversion or claim this death as soulless.
            return;
        }
        if (!drops.isEmpty()) {
            List<ItemStack> released = releaseGroupedSpirits(drops, victim, recipient);
            Map<CurrencyIdentity, Integer> acquired = new EnumMap<>(CurrencyIdentity.class);
            for (ItemStack stack : released) {
                CurrencyIdentity identity = CurrencyIdentity.fromItemId(ForgeRegistries.ITEMS.getKey(stack.getItem()));
                if (identity != null) acquired.merge(identity, stack.getCount(), Integer::sum);
            }
            if (!acquired.isEmpty()) {
                ObservationalEconomyData observations = ObservationalEconomyData.get(recipient.server.overworld());
                var biome = level.getBiome(victim.blockPosition()).unwrapKey();
                String region = level.dimension().location() + ":"
                        + biome.map(key -> key.location().toString()).orElse("unknown");
                observations.recordRegion(region, acquired);
                observations.recordRelease(acquired);
                observations.recordActivity();
            }
        }
        capability.soulData.soulless = true;
    }

    /** Sum converging ordinary types without merging NBT-distinct ritual shards or exotics. */
    static List<ItemStack> mapDrops(final List<ItemStack> nativeDrops,
                                    final Function<Item, CurrencyIdentity> ordinaryIdentity,
                                    final Function<CurrencyIdentity, Item> commerceItem) {
        if (nativeDrops.size() > MAX_GROUPED_STACKS) throw new UnsafeGroupedDrops("too many native spirit entries");
        List<Object> ordered = new ArrayList<>();
        Map<CurrencyIdentity, Long> totals = new EnumMap<>(CurrencyIdentity.class);
        for (ItemStack nativeStack : nativeDrops) {
            if (nativeStack.isEmpty()) continue;
            CurrencyIdentity identity = ordinaryIdentity.apply(nativeStack.getItem());
            if (identity != null && !nativeStack.hasTag()) {
                if (!totals.containsKey(identity)) ordered.add(identity);
                totals.merge(identity, (long) nativeStack.getCount(), Math::addExact);
            } else {
                ItemStack converted = nativeStack.copy();
                if (identity != null) {
                    converted = new ItemStack(commerceItem.apply(identity), nativeStack.getCount());
                    converted.setTag(nativeStack.getTag().copy()); // keep stored_ritual identity
                }
                ordered.add(converted);
            }
        }
        List<ItemStack> drops = new ArrayList<>();
        for (Object source : ordered) {
            if (source instanceof CurrencyIdentity identity) {
                split(drops, new ItemStack(commerceItem.apply(identity)), totals.get(identity));
            } else if (source instanceof ItemStack stack) {
                split(drops, stack, stack.getCount());
            }
        }
        return drops;
    }

    private static void split(List<ItemStack> drops, ItemStack template, long count) {
        int stackLimit = template.getMaxStackSize();
        checkGroupedStackBudget(count, stackLimit, drops.size());
        for (long left = count; left > 0;) {
            int size = (int) Math.min(left, stackLimit);
            ItemStack part = template.copy();
            part.setCount(size);
            drops.add(part);
            left -= size;
        }
    }

    static void checkGroupedStackBudget(long count, int stackLimit, int alreadySplit) {
        if (stackLimit <= 0) throw new UnsafeGroupedDrops("nonpositive native spirit stack limit");
        if (count > 0 && (count - 1) / stackLimit + 1 > MAX_GROUPED_STACKS - alreadySplit) {
            throw new UnsafeGroupedDrops("too many grouped spirit stacks");
        }
    }

    static final class UnsafeGroupedDrops extends IllegalArgumentException {
        UnsafeGroupedDrops(String message) { super(message); }
    }

    static List<ItemStack> releaseGroupedSpirits(final List<ItemStack> drops, final LivingEntity victim,
                                                final ServerPlayer recipient) {
        Level level = victim.level();
        double x = victim.getX();
        double y = victim.getY() + victim.getBbHeight() / 2.0;
        double z = victim.getZ();
        List<ItemStack> released = acceptedSpawns(drops, stack -> {
            double vx = (level.random.nextDouble() - 0.5) * 0.3;
            double vz = (level.random.nextDouble() - 0.5) * 0.3;
            ItemStack grouped = stack.copy();
            // Malum reduces untagged spirits to a single default item even when given a stack.
            grouped.getOrCreateTag().putBoolean(GROUPED_PICKUP_MARKER, true);
            return level.addFreshEntity(new SpiritItemEntity(level, recipient.getUUID(), grouped,
                    x, y, z, vx, 0.055, vz));
        });
        if (!released.isEmpty()) {
            level.playSound(null, x, y, z, SoundRegistry.SOUL_SHATTER.get(), SoundSource.PLAYERS,
                    1.0F, 0.7F + level.random.nextFloat() * 0.4F);
        }
        return released;
    }

    static List<ItemStack> acceptedSpawns(List<ItemStack> drops, Predicate<ItemStack> spawn) {
        List<ItemStack> released = new ArrayList<>();
        for (ItemStack stack : drops) {
            if (!stack.isEmpty() && spawn.test(stack)) released.add(stack);
        }
        return released;
    }

    public static void removeGroupedPickupMarker(ItemStack stack) {
        if (stack.getTag() == null || !stack.getTag().getBoolean(GROUPED_PICKUP_MARKER)) return;
        stack.getTag().remove(GROUPED_PICKUP_MARKER);
        if (stack.getTag().isEmpty()) stack.setTag(null);
    }

    private static boolean isEconomyActor(final LivingEntity entity) {
        return entity instanceof AbstractVillager || entity instanceof IronGolem || entity.getType().is(SPIRITLESS_ACTORS);
    }

    // Only explicit player-owned effects count; arbitrary owned mobs are not followed.
    private static ServerPlayer playerSource(final Entity entity) {
        if (entity instanceof ServerPlayer player) return player;
        if (entity instanceof Projectile projectile && projectile.getOwner() instanceof ServerPlayer player) return player;
        if (entity instanceof AreaEffectCloud cloud && cloud.getOwner() instanceof ServerPlayer player) return player;
        if (entity instanceof EvokerFangs fangs && fangs.getOwner() instanceof ServerPlayer player) return player;
        return null;
    }
}
