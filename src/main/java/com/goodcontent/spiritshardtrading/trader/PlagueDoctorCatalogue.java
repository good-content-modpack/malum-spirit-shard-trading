package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.api.RenewableAcquisitionPolicy;

import com.goodcontent.spiritshardtrading.config.EconomyPolicy;
import com.goodcontent.spiritshardtrading.spirit.SpiritKind;
import com.goodcontent.spiritshardtrading.spirit.CurrencyIdentity;
import com.goodcontent.spiritshardtrading.registry.CurrencyItems;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.stream.Collectors;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraftforge.registries.ForgeRegistries;

/** A daily cabinet of eight strange, mixed-spirit specimens. */
public final class PlagueDoctorCatalogue {
    static final ResourceLocation PLAGUE_DOCTOR = new ResourceLocation("rats", "plague_doctor");
    static final String VERSION_TAG = "spirit_shard_trading.plague_catalogue_version";
    static final String DAY_TAG = "spirit_shard_trading.plague_catalogue_day";
    static final String DAILY_OFFER_COUNT_TAG = "spirit_shard_trading.plague_catalogue_offer_count";
    static final int VERSION = 1;
    private static final int DAILY_OFFERS = 8;

    private PlagueDoctorCatalogue() {}

    public static boolean isPlagueDoctor(final Entity entity) {
        return PLAGUE_DOCTOR.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()));
    }

    /** True only for a current, deterministic offer row in this doctor's daily authored catalogue. */
    static boolean isAuthoredDailyOffer(final AbstractVillager doctor, final MerchantOffer offer) {
        if (doctor == null || offer == null || !isPlagueDoctor(doctor)
                || !(doctor.level() instanceof ServerLevel level)) return false;
        long day = Math.floorDiv(level.getServer().overworld().getDayTime(), 24_000L);
        var data = doctor.getPersistentData();
        if (data.getInt(VERSION_TAG) != VERSION || data.getLong(DAY_TAG) != day) return false;
        MerchantOffers offers = doctor.getOffers();
        int offerIndex = -1;
        for (int index = 0; index < offers.size(); index++) {
            if (offers.get(index) == offer) {
                offerIndex = index;
                break;
            }
        }
        List<EconomyPolicy.PlagueDoctorRow> selected = eligibleRows(doctor, day);
        return isAuthoredDailyOffer(offerIndex, data.getInt(DAILY_OFFER_COUNT_TAG),
                data.getInt(VERSION_TAG), day, data.getLong(DAY_TAG), selected, signature(offer));
    }

    static boolean isAuthoredDailyOffer(final int offerIndex, final int authoredOfferCount,
                                         final int catalogueVersion, final long currentDay, final long catalogueDay,
                                         final List<EconomyPolicy.PlagueDoctorRow> selected,
                                         final DailyOfferSignature offer) {
        return catalogueVersion == VERSION && catalogueDay == currentDay
                && offerIndex >= 0 && offerIndex < authoredOfferCount && offerIndex < selected.size()
                && offer != null && signature(selected.get(offerIndex)).equals(offer);
    }

    private static boolean isAvailableItem(final ResourceLocation id) {
        return item(id) != Items.AIR;
    }

    static DailyOfferSignature signature(final EconomyPolicy.PlagueDoctorRow row) {
        return new DailyOfferSignature(row.kind().currencyIdentity().itemId(), row.cost(), null, 0,
                new ResourceLocation(row.result().id()), row.result().count(), row.maxUses(), row.xp());
    }

    private static DailyOfferSignature signature(final MerchantOffer offer) {
        return new DailyOfferSignature(itemId(offer.getBaseCostA()), offer.getBaseCostA().getCount(),
                itemId(offer.getCostB()), offer.getCostB().getCount(),
                itemId(offer.getResult()), offer.getResult().getCount(), offer.getMaxUses(), offer.getXp());
    }

    private static ResourceLocation itemId(final ItemStack stack) {
        return stack.isEmpty() ? null : ForgeRegistries.ITEMS.getKey(stack.getItem());
    }

    record DailyOfferSignature(ResourceLocation payment, int paymentCount,
                               ResourceLocation secondPayment, int secondPaymentCount,
                               ResourceLocation result, int resultCount, int maxUses, int xp) {}

    public static void ensureOffers(final AbstractVillager doctor, final MerchantOffers offers) {
        if (!(doctor.level() instanceof ServerLevel level)) return;
        long day = Math.floorDiv(level.getServer().overworld().getDayTime(), 24_000L);
        ensureOffers(doctor, offers, day);
    }

    static void ensureOffers(final AbstractVillager doctor, final MerchantOffers offers, final long day) {
        offers.removeIf(offer -> !RenewableAcquisitionPolicy.allowsMerchant(doctor, offer.getResult()));
        var data = doctor.getPersistentData();
        boolean current = data.getInt(VERSION_TAG) == VERSION && data.getLong(DAY_TAG) == day;
        List<EconomyPolicy.PlagueDoctorRow> selected = eligibleRows(doctor, day);
        if (current && matchesPrefix(selected, offers)) {
            data.putInt(DAILY_OFFER_COUNT_TAG, selected.size());
            return;
        }
        if (doctor.getTradingPlayer() != null) return;

        var spent = new HashMap<DailyOfferSignature, Integer>();
        var supplemental = new ArrayList<MerchantOffer>();
        if (current) {
            var known = EconomyPolicy.plagueDoctorRows().stream().map(PlagueDoctorCatalogue::signature).collect(Collectors.toSet());
            int limit = data.contains(DAILY_OFFER_COUNT_TAG) ? data.getInt(DAILY_OFFER_COUNT_TAG) : DAILY_OFFERS;
            int index = 0;
            while (index < offers.size() && index < limit && known.contains(signature(offers.get(index)))) {
                MerchantOffer old = offers.get(index++);
                spent.merge(signature(old), Math.max(0, old.getUses()), Math::max);
            }
            supplemental.addAll(offers.subList(index, offers.size()));
        }
        offers.clear();
        for (EconomyPolicy.PlagueDoctorRow row : selected) {
            Item payment = CurrencyItems.item(row.kind().currencyIdentity()).get();
            Item result = item(new ResourceLocation(row.result().id()));
            if (payment == Items.AIR || result == Items.AIR) continue;
            int uses = Math.min(row.maxUses(), spent.getOrDefault(signature(row), 0));
            offers.add(new MerchantOffer(new ItemStack(payment, row.cost()), ItemStack.EMPTY,
                    new ItemStack(result, row.result().count()), uses, row.maxUses(), row.xp(), 0.0F));
        }
        data.putInt(VERSION_TAG, VERSION);
        data.putLong(DAY_TAG, day);
        data.putInt(DAILY_OFFER_COUNT_TAG, offers.size());
        offers.addAll(supplemental);
    }

    private static List<EconomyPolicy.PlagueDoctorRow> eligibleRows(AbstractVillager doctor, long day) {
        return selectRows(doctor.getUUID(), day, PlagueDoctorCatalogue::isAvailableItem, row -> {
            Item result = item(new ResourceLocation(row.result().id()));
            ItemStack output = new ItemStack(result, row.result().count());
            return !output.isEmpty() && RenewableAcquisitionPolicy.allowsMerchant(doctor, output);
        });
    }

    private static boolean matchesPrefix(List<EconomyPolicy.PlagueDoctorRow> selected, MerchantOffers offers) {
        if (selected.isEmpty() || offers.size() < selected.size()) return false;
        for (int index = 0; index < selected.size(); index++) {
            if (!signature(selected.get(index)).equals(signature(offers.get(index)))) return false;
        }
        return true;
    }

    static List<EconomyPolicy.PlagueDoctorRow> selectRows(final UUID doctorId, final long day,
                                                           final Predicate<ResourceLocation> available) {
        return selectRows(doctorId, day, available, row -> true);
    }

    static List<EconomyPolicy.PlagueDoctorRow> selectRows(final UUID doctorId, final long day,
            final Predicate<ResourceLocation> available, final Predicate<EconomyPolicy.PlagueDoctorRow> eligible) {
        List<EconomyPolicy.PlagueDoctorRow> candidates = new ArrayList<>();
        for (EconomyPolicy.PlagueDoctorRow row : EconomyPolicy.plagueDoctorRows()) {
            ResourceLocation result = new ResourceLocation(row.result().id());
            CurrencyIdentity currency = row.kind().currencyIdentity();
            if (currency != null && available.test(currency.itemId()) && available.test(result)) candidates.add(row);
        }
        long seed = doctorId.getMostSignificantBits()
                ^ Long.rotateLeft(doctorId.getLeastSignificantBits(), 17)
                ^ day * 0x9E3779B97F4A7C15L;
        RandomSource random = RandomSource.create(seed);
        for (int index = candidates.size() - 1; index > 0; index--) {
            int swap = random.nextInt(index + 1);
            EconomyPolicy.PlagueDoctorRow held = candidates.get(index);
            candidates.set(index, candidates.get(swap));
            candidates.set(swap, held);
        }
        return candidates.stream().filter(eligible).limit(DAILY_OFFERS).toList();
    }

    private static Item item(final ResourceLocation id) {
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item == null ? Items.AIR : item;
    }
}
