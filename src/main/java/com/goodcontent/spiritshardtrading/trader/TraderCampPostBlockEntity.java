package com.goodcontent.spiritshardtrading.trader;

import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class TraderCampPostBlockEntity extends BlockEntity {
    static final String TRADER_TAG = "Trader";
    static final String THEME_TAG = "Theme";
    @Nullable private UUID traderId;
    private String themeId = "sacred";
    private boolean spiritFair;
    private long fairStart;
    private long fairEnd;
    private long fairOccurrence;
    private long visitExpiry;

    public TraderCampPostBlockEntity(final BlockPos pos, final BlockState state) {
        super(TraderCampRegistries.POST_ENTITY.get(), pos, state);
    }

    public void bind(final WanderingTrader trader, final WanderingTraderTheme theme) {
        traderId = trader.getUUID();
        themeId = theme.id();
        spiritFair = SpiritFairVisits.isFair(trader);
        visitExpiry = trader.getPersistentData().getLong(WanderingTraderVisits.EXPIRY_TAG);
        fairStart = trader.getPersistentData().getLong(SpiritFairVisits.START_TAG);
        fairEnd = trader.getPersistentData().getLong(SpiritFairVisits.END_TAG);
        fairOccurrence = trader.getPersistentData().getLong(SpiritFairVisits.OCCURRENCE_TAG);
        setChangedAndSync();
    }

    @Nullable public UUID traderId() { return traderId; }
    public String themeId() { return themeId; }

    public CompoundTag saveForItem() {
        CompoundTag tag = new CompoundTag();
        if (traderId != null) tag.putUUID(TRADER_TAG, traderId);
        tag.putString(THEME_TAG, themeId);
        tag.putBoolean("SpiritFair", spiritFair);
        tag.putLong("VisitExpiry", visitExpiry);
        if (spiritFair) {
            tag.putLong("FairStart", fairStart);
            tag.putLong("FairEnd", fairEnd);
            tag.putLong("FairOccurrence", fairOccurrence);
        }
        return tag;
    }

    @Override
    protected void saveAdditional(final CompoundTag tag) {
        super.saveAdditional(tag);
        tag.merge(saveForItem());
    }

    @Override
    public void load(final CompoundTag tag) {
        super.load(tag);
        traderId = tag.hasUUID(TRADER_TAG) ? tag.getUUID(TRADER_TAG) : null;
        if (tag.contains(THEME_TAG)) themeId = tag.getString(THEME_TAG);
        spiritFair = tag.getBoolean("SpiritFair");
        visitExpiry = tag.getLong("VisitExpiry");
        fairStart = tag.getLong("FairStart");
        fairEnd = tag.getLong("FairEnd");
        fairOccurrence = tag.getLong("FairOccurrence");
    }

    @Override public CompoundTag getUpdateTag() { return saveWithoutMetadata(); }
    @Override public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public void onLoad() {
        super.onLoad();
        expireFairIfNeeded();
    }

    void rememberFairWindow(TraderCampData camp) {
        if (spiritFair && traderId != null && camp.belongsTo(traderId)) camp.setFairWindow(fairStart, fairEnd, fairOccurrence);
    }

    boolean expireFairIfNeeded() {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) return false;
        if (!spiritFair) {
            if (traderId == null || (visitExpiry == 0 || visitExpiry > serverLevel.getGameTime())
                    && TraderCampData.hasOrdinaryVisit(serverLevel, traderId)) return false;
            serverLevel.setBlock(worldPosition, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
            return true;
        }
        long time = serverLevel.getServer().overworld().getDayTime();
        if (time >= fairStart && time < fairEnd && serverLevel.dimension().equals(Level.OVERWORLD)
                && !SpiritFairVisits.occurrenceEnded(serverLevel, fairOccurrence)
                && traderId != null && TraderCampData.hasFairVisit(serverLevel, traderId)) return false;
        serverLevel.setBlock(worldPosition, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        return true;
    }

    public void retargetLinkedTrader() {
        if (!(level instanceof net.minecraft.server.level.ServerLevel serverLevel) || traderId == null
                || !serverLevel.dimension().equals(Level.OVERWORLD) || expireFairIfNeeded()) return;
        Entity entity = serverLevel.getEntity(traderId);
        if (entity != null && (!(entity instanceof WanderingTrader trader) || !trader.isAlive()
                || SpiritFairVisits.isFair(trader) != spiritFair || !TraderCampService.isActiveScheduledTrader(trader))) return;
        TraderCampData camp = spiritFair ? TraderCampData.fair(serverLevel, traderId) : TraderCampData.ordinary(serverLevel, traderId);
        String dimension = serverLevel.dimension().location().toString();
        var facing = getBlockState().getValue(TraderCampPostBlock.FACING);
        if (!camp.belongsTo(traderId) || !dimension.equals(camp.dimension())) return;
        // The old position is meaningful only before setTarget changes the saved ownership.
        if (!camp.targetPos().equals(worldPosition) || camp.facing() != facing) {
            TraderCampFireService.remove(serverLevel, camp, traderId);
            camp.setTarget(traderId, dimension, worldPosition, facing);
        }
        if (entity instanceof WanderingTrader trader) {
            TraderCampService.retarget(trader, worldPosition, facing);
            var theme = WanderingTraderTheme.fromId(themeId);
            bind(trader, theme == null ? WanderingTraderTheme.forUuid(trader.getUUID()) : theme);
        }
    }

    @Override
    public AABB getRenderBoundingBox() {
        // Forge's default box follows the one-block collision mast, not the rendered canopy.
        return renderBounds(worldPosition);
    }

    public static AABB renderBounds(final BlockPos pos) {
        return new AABB(pos).inflate(2.2D, 2.2D, 2.2D);
    }

    private void setChangedAndSync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }
}
