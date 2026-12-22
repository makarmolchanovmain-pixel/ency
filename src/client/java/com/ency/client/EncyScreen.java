package com.ency.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

/**
 * Энциклопедия: зачарования, эффекты, зелья и еда.
 *
 * Весь интерфейс рисуется в собственных координатах 380x252 («панель»), экран сам масштабирует её под окно.
 * Анимации: выезд при открытии, плавающая полоска вкладок, волной въезжающий список, плавная прокрутка,
 * сияние названия, зажигающиеся уровни, заполняющиеся полоски, парящие частицы цвета раздела.
 */
public class EncyScreen extends Screen {
    // ---------------------------------------------------------------- размеры
    static final int W = 380, H = 252;
    private static final int CLOSE_X = W - 22, CLOSE_Y = 7, CLOSE_S = 14;
    private static final int TAB_Y = 31, TAB_H = 20, TAB_W = 88, TAB_STEP = 92, TAB_X0 = 8;
    private static final int LIST_X = 8, LIST_Y = 56, LIST_W = 132, LIST_H = 176, ROW_H = 22;
    private static final int DET_X = 146, DET_Y = 56, DET_W = 226, DET_H = 176;
    private static final int BODY_TOP = DET_Y + 66, BODY_BOTTOM = DET_Y + DET_H - 6;

    // ----------------------------------------------------------------- цвета
    private static final int BLACK = 0xFF000000;
    private static final int PANEL = 0xFF2B2B33, PANEL_HI = 0xFF4C4C58, PANEL_LO = 0xFF15151A;
    private static final int INSET = 0xFF1B1B21, INSET_HI = 0xFF0C0C10, INSET_LO = 0xFF40404C;
    private static final int BTN = 0xFF363640, BTN_HOVER = 0xFF464654;
    private static final int WHITE = 0xFFFFFFFF, TEXT = 0xFFE8E8F0, GRAY = 0xFFA8A8B4, DIM = 0xFF6E6E7C;
    private static final int[] CAT_COLOR = {0xBB66FF, 0x55DD77, 0x66BBFF, 0xE0A040};
    private static final String[] CAT_ICON = {"enchanted_book", "beacon", "brewing_stand", "cooked_beef"};
    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V"};

    // -------------------------------------------------------------- состояние
    private int cat = 0;
    private int sel = 0;
    private List<Data.Entry> list = Data.of(0);

    private float listScroll = 0f, listTarget = 0f;
    private float bodyScroll = 0f, bodyTarget = 0f;
    private float glideX = TAB_X0;
    private int bodyContentH = 0;

    private final long openTime = Util.getMillis();
    private long catTime = openTime;
    private long selTime = openTime;
    private long lastFrame = openTime;
    private boolean openSoundDone = false;

    private float sc = 1f;
    private int ox = 0, oy = 0;

    private Component tipText = null;
    private ItemStack tipStack = ItemStack.EMPTY;

    private final Map<String, ItemStack> stacks = new HashMap<>();
    private final List<Row> rows = new ArrayList<>();

    // -------------------------------------------------------- строки контента
    private interface Row {
        int h();
    }

    private record Line(FormattedCharSequence text, int color) implements Row {
        public int h() {
            return 10;
        }
    }

    private record Label(Component text, int color) implements Row {
        public int h() {
            return 12;
        }
    }

    private record Gap(int h) implements Row {
    }

    private record Chain(List<ItemStack> items, ItemStack result) implements Row {
        public int h() {
            return 26;
        }
    }

    private record Bar(Component label, float frac, int color, String value) implements Row {
        public int h() {
            return 22;
        }
    }

    public EncyScreen() {
        super(Component.translatable("ency.title"));
    }

    private Data.Entry cur() {
        return list.get(sel);
    }

    // =============================================================== жизненный цикл
    @Override
    protected void init() {
        layout();
        rebuildRows();
        if (!openSoundDone) {
            openSoundDone = true;
            play("item.book.page_turn", 1.0f, 0.8f);
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fillGradient(0, 0, width, height, 0xD0080810, 0xE0101020);
    }

    private void layout() {
        float fit = Math.min((width - 6f) / W, (height - 6f) / H);
        float base = Math.min(1f, fit);
        float t = Math.min(1f, (Util.getMillis() - openTime) / 220f);
        float ease = 1f - (1f - t) * (1f - t);
        sc = t >= 1f ? base : base * (0.88f + 0.12f * ease);
        ox = Math.round((width - W * sc) / 2f);
        oy = Math.round((height - H * sc) / 2f);
    }

    private int lx(double mouseX) {
        return (int) Math.floor((mouseX - ox) / sc);
    }

    private int ly(double mouseY) {
        return (int) Math.floor((mouseY - oy) / sc);
    }

    // ============================================================ контент справа
    private ItemStack stack(String id) {
        return stacks.computeIfAbsent(id, k -> new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(k))));
    }

    private static Component tr(String key) {
        return Component.translatable(key);
    }

    private void section(String labelKey, String valueKey, int color) {
        Component value = tr(valueKey);
        if (value.getString().isEmpty()) {
            return;
        }
        rows.add(new Label(tr(labelKey), color));
        for (FormattedCharSequence l : font.split(value, DET_W - 22)) {
            rows.add(new Line(l, TEXT));
        }
        rows.add(new Gap(4));
    }

    private void rebuildRows() {
        rows.clear();
        Data.Entry e = cur();
        int accent = argb(e.accent());
        for (FormattedCharSequence l : font.split(tr("ency." + e.id() + ".desc"), DET_W - 22)) {
            rows.add(new Line(l, TEXT));
        }
        rows.add(new Gap(6));
        switch (e.cat()) {
            case 0 -> {
                section("ency.label.0.1", "ency." + e.id() + ".l1", accent);
                section("ency.label.0.2", "ency." + e.id() + ".l2", accent);
                section("ency.label.0.3", "ency." + e.id() + ".l3", accent);
            }
            case 1 -> section("ency.label.1.1", "ency." + e.id() + ".l1", accent);
            case 2 -> {
                List<ItemStack> items = new ArrayList<>();
                for (String c : e.chain()) {
                    items.add(stack(c));
                }
                boolean modifiers = e.id().equals("p_modifiers");
                rows.add(new Label(tr("ency.recipe"), accent));
                rows.add(new Chain(items, modifiers ? null : stack("potion")));
                rows.add(new Gap(4));
                section("ency.label.2.1", "ency." + e.id() + ".l1", accent);
                if (e.a() >= 0) {
                    float frac = e.a() == 0 ? 1f : Math.min(1f, e.a() / 180f);
                    String v = e.a() == 0 ? tr("ency.instant").getString()
                            : (e.a() / 60) + ":" + String.format("%02d", e.a() % 60);
                    rows.add(new Bar(tr("ency.duration"), frac, accent, v));
                }
            }
            default -> {
                float hunger = e.a() / 20f;
                float sat = Math.min(1f, (e.b() / 10f) / 20f);
                rows.add(new Bar(tr("ency.hunger"), hunger, 0xFFD9A04A, e.a() + " / 20"));
                rows.add(new Bar(tr("ency.saturation"), sat, 0xFFE8D85A, String.valueOf(e.b() / 10f)));
            }
        }
        int h = 0;
        for (Row r : rows) {
            h += r.h();
        }
        bodyContentH = h;
        bodyScroll = 0f;
        bodyTarget = 0f;
    }

    private float bodyMax() {
        return Math.max(0f, bodyContentH - (BODY_BOTTOM - BODY_TOP));
    }

    private float listMax() {
        return Math.max(0f, list.size() * ROW_H - (LIST_H - 4));
    }

    // ================================================================== выбор
    private void selectCat(int c) {
        if (c < 0 || c > 3 || c == cat) {
            return;
        }
        cat = c;
        list = Data.of(c);
        sel = 0;
        listScroll = 0f;
        listTarget = 0f;
        catTime = Util.getMillis();
        selTime = catTime;
        rebuildRows();
        play("ui.button.click", 1.25f, 0.7f);
    }

    private void select(int i) {
        if (i < 0 || i >= list.size() || i == sel) {
            return;
        }
        sel = i;
        selTime = Util.getMillis();
        rebuildRows();
        float top = i * ROW_H;
        if (top < listTarget) {
            listTarget = top;
        }
        if (top + ROW_H > listTarget + LIST_H - 4) {
            listTarget = top + ROW_H - (LIST_H - 4);
        }
        listTarget = Math.max(0f, Math.min(listMax(), listTarget));
        float pitch = 0.8f + (float) Math.random() * 0.6f;
        switch (cat) {
            case 0 -> play("entity.experience_orb.pickup", pitch, 0.5f);
            case 1 -> {
                int kind = list.get(i).a();
                if (kind == 0) {
                    play("block.beacon.power_select", 0.9f + (pitch - 0.8f) * 0.5f, 0.6f);
                } else if (kind == 1) {
                    play("block.beacon.deactivate", 0.7f + (pitch - 0.8f) * 0.3f, 0.6f);
                } else {
                    play("block.amethyst_block.chime", pitch, 0.8f);
                }
            }
            case 2 -> play("block.brewing_stand.brew", 1.2f + (pitch - 1f) * 0.3f, 0.5f);
            default -> play("entity.generic.eat", pitch, 0.4f);
        }
    }

    // ================================================================= рисование
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        layout();
        super.extractRenderState(g, mouseX, mouseY, partialTick);
        long now = Util.getMillis();
        float dt = Math.max(1f, Math.min(100f, now - lastFrame));
        lastFrame = now;
        float k = 1f - (float) Math.exp(-dt / 70f);
        listScroll += (listTarget - listScroll) * k;
        bodyScroll += (bodyTarget - bodyScroll) * k;
        float targetGlide = TAB_X0 + cat * TAB_STEP;
        glideX += (targetGlide - glideX) * (1f - (float) Math.exp(-dt / 60f));

        drawBackdrop(g, now);
        tipText = null;
        tipStack = ItemStack.EMPTY;
        int mx = lx(mouseX), my = ly(mouseY);

        g.pose().pushMatrix();
        g.pose().translate((float) ox, (float) oy);
        g.pose().scale(sc, sc);

        bevel(g, 0, 0, W, H, PANEL, PANEL_HI, PANEL_LO);
        drawTitleBar(g, mx, my, now);
        drawTabs(g, mx, my, now);
        drawList(g, mx, my, now);
        drawDetail(g, mx, my, now);
        drawFooter(g);

        g.pose().popMatrix();

        if (!tipStack.isEmpty()) {
            g.setTooltipForNextFrame(font, tipStack, mouseX, mouseY);
        } else if (tipText != null) {
            g.setTooltipForNextFrame(font, tipText, mouseX, mouseY);
        }
    }

    /** Пиксели и искры цвета раздела плывут вверх по всему экрану. */
    private void drawBackdrop(GuiGraphicsExtractor g, long now) {
        int rgb = CAT_COLOR[cat];
        for (int i = 0; i < 40; i++) {
            float speed = 0.012f + 0.024f * hash(i + 200);
            float t = ((now * speed + hash(i) * height) % height) / height;
            int px = (int) (hash(i + 100) * width + Math.sin(now * 0.001 + i) * 6);
            int py = height - (int) (t * height);
            int a = (int) (80 * Math.sin(t * Math.PI));
            if (a < 6) {
                continue;
            }
            int size = (i % 5 == 0) ? 3 : 2;
            g.fill(px, py, px + size, py + size, (a << 24) | rgb);
            if (i % 7 == 0) {
                g.fill(px - 1, py + 1, px + size + 1, py + 2, ((a / 2) << 24) | rgb);
                g.fill(px + 1, py - 1, px + 2, py + size + 1, ((a / 2) << 24) | rgb);
            }
        }
    }

    private void drawTitleBar(GuiGraphicsExtractor g, int mx, int my, long now) {
        int accent = argb(CAT_COLOR[cat]);
        g.fill(4, 4, W - 4, 27, 0xFF1F1F26);
        g.fill(4, 4, W - 4, 5, 0xFF0C0C10);
        g.fill(4, 25, W - 4, 27, accent);
        // бегущий блик по нижней линии
        int sx = 4 + (int) ((now * 0.12f) % (W + 60)) - 30;
        g.fill(Math.max(4, sx), 25, Math.min(W - 4, sx + 30), 27, 0xAAFFFFFF);

        float bob = (float) Math.sin(now * 0.004) * 1.5f;
        g.pose().pushMatrix();
        g.pose().translate(9f, 7f + bob);
        g.item(stack(CAT_ICON[cat]), 0, 0);
        g.pose().popMatrix();

        drawShimmer(g, tr("ency.title").getString(), 30, 8, 1.5f, WHITE, now);

        Component count = Component.translatable("ency.count", Data.ALL.size());
        int cw = (int) (font.width(count) * 0.8f);
        drawScaled(g, count.getVisualOrderText(), CLOSE_X - 8 - cw, 12, 0.8f, GRAY, false);

        boolean hov = in(mx, my, CLOSE_X, CLOSE_Y, CLOSE_S, CLOSE_S);
        bevel(g, CLOSE_X, CLOSE_Y, CLOSE_S, CLOSE_S, hov ? 0xFF9C2A2A : BTN, hov ? 0xFFD95A5A : PANEL_HI, PANEL_LO);
        g.text(font, "x", CLOSE_X + 5, CLOSE_Y + 3, WHITE, true);
        if (hov) {
            tipText = tr("ency.close");
        }
    }

    private void drawTabs(GuiGraphicsExtractor g, int mx, int my, long now) {
        for (int i = 0; i < 4; i++) {
            int x = TAB_X0 + i * TAB_STEP;
            boolean selTab = i == cat;
            boolean hov = in(mx, my, x, TAB_Y, TAB_W, TAB_H);
            int accent = argb(CAT_COLOR[i]);
            if (selTab) {
                bevel(g, x, TAB_Y, TAB_W, TAB_H, mix(PANEL, accent, 0.30f), mix(PANEL_HI, accent, 0.6f), mix(PANEL_LO, accent, 0.2f));
            } else {
                bevel(g, x, TAB_Y, TAB_W, TAB_H, hov ? BTN_HOVER : BTN, PANEL_HI, PANEL_LO);
            }
            float bounce = selTab ? (float) Math.sin(now * 0.005) * 1.2f : (hov ? -1f : 0f);
            g.pose().pushMatrix();
            g.pose().translate(x + 4f, TAB_Y + 2f + bounce);
            g.item(stack(CAT_ICON[i]), 0, 0);
            g.pose().popMatrix();
            Component name = tr("ency.cat." + i);
            drawFit(g, name, x + 24 + (TAB_W - 28) / 2, TAB_Y + 6, TAB_W - 30, selTab ? WHITE : (hov ? TEXT : GRAY));
        }
        // плавающая полоска под выбранной вкладкой
        int gx = Math.round(glideX);
        g.fill(gx + 2, TAB_Y + TAB_H - 3, gx + TAB_W - 2, TAB_Y + TAB_H - 1, argb(CAT_COLOR[cat]));
        g.fill(gx + 2, TAB_Y + TAB_H - 4, gx + TAB_W - 2, TAB_Y + TAB_H - 3, 0x55FFFFFF);
    }

    // ----------------------------------------------------------------- список
    private void drawList(GuiGraphicsExtractor g, int mx, int my, long now) {
        inset(g, LIST_X, LIST_Y, LIST_W, LIST_H);
        scissor(g, LIST_X + 2, LIST_Y + 2, LIST_W - 4, LIST_H - 4);
        int rowW = LIST_W - 12;
        for (int i = 0; i < list.size(); i++) {
            int y = LIST_Y + 2 + Math.round(i * ROW_H - listScroll);
            if (y > LIST_Y + LIST_H || y + ROW_H < LIST_Y) {
                continue;
            }
            float age = (now - catTime - i * 28L) / 260f;
            float p = Math.max(0f, Math.min(1f, age));
            float e = 1f - (1f - p) * (1f - p) * (1f - p);
            int x = LIST_X + 3 + Math.round((e - 1f) * 40f);
            Data.Entry en = list.get(i);
            int accent = argb(en.accent());
            boolean isSel = i == sel;
            boolean hov = in(mx, my, LIST_X + 2, LIST_Y + 2, LIST_W - 12, LIST_H - 4)
                    && my >= y && my < y + ROW_H - 2 && mx >= LIST_X + 3 && mx < LIST_X + 3 + rowW;
            if (isSel) {
                float pulse = 0.28f + 0.07f * (float) Math.sin(now * 0.006);
                bevel(g, x, y, rowW, ROW_H - 2, mix(PANEL, accent, pulse), mix(PANEL_HI, accent, 0.7f), mix(PANEL_LO, accent, 0.25f));
                g.fill(x + 1, y + 1, x + 3, y + ROW_H - 3, accent);
            } else {
                bevel(g, x, y, rowW, ROW_H - 2, hov ? BTN_HOVER : BTN, PANEL_HI, PANEL_LO);
            }
            g.item(stack(en.icon()), x + 5, y + 2);
            Component name = tr("ency." + en.id() + ".name");
            String tag = rowTag(en);
            int tagW = (int) (font.width(tag) * 0.8f);
            int maxW = rowW - 28 - tagW - 8;
            int w = font.width(name);
            float s = w > maxW ? (float) maxW / w : 1f;
            drawScaled(g, name.getVisualOrderText(), x + 25, y + 6 + (9 - 9 * s) / 2f, s, isSel ? WHITE : TEXT, true);
            drawScaled(g, Component.literal(tag).getVisualOrderText(), x + rowW - tagW - 5, y + 7, 0.8f, tagColor(en), true);
            if (hov) {
                // подсказка не нужна: название уже видно
                tipText = null;
            }
        }
        g.disableScissor();
        // полоса прокрутки
        float max = listMax();
        if (max > 0f) {
            int trackX = LIST_X + LIST_W - 7, trackH = LIST_H - 8;
            g.fill(trackX, LIST_Y + 4, trackX + 3, LIST_Y + 4 + trackH, 0xFF0C0C10);
            int th = Math.max(14, (int) (trackH * (LIST_H - 4f) / (list.size() * ROW_H)));
            int ty = LIST_Y + 4 + (int) ((trackH - th) * (listScroll / max));
            g.fill(trackX, ty, trackX + 3, ty + th, argb(CAT_COLOR[cat]));
        }
    }

    private String rowTag(Data.Entry e) {
        return switch (e.cat()) {
            case 0 -> ROMAN[Math.max(0, Math.min(5, e.a()))];
            case 1 -> e.a() == 0 ? "+" : (e.a() == 1 ? "-" : "~");
            case 2 -> e.a() < 0 ? "" : (e.a() == 0 ? "!" : (e.a() / 60) + ":" + String.format("%02d", e.a() % 60));
            default -> String.valueOf(e.a());
        };
    }

    private int tagColor(Data.Entry e) {
        if (e.cat() == 1) {
            return e.a() == 0 ? 0xFF55DD77 : (e.a() == 1 ? 0xFFFF5566 : 0xFFCCCC66);
        }
        return GRAY;
    }

    // ----------------------------------------------------------------- детали
    private void drawDetail(GuiGraphicsExtractor g, int mx, int my, long now) {
        inset(g, DET_X, DET_Y, DET_W, DET_H);
        Data.Entry e = cur();
        int accent = argb(e.accent());
        float tp = Math.max(0f, Math.min(1f, (now - selTime) / 260f));
        float te = 1f - (1f - tp) * (1f - tp);
        int yOff = Math.round((1f - te) * 10f);
        int alpha = Math.max(8, (int) (255 * te));

        g.pose().pushMatrix();
        g.pose().translate(0f, (float) yOff);

        // рамка-иконка с пульсирующим свечением
        int bx = DET_X + 9, by = DET_Y + 9;
        inset(g, bx, by, 50, 50);
        int glow = (int) (40 + 28 * Math.sin(now * 0.004));
        g.fill(bx + 2, by + 2, bx + 48, by + 48, (glow << 24) | (e.accent() & 0xFFFFFF));
        float bob = (float) Math.sin(now * 0.003) * 2f;
        g.pose().pushMatrix();
        g.pose().translate(bx + 5f, by + 5f + bob);
        g.pose().scale(2.5f, 2.5f);
        g.item(stack(e.icon()), 0, 0);
        g.pose().popMatrix();
        drawOrbit(g, bx + 25, by + 25, e.accent(), now);

        // название и метки
        Component nameC = tr("ency." + e.id() + ".name");
        String name = nameC.getString();
        int maxW = DET_W - 78;
        float s = Math.min(1.5f, (float) maxW / Math.max(1, font.width(name)));
        drawShimmer(g, name, DET_X + 68, DET_Y + 12 + (int) ((1.5f - s) * 4f), s, WHITE, now);

        int tx = DET_X + 68;
        int ty = DET_Y + 30;
        switch (e.cat()) {
            case 0 -> {
                tx += drawTag(g, tx, ty, tr("ency." + e.id() + ".group"), accent);
                drawLevels(g, DET_X + 68, DET_Y + 44, e, accent, now);
            }
            case 1 -> {
                Component kind = tr("ency.kind." + e.a());
                drawTag(g, tx, ty, kind, accent);
            }
            case 2 -> {
                if (e.a() >= 0) {
                    String d = e.a() == 0 ? tr("ency.instant").getString() : (e.a() / 60) + ":" + String.format("%02d", e.a() % 60);
                    drawTag(g, tx, ty, Component.literal(tr("ency.duration").getString() + " " + d), accent);
                }
            }
            default -> drawTag(g, tx, ty, Component.literal(tr("ency.hunger").getString() + " " + e.a()), accent);
        }

        // разделитель
        g.fill(DET_X + 8, DET_Y + 62, DET_X + DET_W - 8, DET_Y + 63, 0xFF0C0C10);
        g.fill(DET_X + 8, DET_Y + 63, DET_X + DET_W - 8, DET_Y + 64, (0x66 << 24) | (e.accent() & 0xFFFFFF));

        drawBody(g, mx, my, now, alpha, accent);
        g.pose().popMatrix();

        // полоса прокрутки тела
        float max = bodyMax();
        if (max > 0f) {
            int trackH = BODY_BOTTOM - BODY_TOP;
            int trackX = DET_X + DET_W - 7;
            g.fill(trackX, BODY_TOP, trackX + 3, BODY_BOTTOM, 0xFF0C0C10);
            int th = Math.max(14, (int) (trackH * (float) trackH / bodyContentH));
            int tyy = BODY_TOP + (int) ((trackH - th) * (bodyScroll / max));
            g.fill(trackX, tyy, trackX + 3, tyy + th, accent);
        }
    }

    private void drawBody(GuiGraphicsExtractor g, int mx, int my, long now, int alpha, int accent) {
        int bx = DET_X + 10;
        scissor(g, DET_X + 3, BODY_TOP - 1, DET_W - 14, BODY_BOTTOM - BODY_TOP + 2);
        int y = BODY_TOP - Math.round(bodyScroll);
        int txtAlpha = (Math.max(0, Math.min(255, alpha)) << 24);
        float fill = Math.max(0f, Math.min(1f, (now - selTime - 150) / 550f));
        fill = 1f - (1f - fill) * (1f - fill);
        for (Row r : rows) {
            if (y + r.h() >= BODY_TOP - 2 && y <= BODY_BOTTOM + 2) {
                if (r instanceof Line l) {
                    g.text(font, l.text(), bx, y, (l.color() & 0xFFFFFF) | txtAlpha, true);
                } else if (r instanceof Label lb) {
                    g.fill(bx, y + 3, bx + 3, y + 6, lb.color());
                    g.text(font, lb.text(), bx + 6, y + 1, (lb.color() & 0xFFFFFF) | txtAlpha, true);
                } else if (r instanceof Chain c) {
                    drawChain(g, c, bx, y, mx, my, now);
                } else if (r instanceof Bar b) {
                    drawBar(g, b, bx, y, fill);
                }
            }
            y += r.h();
        }
        g.disableScissor();
    }

    private void drawChain(GuiGraphicsExtractor g, Chain c, int x, int y, int mx, int my, long now) {
        int cx = x;
        for (int i = 0; i < c.items().size(); i++) {
            ItemStack st = c.items().get(i);
            boolean hov = in(mx, my, cx, y, 22, 22) && my >= BODY_TOP && my <= BODY_BOTTOM;
            bevel(g, cx, y, 22, 22, hov ? BTN_HOVER : BTN, PANEL_HI, PANEL_LO);
            float bob = (float) Math.sin(now * 0.004 + i) * 0.8f;
            g.pose().pushMatrix();
            g.pose().translate(cx + 3f, y + 3f + bob);
            g.item(st, 0, 0);
            g.pose().popMatrix();
            if (hov) {
                tipStack = st;
            }
            cx += 22;
            if (i < c.items().size() - 1) {
                g.text(font, "+", cx + 3, y + 7, GRAY, true);
                cx += 12;
            }
        }
        if (c.result() != null) {
            g.text(font, ">", cx + 5, y + 7, GRAY, true);
            cx += 18;
            bevel(g, cx, y, 22, 22, mix(PANEL, argb(cur().accent()), 0.35f), PANEL_HI, PANEL_LO);
            g.item(c.result(), cx + 3, y + 3);
            if (in(mx, my, cx, y, 22, 22) && my >= BODY_TOP && my <= BODY_BOTTOM) {
                tipStack = c.result();
            }
        }
    }

    private void drawBar(GuiGraphicsExtractor g, Bar b, int x, int y, float fill) {
        int w = DET_W - 30;
        g.text(font, b.label(), x, y, GRAY, true);
        int vw = font.width(b.value());
        g.text(font, b.value(), x + w - vw, y, WHITE, true);
        int by = y + 11;
        g.fill(x, by, x + w, by + 7, 0xFF0C0C10);
        g.fill(x + 1, by + 1, x + w - 1, by + 6, 0xFF2A2A33);
        int fw = Math.round((w - 2) * b.frac() * fill);
        if (fw > 0) {
            g.fill(x + 1, by + 1, x + 1 + fw, by + 6, b.color());
            g.fill(x + 1, by + 1, x + 1 + fw, by + 2, mix(b.color(), WHITE, 0.45f));
            g.fill(x + 1, by + 5, x + 1 + fw, by + 6, mix(b.color(), BLACK, 0.35f));
        }
        // деления
        for (int i = 1; i < 10; i++) {
            int dx = x + 1 + (w - 2) * i / 10;
            g.fill(dx, by + 1, dx + 1, by + 6, 0x55000000);
        }
    }

    private void drawLevels(GuiGraphicsExtractor g, int x, int y, Data.Entry e, int accent, long now) {
        int max = e.a();
        for (int l = 1; l <= max && l <= 5; l++) {
            int px = x + (l - 1) * 21;
            long litAt = selTime + 120 + l * 110L;
            boolean lit = now >= litAt;
            float flash = lit ? Math.max(0f, 1f - (now - litAt) / 260f) : 0f;
            int fill = lit ? mix(PANEL, accent, 0.65f) : 0xFF22222A;
            int hi = lit ? mix(accent, WHITE, 0.4f + 0.4f * flash) : PANEL_HI;
            bevel(g, px, y, 19, 13, fill, hi, lit ? mix(accent, BLACK, 0.5f) : PANEL_LO);
            if (lit && l == max) {
                int a = (int) (50 + 40 * Math.sin(now * 0.006));
                g.fill(px + 2, y + 2, px + 17, y + 11, (a << 24) | (e.accent() & 0xFFFFFF));
            }
            String r = ROMAN[l];
            int rw = font.width(r);
            g.text(font, r, px + (19 - rw) / 2, y + 3, lit ? WHITE : DIM, true);
        }
        Component ml = tr("ency.maxlevel");
        int lw = (int) (font.width(ml) * 0.75f);
        if (x + max * 21 + 4 + lw <= DET_X + DET_W - 8) {
            drawScaled(g, ml.getVisualOrderText(), x + max * 21 + 4, y + 3, 0.75f, GRAY, false);
        }
    }

    private int drawTag(GuiGraphicsExtractor g, int x, int y, Component text, int accent) {
        int w = font.width(text) + 10;
        bevel(g, x, y, w, 12, mix(PANEL, accent, 0.30f), mix(PANEL_HI, accent, 0.5f), mix(PANEL_LO, accent, 0.2f));
        g.text(font, text, x + 5, y + 2, WHITE, true);
        return w + 4;
    }

    /** Искры по кругу вокруг иконки. */
    private void drawOrbit(GuiGraphicsExtractor g, int cx, int cy, int rgb, long now) {
        for (int i = 0; i < 6; i++) {
            double a = now * 0.0016 + i * Math.PI / 3.0;
            double r = 28 + 2 * Math.sin(now * 0.003 + i);
            int px = cx + (int) (Math.cos(a) * r * 0.9);
            int py = cy + (int) (Math.sin(a) * r * 0.9);
            if (px < DET_X + 3 || px > DET_X + 64 || py < DET_Y + 3 || py > DET_Y + 62) {
                continue;
            }
            int al = (int) (110 + 90 * Math.sin(now * 0.005 + i * 1.7));
            g.fill(px, py, px + 2, py + 2, (Math.max(30, al) << 24) | (rgb & 0xFFFFFF));
        }
    }

    private void drawFooter(GuiGraphicsExtractor g) {
        g.fill(4, H - 17, W - 4, H - 16, 0xFF0C0C10);
        Component hint = tr("ency.hint");
        int w = (int) (font.width(hint) * 0.8f);
        drawScaled(g, hint.getVisualOrderText(), (W - w) / 2f, H - 12, 0.8f, DIM, false);
    }

    // ================================================================== ввод
    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int x = lx(event.x()), y = ly(event.y());
            if (in(x, y, CLOSE_X, CLOSE_Y, CLOSE_S, CLOSE_S)) {
                play("ui.button.click", 1.0f, 0.8f);
                onClose();
                return true;
            }
            for (int i = 0; i < 4; i++) {
                if (in(x, y, TAB_X0 + i * TAB_STEP, TAB_Y, TAB_W, TAB_H)) {
                    selectCat(i);
                    return true;
                }
            }
            if (in(x, y, LIST_X + 2, LIST_Y + 2, LIST_W - 12, LIST_H - 4)) {
                int idx = (int) Math.floor((y - (LIST_Y + 2) + listScroll) / ROW_H);
                select(idx);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) {
            int x = lx(mouseX), y = ly(mouseY);
            float dir = scrollY > 0 ? -1f : 1f;
            if (in(x, y, LIST_X, LIST_Y, LIST_W, LIST_H)) {
                listTarget = Math.max(0f, Math.min(listMax(), listTarget + dir * ROW_H * 2));
                return true;
            }
            if (in(x, y, DET_X, DET_Y, DET_W, DET_H)) {
                bodyTarget = Math.max(0f, Math.min(bodyMax(), bodyTarget + dir * 24f));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (EncyClient.OPEN.matches(event)) {
            onClose();
            return true;
        }
        int k = event.key();
        if (k == InputConstants.KEY_UP) {
            select(sel - 1);
        } else if (k == InputConstants.KEY_DOWN) {
            select(sel + 1);
        } else if (k == InputConstants.KEY_LEFT) {
            selectCat((cat + 3) % 4);
        } else if (k == InputConstants.KEY_RIGHT) {
            selectCat((cat + 1) % 4);
        } else if (k == InputConstants.KEY_1) {
            selectCat(0);
        } else if (k == InputConstants.KEY_2) {
            selectCat(1);
        } else if (k == InputConstants.KEY_3) {
            selectCat(2);
        } else if (k == InputConstants.KEY_4) {
            selectCat(3);
        } else {
            return super.keyPressed(event);
        }
        return true;
    }

    // =================================================================== звуки
    private static SoundEvent sound(String path) {
        return SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace(path));
    }

    private void play(String path, float pitch, float volume) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound(path), pitch, volume));
    }

    // ================================================================ помощники
    private static boolean in(int px, int py, int x, int y, int w, int h) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }

    private static int argb(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int gr = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (gr << 8) | bl;
    }

    private static float hash(int n) {
        int x = n * 0x9E3779B1;
        x ^= x >>> 15;
        x *= 0x85EBCA6B;
        x ^= x >>> 13;
        return (x & 0xFFFF) / 65535f;
    }

    private static void bevel(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int hi, int lo) {
        g.fill(x + 1, y, x + w - 1, y + 1, BLACK);
        g.fill(x + 1, y + h - 1, x + w - 1, y + h, BLACK);
        g.fill(x, y + 1, x + 1, y + h - 1, BLACK);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, BLACK);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, hi);
        g.fill(x + 1, y + 2, x + 2, y + h - 1, hi);
        g.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, lo);
        g.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, lo);
    }

    private static void inset(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        bevel(g, x, y, w, h, INSET, INSET_HI, INSET_LO);
    }

    /** Обрезка по прямоугольнику в координатах панели (матрица позы учитывается внутри enableScissor). */
    private void scissor(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.enableScissor(x, y, x + w, y + h);
    }

    private void drawScaled(GuiGraphicsExtractor g, FormattedCharSequence text, float x, float y, float scale, int color, boolean shadow) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        g.text(font, text, 0, 0, color, shadow);
        g.pose().popMatrix();
    }

    private void drawFit(GuiGraphicsExtractor g, Component text, int centerX, int y, int maxW, int color) {
        int w = font.width(text);
        float s = w > maxW ? (float) maxW / w : 1f;
        drawScaled(g, text.getVisualOrderText(), centerX - w * s / 2f, y + (9 - 9 * s) / 2f, s, color, true);
    }

    /** Текст, по которому пробегает светлый блик. */
    private void drawShimmer(GuiGraphicsExtractor g, String text, float x, float y, float scale, int color, long now) {
        int n = text.length();
        float band = (now * 0.012f) % (n + 14f) - 4f;
        float cx = 0f;
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(scale, scale);
        for (int i = 0; i < n; i++) {
            String ch = String.valueOf(text.charAt(i));
            float d = Math.abs(i - band);
            float glow = Math.max(0f, 1f - d / 3.5f);
            int c = mix(color, CAT_COLOR_ARGB(cat), glow * 0.85f);
            g.text(font, ch, Math.round(cx), 0, c, true);
            cx += font.width(ch);
        }
        g.pose().popMatrix();
    }

    private static int CAT_COLOR_ARGB(int c) {
        return argb(CAT_COLOR[Math.max(0, Math.min(3, c))]);
    }
}
