package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.BetterSpiritCommerce;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.lang.ref.WeakReference;
import java.util.UUID;
import java.util.function.Supplier;

public final class LocalMarketNetwork {
    private static final String VERSION = "3";
    private static final int MAX_ROWS = LocalMarket.MAX_OFFERS;
    static final int PAGE_BYTES = 512 * 1024 - 32; // leave room for SimpleChannel and page header
    private static final int MAX_PAGES = 4;
    private static final Map<ServerPlayer, MarketSession> sessions = new WeakHashMap<>();

    private static final class MarketSession {
        final LocalMarketWorkBudget budget = new LocalMarketWorkBudget();
        WeakReference<MerchantMenu> origin = new WeakReference<>(null);
    }
    private static final class Transport {
        static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
                new net.minecraft.resources.ResourceLocation(BetterSpiritCommerce.MOD_ID, "local_market"),
                () -> VERSION, VERSION::equals, VERSION::equals);
    }
    private static int id;

    private LocalMarketNetwork() {}

    public static void register() {
        Transport.CHANNEL.messageBuilder(Request.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Request::encode).decoder(Request::decode).consumerMainThread(Request::handle).add();
        Transport.CHANNEL.messageBuilder(Select.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Select::encode).decoder(Select::decode).consumerMainThread(Select::handle).add();
        Transport.CHANNEL.messageBuilder(Snapshot.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Snapshot::encode).decoder(Snapshot::decode).consumerMainThread(Snapshot::handle).add();
        Transport.CHANNEL.messageBuilder(SelectedOffer.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SelectedOffer::encode).decoder(SelectedOffer::decode)
                .consumerMainThread(SelectedOffer::handle).add();
    }

    public static void request() { Transport.CHANNEL.sendToServer(new Request()); }
    public static void select(LocalMarket.Row row) { Transport.CHANNEL.sendToServer(new Select(row.merchant(), row.offerIndex(), row.identity())); }
    private static MarketSession activeSession(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator()
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player
                || !(player.containerMenu instanceof MerchantMenu menu) || !menu.stillValid(player)) return null;
        return sessions.computeIfAbsent(player, ignored -> new MarketSession());
    }

    private static void send(ServerPlayer player, boolean stale) {
        var distributor = PacketDistributor.PLAYER.with(() -> player);
        for (Snapshot page : snapshotPages(LocalMarket.snapshot(player), stale)) Transport.CHANNEL.send(distributor, page);
    }

    static void sendStale(ServerPlayer player) { send(player, true); }

    static void sendSelection(ServerPlayer player, int containerId, int offerIndex) {
        Transport.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new SelectedOffer(containerId, offerIndex));
    }

    public record Request() {
        static void encode(Request packet, FriendlyByteBuf buffer) {}
        static Request decode(FriendlyByteBuf buffer) { return new Request(); }
        static void handle(Request packet, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.setPacketHandled(true);
            ServerPlayer player = context.getSender();
            MarketSession session = activeSession(player);
            if (session == null || !session.budget.admit(player.server.overworld().getGameTime(), LocalMarketWorkBudget.Action.REFRESH)) return;
            session.origin = new WeakReference<>((MerchantMenu) player.containerMenu);
            send(player, false);
        }
    }

    public record Select(UUID merchant, int offerIndex, String identity) {
        static void encode(Select packet, FriendlyByteBuf buffer) {
            buffer.writeUUID(packet.merchant()); buffer.writeVarInt(packet.offerIndex()); buffer.writeUtf(packet.identity(), 512);
        }
        static Select decode(FriendlyByteBuf buffer) {
            return new Select(buffer.readUUID(), buffer.readVarInt(), buffer.readUtf(512));
        }
        static void handle(Select packet, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.setPacketHandled(true);
            ServerPlayer player = context.getSender();
            MarketSession session = activeSession(player);
            if (session == null || session.origin.get() != player.containerMenu
                    || !session.budget.admit(player.server.overworld().getGameTime(), LocalMarketWorkBudget.Action.SELECT)) return;
            LocalMarket.openSelected(player, packet.merchant(), packet.offerIndex(), packet.identity());
        }
    }

    private static void encodeRow(LocalMarket.Row row, FriendlyByteBuf buffer) {
        buffer.writeUUID(row.merchant()); buffer.writeVarInt(row.offerIndex());
        buffer.writeUtf(row.merchantName(), 128); buffer.writeInt(row.x()); buffer.writeInt(row.y()); buffer.writeInt(row.z());
        buffer.writeUtf(row.payment(), 256);
        buffer.writeUtf(row.result(), 256); buffer.writeUtf(row.identity(), 512); buffer.writeVarInt(row.usesRemaining());
        buffer.writeItem(row.costA()); buffer.writeItem(row.costB()); buffer.writeItem(row.resultStack());
    }

    static List<Snapshot> snapshotPages(List<LocalMarket.Row> rows, boolean stale) {
        if (rows.size() > MAX_ROWS) throw new IllegalArgumentException("too many market offers");
        List<List<byte[]>> wire = new ArrayList<>();
        List<byte[]> page = new ArrayList<>();
        wire.add(page);
        int bytes = 0;
        boolean omitted = false;
        FriendlyByteBuf scratch = new FriendlyByteBuf(Unpooled.buffer(512, PAGE_BYTES));
        try {
            for (LocalMarket.Row row : rows) {
                scratch.clear();
                try { encodeRow(row, scratch); }
                catch (IndexOutOfBoundsException | io.netty.handler.codec.EncoderException | java.io.UncheckedIOException tooLarge) {
                    omitted = true;
                    continue;
                }
                int length = scratch.readableBytes();
                if (bytes + length > PAGE_BYTES) {
                    if (wire.size() >= MAX_PAGES) { omitted = true; break; }
                    page = new ArrayList<>();
                    wire.add(page);
                    bytes = 0;
                }
                byte[] payload = new byte[length];
                scratch.readBytes(payload);
                page.add(payload);
                bytes += length;
            }
        } finally {
            scratch.release();
        }
        List<Snapshot> packets = new ArrayList<>(wire.size());
        for (int i = 0; i < wire.size(); i++) {
            packets.add(new Snapshot(List.of(), stale, i == 0, i == wire.size() - 1, omitted, List.copyOf(wire.get(i))));
        }
        return packets;
    }

    public record Snapshot(List<LocalMarket.Row> rows, boolean stale, boolean first, boolean last, boolean omitted, List<byte[]> encodedRows) {
        public Snapshot(List<LocalMarket.Row> rows, boolean stale) { this(List.copyOf(rows), stale, true, true, false, List.of()); }
        static void encode(Snapshot packet, FriendlyByteBuf buffer) {
            buffer.writeBoolean(packet.stale());
            buffer.writeBoolean(packet.first());
            buffer.writeBoolean(packet.last());
            buffer.writeBoolean(packet.omitted());
            int start = buffer.writerIndex();
            if (!packet.encodedRows().isEmpty()) {
                buffer.writeVarInt(packet.encodedRows().size());
                packet.encodedRows().forEach(buffer::writeBytes);
            } else {
                if (packet.rows().size() > MAX_ROWS) throw new IllegalArgumentException("too many market offers");
                buffer.writeVarInt(packet.rows().size());
                for (LocalMarket.Row row : packet.rows()) encodeRow(row, buffer);
            }
            if (buffer.writerIndex() - start > PAGE_BYTES + 5) throw new IllegalArgumentException("market page too large");
        }
        static Snapshot decode(FriendlyByteBuf buffer) {
            if (buffer.readableBytes() > PAGE_BYTES + 9) throw new IllegalArgumentException("market page too large");
            boolean stale = buffer.readBoolean(), first = buffer.readBoolean(), last = buffer.readBoolean(), omitted = buffer.readBoolean();
            int count = buffer.readVarInt();
            if (count < 0 || count > MAX_ROWS) throw new IllegalArgumentException("invalid market snapshot size");
            List<LocalMarket.Row> rows = new ArrayList<>(count);
            for (int i = 0; i < count; i++) rows.add(new LocalMarket.Row(buffer.readUUID(), readOfferIndex(buffer),
                    buffer.readUtf(128), buffer.readInt(), buffer.readInt(), buffer.readInt(),
                    buffer.readUtf(256), buffer.readUtf(256), buffer.readUtf(512), buffer.readVarInt(),
                    buffer.readItem(), buffer.readItem(), buffer.readItem()));
            if (buffer.isReadable()) throw new IllegalArgumentException("trailing market snapshot data");
            return new Snapshot(List.copyOf(rows), stale, first, last, omitted, List.of());
        }
        static void handle(Snapshot packet, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> LocalMarketClient.receive(packet));
            context.setPacketHandled(true);
        }
    }

    private static int readOfferIndex(FriendlyByteBuf buffer) {
        int index = buffer.readVarInt();
        if (!LocalMarket.validOfferIndex(index)) throw new IllegalArgumentException("invalid market offer index");
        return index;
    }

    public record SelectedOffer(int containerId, int offerIndex) {
        static void encode(SelectedOffer packet, FriendlyByteBuf buffer) {
            buffer.writeVarInt(packet.containerId()); buffer.writeVarInt(packet.offerIndex());
        }
        static SelectedOffer decode(FriendlyByteBuf buffer) {
            return new SelectedOffer(buffer.readVarInt(), readOfferIndex(buffer));
        }
        static void handle(SelectedOffer packet, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> LocalMarketClient.selectOpenedOffer(packet));
            context.setPacketHandled(true);
        }
    }
}
