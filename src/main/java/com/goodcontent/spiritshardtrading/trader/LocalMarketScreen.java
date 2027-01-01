package com.goodcontent.spiritshardtrading.trader;

import com.goodcontent.spiritshardtrading.mixin.client.MarketEditBoxAccessor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class LocalMarketScreen extends Screen {
    private static final int ROW_HEIGHT = 48;
    private static final int MAX_SEARCH_LENGTH = 80;
    private static final int MIN_PANEL_WIDTH = 172;
    private final MerchantScreen origin;
    private final boolean liveSnapshots;
    private List<LocalMarket.Row> rows = List.of();
    private List<LocalMarket.Row> visible = List.of();
    private EditBox search;
    private String query = "";
    private int page;
    private int pageSize;
    private int left;
    private int top;
    private int panelWidth;
    private int panelHeight;
    private boolean loading = true;
    private boolean stale;
    private boolean omitted;
    private List<LocalMarket.Row> assembling;
    private final List<AbstractWidget> results = new ArrayList<>();

    public LocalMarketScreen(MerchantScreen origin) { this(origin, true); }

    private LocalMarketScreen(MerchantScreen origin, boolean liveSnapshots) {
        super(Component.translatable("screen.spirit_shard_trading.local_market"));
        this.origin = origin;
        this.liveSnapshots = liveSnapshots;
        this.loading = liveSnapshots;
    }

    /** Render a static empty preview without being a recipient of live market traffic. */
    public static LocalMarketScreen emptyPreview() { return new LocalMarketScreen(null, false); }

    public record SnapshotState(boolean ready, int totalRows, int matchingRows) {}
    public SnapshotState snapshotState() { return new SnapshotState(!loading && !stale && assembling == null, rows.size(), visible.size()); }

    public void update(LocalMarketNetwork.Snapshot snapshot) {
        if (!liveSnapshots) return;
        if (snapshot.first()) { loading = true; assembling = new ArrayList<>(); }
        if (assembling == null) return;
        if (assembling.size() + snapshot.rows().size() > LocalMarket.MAX_OFFERS) { assembling = null; return; }
        assembling.addAll(snapshot.rows());
        if (!snapshot.last()) return;
        rows = List.copyOf(assembling);
        assembling = null;
        loading = false;
        stale = snapshot.stale();
        omitted = snapshot.omitted();
        refreshResults();
    }

    public void setSearchText(String value) {
        if (search != null) search.setValue(limitSearch(value));
        else applySearch(value);
    }

    static String limitSearch(String value) {
        return value.substring(0, Math.min(value.length(), MAX_SEARCH_LENGTH));
    }

    private void applySearch(String value) {
        query = limitSearch(value);
        page = 0;
        if (search != null) refreshResults();
    }

    @Override protected void init() {
        boolean refocus = search != null && search.isFocused();
        int cursor = search == null ? query.length() : search.getCursorPosition();
        int selection = search == null ? cursor : ((MarketEditBoxAccessor) search).spiritShardTrading$highlightPosition();
        results.clear();
        panelWidth = Math.min(420, Math.max(1, width - 16));
        panelHeight = Math.min(340, Math.max(1, height - 16));
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        pageSize = rowCapacity(panelWidth, panelHeight);
        if (pageSize == 0) {
            search = null;
            refreshResults();
            return;
        }
        search = new EditBox(font, left + 8, top + 27, Math.max(20, panelWidth - 16), 16,
                Component.translatable("screen.spirit_shard_trading.local_market.search"));
        search.setMaxLength(MAX_SEARCH_LENGTH);
        search.setHint(Component.translatable("screen.spirit_shard_trading.local_market.search"));
        search.setValue(query);
        search.setCursorPosition(cursor);
        search.setHighlightPos(selection);
        search.setResponder(this::applySearch);
        addRenderableWidget(search);
        if (refocus) setFocused(search);
        refreshResults();
    }

    private void refreshResults() {
        if (results.contains(getFocused())) setFocused(null);
        results.forEach(this::removeWidget);
        results.clear();
        if (pageSize == 0) {
            visible = List.of();
            if (panelHeight >= 22 && panelWidth >= 12) {
                int backWidth = Math.min(64, panelWidth - 8);
                addResultWidget(Button.builder(Component.translatable("gui.back"), button -> returnToMerchant())
                        .bounds(left + (panelWidth - backWidth) / 2, top + Math.max(1, panelHeight - 26), backWidth, 20).build());
            }
            return;
        }
        visible = rows.stream().filter(row -> LocalMarket.matches(row, query)).toList();
        int pages = pageCount();
        page = Math.max(0, Math.min(page, pages - 1));
        int start = page * pageSize;
        for (int i = 0; i < pageSize && start + i < visible.size(); i++) {
            addResultWidget(new OfferButton(left + 8, top + 47 + i * ROW_HEIGHT,
                    panelWidth - 16, ROW_HEIGHT - 2, visible.get(start + i)));
        }
        int footerY = top + panelHeight - 26;
        addResultWidget(Button.builder(Component.literal("‹"), button -> { page--; refreshResults(); })
                .bounds(left + 8, footerY, 25, 20).build()).active = page > 0;
        addResultWidget(Button.builder(Component.literal("›"), button -> { page++; refreshResults(); })
                .bounds(left + 37, footerY, 25, 20).build()).active = page + 1 < pages;
        addResultWidget(Button.builder(Component.translatable("gui.back"), button -> returnToMerchant())
                .bounds(left + panelWidth - 72, footerY, 64, 20).build());
    }

    private <T extends AbstractWidget> T addResultWidget(T widget) {
        results.add(widget);
        return addRenderableWidget(widget);
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.fill(left - 1, top - 1, left + panelWidth + 1, top + panelHeight + 1, 0xffb7a77f);
        graphics.fill(left, top, left + panelWidth, top + panelHeight, 0xf5222930);
        if (pageSize == 0) {
            if (panelHeight >= 38 && panelWidth >= 16) {
                String text = Component.translatable("screen.spirit_shard_trading.local_market.too_small").getString();
                graphics.drawCenteredString(font, clipped(text, panelWidth - 8), width / 2, top + 7, 0xffcbd4d3);
            }
            super.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        Component heading = Component.translatable("screen.spirit_shard_trading.local_market.range", title, (int) LocalMarket.RANGE);
        graphics.drawString(font, heading, left + 8, top + 4, 0xfff3e5c7, false);
        Component hint = Component.translatable("screen.spirit_shard_trading.local_market.hint");
        graphics.drawString(font, clipped(hint.getString(), panelWidth - 16), left + 8, top + 15, 0xffb9d9d1, false);
        Component status = stale
                ? Component.translatable("screen.spirit_shard_trading.local_market.stale")
                : omitted ? Component.translatable("screen.spirit_shard_trading.local_market.limited", visible.size())
                : Component.translatable("screen.spirit_shard_trading.local_market.count", visible.size());
        int available = panelWidth - 24 - font.width(heading);
        if (available > 16) {
            String label = clipped(status.getString(), available);
            graphics.drawString(font, label, left + panelWidth - 8 - font.width(label), top + 4,
                    stale ? 0xffffc779 : 0xffb9c6c5, false);
        }
        if (loading || visible.isEmpty()) {
            String key = loading ? "loading" : rows.isEmpty() ? "empty" : "no_matches";
            graphics.drawCenteredString(font, Component.translatable("screen.spirit_shard_trading.local_market." + key),
                    width / 2, top + 82, 0xffcbd4d3);
        }
        int pages = pageCount();
        graphics.drawString(font, Component.literal((page + 1) + " / " + pages),
                left + 68, top + panelHeight - 20, 0xffb9c6c5, false);
        super.render(graphics, mouseX, mouseY, partialTick);
        for (var child : children()) {
            if (child instanceof OfferButton offer && offer.isMouseOver(mouseX, mouseY)) {
                offer.renderOfferTooltip(graphics, mouseX, mouseY);
                break;
            }
        }
    }

    static int rowCapacity(int panelWidth, int panelHeight) {
        return panelWidth < MIN_PANEL_WIDTH ? 0 : Math.max(0, (panelHeight - 77) / ROW_HEIGHT);
    }

    private int pageCount() { return pageSize > 0 ? Math.max(1, (visible.size() + pageSize - 1) / pageSize) : 1; }

    static int wheelPage(int page, int pages, double delta) {
        if (!Double.isFinite(delta) || delta == 0) return page;
        return Math.max(0, Math.min(pages - 1, page + (delta < 0 ? 1 : -1)));
    }

    @Override public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (pageSize > 0 && mouseX >= left && mouseX < left + panelWidth && mouseY >= top && mouseY < top + panelHeight) {
            int next = wheelPage(page, pageCount(), delta);
            if (next != page) {
                page = next;
                refreshResults(); // The search widget and its focus are not rebuilt.
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { returnToMerchant(); }

    void reopenOrigin(int containerId) {
        if (origin != null && origin.getMenu().containerId == containerId) returnToMerchant();
    }

    private void returnToMerchant() {
        minecraft.setScreen(origin != null && minecraft.player != null
                && minecraft.player.containerMenu == origin.getMenu() ? origin : null);
    }

    private String clipped(String value, int maxWidth) {
        if (font.width(value) <= maxWidth) return value;
        return font.plainSubstrByWidth(value, Math.max(0, maxWidth - font.width("…"))) + "…";
    }

    private final class OfferButton extends AbstractButton {
        private final LocalMarket.Row row;

        private OfferButton(int x, int y, int width, int height, LocalMarket.Row row) {
            super(x, y, width, height, Component.translatable("screen.spirit_shard_trading.local_market.get", row.result())
                    .append(" · ").append(Component.translatable("screen.spirit_shard_trading.local_market.pay", row.payment()))
                    .append(" · " + row.merchantName() + " · ")
                    .append(Component.translatable("screen.spirit_shard_trading.local_market.hint")));
            this.row = row;
        }

        @Override public void onPress() { LocalMarketNetwork.select(row); }

        @Override protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            graphics.fill(x, y, x + w, y + h, isHoveredOrFocused() ? 0xff405259 : 0xff303c43);
            graphics.fill(x, y + h - 1, x + w, y + h, 0xff718184);
            int contentWidth = Math.max(20, w - 72);
            graphics.renderItem(row.resultStack(), x + 4, y + 2);
            graphics.renderItemDecorations(font, row.resultStack(), x + 4, y + 2);
            String result = Component.translatable("screen.spirit_shard_trading.local_market.get", row.result()).getString();
            graphics.drawString(font, clipped(result, contentWidth - 24), x + 24, y + 6, 0xffaaf0ca, false);
            graphics.renderItem(row.costA(), x + 4, y + 20);
            graphics.renderItemDecorations(font, row.costA(), x + 4, y + 20);
            int labelX = x + 24;
            if (!row.costB().isEmpty()) {
                graphics.renderItem(row.costB(), x + 21, y + 20);
                graphics.renderItemDecorations(font, row.costB(), x + 21, y + 20);
                labelX = x + 42;
            }
            String payment = Component.translatable("screen.spirit_shard_trading.local_market.pay", row.payment()).getString();
            graphics.drawString(font, clipped(payment, contentWidth - (labelX - x)),
                    labelX, y + 24, 0xffffd391, false);
            String merchant = row.merchantName() + " @ " + row.x() + ", " + row.y() + ", " + row.z();
            graphics.drawString(font, clipped(merchant, contentWidth - 8), x + 4, y + 37, 0xffabc2bc, false);
            String stock = Component.translatable("screen.spirit_shard_trading.local_market.stock",
                    row.usesRemaining()).getString();
            int actionX = x + w - 64;
            graphics.drawCenteredString(font, stock, actionX + 29, y + 37, 0xffabc2bc);
            graphics.fill(actionX, y + 12, actionX + 58, y + 33,
                    isHoveredOrFocused() ? 0xffb18549 : 0xff82663f);
            graphics.drawCenteredString(font, Component.translatable("screen.spirit_shard_trading.local_market.trade"),
                    actionX + 29, y + 18, 0xffffffff);
        }

        private void renderOfferTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
            ItemStack stack = null;
            int localX = mouseX - getX(), localY = mouseY - getY();
            if (localX >= 4 && localX < 20 && localY >= 2 && localY < 18) stack = row.resultStack();
            else if (localX >= 4 && localX < 20 && localY >= 20 && localY < 36) stack = row.costA();
            else if (!row.costB().isEmpty() && localX >= 21 && localX < 37 && localY >= 20 && localY < 36)
                stack = row.costB();
            if (stack != null) {
                graphics.renderTooltip(font, stack, mouseX, mouseY);
                return;
            }
            if (localX >= getWidth() - 64) {
                graphics.renderTooltip(font, Component.translatable("screen.spirit_shard_trading.local_market.hint"), mouseX, mouseY);
            } else if (localY < 36) {
                boolean pay = localY >= 19;
                Component text = Component.translatable("screen.spirit_shard_trading.local_market." + (pay ? "pay" : "get"),
                        pay ? row.payment() : row.result());
                int labelOffset = pay && !row.costB().isEmpty() ? 42 : 24;
                if (font.width(text) > getWidth() - 72 - labelOffset) graphics.renderTooltip(font, text, mouseX, mouseY);
            } else {
                graphics.renderTooltip(font, List.of(
                        Component.literal(row.merchantName() + " @ " + row.x() + ", " + row.y() + ", " + row.z()),
                        Component.translatable("screen.spirit_shard_trading.local_market.stock", row.usesRemaining())),
                        Optional.empty(), ItemStack.EMPTY, mouseX, mouseY);
            }
        }
    }
}
