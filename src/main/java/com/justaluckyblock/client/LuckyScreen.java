package com.justaluckyblock.client;

import com.google.gson.JsonObject;
import com.justaluckyblock.JustALuckyBlock;
import com.justaluckyblock.LuckyNet;
import com.justaluckyblock.LuckyPool;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Editor del lucky block (solo operadores), una sola pantalla:
 * presets a la izquierda; arriba las pestañas del inventario creativo, buscador y filtros; la cuadrícula de ítems
 * (clic = activar/quitar, arrastrar = varios, clic derecho = lucky/unlucky); abajo los contadores, Aplicar y Cerrar.
 * Lo editado se conserva al cerrar (hasta aplicarlo o salir del mundo).
 */
public final class LuckyScreen extends Screen {
    private static final int BG = 0xB0101014, PANEL = 0x70000000, LINE = 0x40FFFFFF, HOVER = 0x30FFFFFF, TEXT = 0xFFE8E8E8,
            DIM = 0xFF9A9AA0, ACCENT = 0xFFE0B020, GOOD = 0xFF5BD46B, BAD = 0xFFFF5A5A, BLUE = 0xFF7C8CFF, CELL = 18, PROW = 13;
    private static final int F_ALL = 0, F_ON = 1, F_LUCKY = 2, F_UNLUCKY = 3;

    private static LuckyScreen last;
    private static Object lastWorld;

    private enum St { LOADING, OK, DENIED, OFFLINE }

    private Screen parent;
    private St st = St.LOADING;
    // borrador
    private Map<Item, Boolean> sel;
    private boolean crazy;
    private String appliedSig = "", activePoolJson = "";
    private Map<String, JsonObject> presets = new LinkedHashMap<>();
    private int ver, sigVer = -1, lucky, unlucky;
    private String sig = "";
    // vista
    private record Tab(Component name, ItemStack icon, List<Item> items) {}
    private final List<Tab> tabs = new ArrayList<>();
    private int tab, filter, scroll, pScroll;
    private String viewKey = "";
    private String query = "";
    private final List<Item> view = new ArrayList<>();
    private final Map<Item, ItemStack> stacks = new HashMap<>();
    private EditBox search, nameBox;
    private String status = "", hoverInfo = "";
    private int statusColor = DIM;
    // diálogo de nombre / borrar con confirmación
    private String dlg, dlgFrom, confirmDel;
    // arrastre
    private Boolean dragTo;          // estado a pintar al arrastrar: true lucky, false unlucky
    private boolean dragRemove, dragging;
    private final Set<Item> dragged = new HashSet<>();
    // zonas clicables de este fotograma
    private record Hit(int x, int y, int w, int h, Runnable left, Runnable right) {}
    private final List<Hit> hits = new ArrayList<>();
    private int gx, gy, gw, gh, cols, px0, py0, pw, ph;

    private LuckyScreen() { super(Component.literal("Just a Lucky Block")); }

    public static Screen open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (last == null || lastWorld != mc.level) { last = new LuckyScreen(); lastWorld = mc.level; }
        LuckyScreen s = last;
        s.parent = parent;
        if (mc.level == null || mc.getConnection() == null) s.st = St.OFFLINE;
        else {
            if (s.st != St.OK) s.st = St.LOADING;
            send(action("get"));
        }
        return s;
    }

    // ---------- red ----------
    private static JsonObject action(String a) {
        JsonObject o = new JsonObject();
        o.addProperty("action", a);
        return o;
    }

    private static void send(JsonObject o) { PacketDistributor.sendToServer(new LuckyNet.Req(LuckyNet.pack(o))); }

    void onData(JsonObject o) {
        if (!o.get("allowed").getAsBoolean()) { st = St.DENIED; return; }
        JsonObject pool = o.getAsJsonObject("pool");
        boolean srvCrazy = o.get("crazy").getAsBoolean();
        boolean wasDirty = sel != null && dirty();
        activePoolJson = pool.toString();
        appliedSig = LuckyPool.Pool.fromJson(pool).toJson().toString() + srvCrazy;
        presets.clear();
        for (var e : o.getAsJsonObject("presets").entrySet()) presets.put(e.getKey(), e.getValue().getAsJsonObject());
        if (sel == null || !wasDirty) {
            sel = LuckyPool.Pool.fromJson(pool).expand();
            crazy = srvCrazy;
            edited();
        }
        st = St.OK;
        String m = o.get("msg").getAsString();
        if (!m.isEmpty()) setStatus(tr("st." + m), o.get("ok").getAsBoolean() ? GOOD : BAD);
    }

    // ---------- estado ----------
    private void edited() { ver++; }

    private String sig() {
        if (sigVer != ver) {
            sigVer = ver;
            sig = LuckyPool.Pool.compact(sel).toJson().toString() + crazy;
            lucky = unlucky = 0;
            for (boolean v : sel.values()) { if (v) lucky++; else unlucky++; }
        }
        return sig;
    }

    private boolean dirty() { return sel != null && !sig().equals(appliedSig); }

    private void setStatus(String s, int c) { status = s; statusColor = c; }

    private static String tr(String k, Object... a) { return I18n.get("gui.justaluckyblock." + k, a); }

    private ItemStack stack(Item it) { return stacks.computeIfAbsent(it, Item::getDefaultInstance); }

    // ---------- init ----------
    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        tabs.clear();
        List<Item> all = new ArrayList<>();
        for (Item it : BuiltInRegistries.ITEM) if (it != Items.AIR) all.add(it);
        tabs.add(new Tab(Component.translatable("gui.justaluckyblock.tab_all"), new ItemStack(JustALuckyBlock.LUCKY_ITEM.get()), all));
        if (mc.level != null && mc.player != null) {
            CreativeModeTabs.tryRebuildTabContents(mc.player.connection.enabledFeatures(), true, mc.level.registryAccess());
            for (CreativeModeTab t : CreativeModeTabs.allTabs()) {
                if (t.getType() != CreativeModeTab.Type.CATEGORY) continue;
                Set<Item> items = new LinkedHashSet<>();
                for (ItemStack s : t.getDisplayItems()) items.add(s.getItem());
                if (!items.isEmpty()) tabs.add(new Tab(t.getDisplayName(), t.getIconItem(), new ArrayList<>(items)));
            }
        }
        if (tab >= tabs.size()) tab = 0;
        search = new EditBox(font, 0, 0, 150, 14, Component.literal(""));
        search.setMaxLength(60);
        search.setValue(query);
        search.setHint(Component.translatable("gui.justaluckyblock.search").withColor(DIM));
        search.setResponder(s -> { query = s; scroll = 0; viewKey = ""; });
        addRenderableWidget(search);
        if (dlg != null) openDialog(dlg, dlgFrom, nameBox != null ? nameBox.getValue() : "");
        viewKey = "";
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { minecraft.setScreen(parent); }

    // ---------- vista filtrada ----------
    private void refreshView() {
        String key = ver + "|" + tab + "|" + filter + "|" + query;
        if (key.equals(viewKey)) return;
        viewKey = key;
        view.clear();
        String q = query.toLowerCase(Locale.ROOT).trim();
        String mod = q.startsWith("@") ? q.substring(1) : null;
        for (Item it : tabs.get(tab).items) {
            Boolean v = sel.get(it);
            if (filter == F_ON && v == null || filter == F_LUCKY && !Boolean.TRUE.equals(v) || filter == F_UNLUCKY && !Boolean.FALSE.equals(v)) continue;
            if (!q.isEmpty()) {
                String id = LuckyPool.key(it);
                if (mod != null ? !id.startsWith(mod) : !id.contains(q) && !stack(it).getHoverName().getString().toLowerCase(Locale.ROOT).contains(q)) continue;
            }
            view.add(it);
        }
    }

    // ---------- dibujo ----------
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float pt) { g.fill(0, 0, width, height, BG); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        hits.clear();
        hoverInfo = "";
        renderBackground(g, mx, my, pt);
        g.drawCenteredString(font, title.getString() + (dirty() ? "  *" : ""), width / 2, 8, TEXT);
        g.fill(width / 2 - 80, 19, width / 2 + 80, 20, ACCENT);
        if (st != St.OK) {
            search.visible = false;
            String k = switch (st) { case DENIED -> "only_ops"; case OFFLINE -> "offline"; default -> "loading"; };
            g.drawCenteredString(font, tr(k), width / 2, height / 2 - 10, st == St.LOADING ? DIM : BAD);
            button(g, width / 2 - 40, height / 2 + 8, 80, tr("close"), DIM, this::onClose, mx, my);
            return;
        }
        search.visible = true;
        // modo loco (arriba a la derecha)
        String cz = (crazy ? "☠ " : "") + tr(crazy ? "crazy_on" : "crazy_off");
        int cw = font.width(cz) + 12;
        button(g, width - cw - 8, 5, cw, cz, crazy ? BAD : DIM, () -> { crazy = !crazy; edited(); }, mx, my);

        int top = 26, bottom = height - 26;
        drawPresets(g, 8, top, 124, bottom - top, mx, my);
        drawMain(g, 138, top, width - 146, bottom - top, mx, my);
        drawFooter(g, bottom + 4, mx, my);
        for (var w : renderables) w.render(g, mx, my, pt);   // sin super.render: volvería a oscurecer todo con el fondo
        if (dlg != null) drawDialog(g, mx, my);
    }

    private void drawPresets(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        g.fill(x, y, x + w, y + h, PANEL);
        g.drawString(font, tr("presets"), x + 5, y + 5, ACCENT, false);
        g.fill(x + 4, y + 15, x + w - 4, y + 16, LINE);
        px0 = x; py0 = y + 19; pw = w; ph = h - 19 - 52;
        int rows = ph / PROW;
        List<String> names = new ArrayList<>(presets.keySet());
        pScroll = Math.max(0, Math.min(pScroll, names.size() - rows));
        if (names.isEmpty()) g.drawString(font, tr("no_presets"), x + 5, py0 + 2, DIM, false);
        for (int i = 0; i < rows && i + pScroll < names.size(); i++) {
            String n = names.get(i + pScroll);
            int ry = py0 + i * PROW;
            boolean hov = in(mx, my, x + 2, ry, w - 4, PROW);
            boolean applied = presets.get(n).toString().equals(activePoolJson);
            if (hov) g.fill(x + 2, ry, x + w - 2, ry + PROW, HOVER);
            boolean confirm = n.equals(confirmDel);
            String del = confirm ? tr("sure") : "✕";
            int dw = font.width(del) + 6;
            String pre = applied ? "★ " : "";
            g.drawString(font, pre + font.plainSubstrByWidth(n, w - 14 - dw - font.width(pre)), x + 5, ry + 3, applied ? 0xFF6CFF7C : 0xFFFFFFFF, true);
            boolean dh = in(mx, my, x + w - 4 - dw, ry, dw, PROW);
            g.drawString(font, del, x + w - 4 - dw + 3, ry + 3, confirm || dh ? BAD : DIM, false);
            hits.add(new Hit(x + w - 4 - dw, ry, dw, PROW, () -> {
                if (confirm) { send(named("preset_delete", "name", n)); confirmDel = null; }
                else confirmDel = n;
            }, null));
            hits.add(new Hit(x + 2, ry, w - 6 - dw, PROW, () -> {
                sel = LuckyPool.Pool.fromJson(presets.get(n)).expand();
                edited();
                confirmDel = null;
                setStatus(tr("st.loaded", n), BLUE);
            }, () -> openDialog("rename", n, n)));
        }
        int by = y + h - 48;
        g.drawString(font, tr("presets_hint"), x + 5, by - 2, 0xFFB8B8C0, false);
        button(g, x + 4, by + 10, w - 8, tr("save_as"), TEXT, () -> openDialog("save", null, unique(tr("default_name"))), mx, my);
        button(g, x + 4, by + 28, w - 8, tr("reset_all"), DIM, () -> {
            sel = new LuckyPool.Pool().expand();
            edited();
            setStatus(tr("st.reset"), BLUE);
        }, mx, my);
    }

    private void drawMain(GuiGraphics g, int x, int y, int w, int h, int mx, int my) {
        // pestañas del creativo
        int tx = x, ty = y;
        for (int i = 0; i < tabs.size(); i++) {
            if (tx + 20 > x + w) { tx = x; ty += 21; }
            Tab t = tabs.get(i);
            boolean on = i == tab, hov = in(mx, my, tx, ty, 20, 20);
            g.fill(tx, ty, tx + 20, ty + 20, on ? 0xC0283060 : hov ? 0x80202840 : PANEL);
            if (on) g.fill(tx, ty + 19, tx + 20, ty + 20, ACCENT);
            g.renderItem(t.icon, tx + 2, ty + 2);
            if (hov) hoverInfo = t.name.getString();
            int k = i;
            hits.add(new Hit(tx, ty, 20, 20, () -> { tab = k; scroll = 0; viewKey = ""; }, null));
            tx += 21;
        }
        int ry = ty + 24;
        // buscador + nombre de la pestaña
        search.setX(x + 1);
        search.setY(ry);
        search.setWidth(Math.min(150, w - 2));
        g.drawString(font, font.plainSubstrByWidth(tabs.get(tab).name.getString(), w - 160), x + 158, ry + 3, ACCENT, false);
        ry += 18;
        // filtros (izquierda) y activar/quitar todo (derecha)
        String[] fl = {tr("f_all"), tr("f_on"), tr("f_lucky"), tr("f_unlucky")};
        int[] fc = {TEXT, TEXT, GOOD, BAD};
        int fx = x;
        for (int i = 0; i < 4; i++) {
            int fw = font.width(fl[i]) + 10, k = i;
            button(g, fx, ry, fw, fl[i], filter == i ? fc[i] : DIM, () -> { filter = k; scroll = 0; viewKey = ""; }, mx, my);
            if (filter == i) g.fill(fx, ry + 13, fx + fw, ry + 14, fc[i]);
            fx += fw + 2;
        }
        String on = tr("select_all"), off = tr("deselect_all");
        int ow = font.width(off) + 10, nw = font.width(on) + 10;
        int ox = Math.max(fx + 4, x + w - ow);
        button(g, ox, ry, ow, off, BAD, () -> setVisible(false), mx, my);
        button(g, ox - nw - 2, ry, nw, on, GOOD, () -> setVisible(true), mx, my);
        ry += 18;
        // cuadrícula
        refreshView();
        gx = x; gy = ry; gw = w; gh = y + h - ry;
        g.fill(gx, gy, gx + gw, gy + gh, PANEL);
        cols = Math.max(1, (gw - 4) / CELL);
        int rows = Math.max(1, (gh - 4) / CELL);
        int maxScroll = Math.max(0, (view.size() + cols - 1) / cols - rows);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
        if (view.isEmpty()) g.drawCenteredString(font, tr("empty"), gx + gw / 2, gy + gh / 2 - 4, DIM);
        for (int r = 0; r < rows; r++)
            for (int c = 0; c < cols; c++) {
                int i = (r + scroll) * cols + c;
                if (i >= view.size()) break;
                Item it = view.get(i);
                int cx = gx + 2 + c * CELL, cy = gy + 2 + r * CELL;
                Boolean v = sel.get(it);
                g.fill(cx, cy, cx + 17, cy + 17, v == null ? 0x30000000 : v ? 0x3040FF60 : 0x30FF4040);
                g.renderItem(stack(it), cx, cy);
                if (v == null) g.fill(cx, cy, cx + 17, cy + 17, 0xB0101014);
                else g.fill(cx, cy + 15, cx + 17, cy + 17, v ? GOOD : BAD);
                if (in(mx, my, cx, cy, 17, 17)) {
                    g.fill(cx, cy, cx + 17, cy + 17, HOVER);
                    hoverInfo = stack(it).getHoverName().getString() + "  ·  " + LuckyPool.key(it) + "  ·  "
                            + (v == null ? tr("off") : v ? tr("lucky") : tr("unlucky"));
                }
            }
        if (maxScroll > 0) {   // barra de scroll
            int bh = Math.max(10, gh * rows / (rows + maxScroll));
            int by = gy + (gh - bh) * scroll / maxScroll;
            g.fill(gx + gw - 3, by, gx + gw - 1, by + bh, LINE);
        }
    }

    private void drawFooter(GuiGraphics g, int y, int mx, int my) {
        sig();
        String cnt = tr("count", sel.size(), lucky, unlucky);
        g.drawString(font, cnt, 8, y + 4, TEXT, false);
        int bx = width - 8 - 70;
        button(g, bx, y, 70, tr("close"), DIM, this::onClose, mx, my);
        boolean d = dirty();
        button(g, bx - 74, y, 70, tr("apply"), d ? GOOD : DIM, () -> {
            JsonObject o = action("apply");
            o.add("pool", LuckyPool.Pool.compact(sel).toJson());
            o.addProperty("crazy", crazy);
            send(o);
        }, mx, my);
        String info = !hoverInfo.isEmpty() ? hoverInfo : !status.isEmpty() ? status : tr("hint");
        int left = 16 + font.width(cnt), room = bx - 80 - left;
        if (room > 20) g.drawString(font, font.plainSubstrByWidth(info, room), left, y + 4, hoverInfo.isEmpty() && !status.isEmpty() ? statusColor : DIM, false);
    }

    private void drawDialog(GuiGraphics g, int mx, int my) {
        hits.clear();   // solo el diálogo responde
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(0, 0, width, height, 0x90000000);
        int w = 220, h = 72, x = (width - w) / 2, y = (height - h) / 2;
        g.fill(x, y, x + w, y + h, 0xF0181820);
        g.fill(x, y, x + w, y + 1, ACCENT);
        g.drawString(font, tr("rename".equals(dlg) ? "rename_title" : "save_title"), x + 8, y + 7, TEXT, false);
        nameBox.render(g, mx, my, 0);
        button(g, x + w - 8 - 60, y + h - 20, 60, tr("ok"), GOOD, this::confirmDialog, mx, my);
        button(g, x + w - 8 - 124, y + h - 20, 60, tr("cancel"), DIM, this::closeDialog, mx, my);
        g.pose().popPose();
    }

    private void button(GuiGraphics g, int x, int y, int w, String label, int color, Runnable r, int mx, int my) {
        boolean hov = in(mx, my, x, y, w, 14);
        g.fill(x, y, x + w, y + 14, hov ? 0xA0303040 : 0x90202028);
        g.fill(x, y + 13, x + w, y + 14, hov ? color : LINE);
        g.drawCenteredString(font, font.plainSubstrByWidth(label, w - 4), x + w / 2, y + 3, color);
        hits.add(new Hit(x, y, w, 14, r, null));
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) { return mx >= x && my >= y && mx < x + w && my < y + h; }

    // ---------- acciones ----------
    private void setVisible(boolean on) {
        refreshView();
        for (Item it : view) {
            if (!on) sel.remove(it);
            else sel.putIfAbsent(it, LuckyPool.defaultLucky(it));
        }
        edited();
    }

    private static JsonObject named(String a, String k, String v) {
        JsonObject o = action(a);
        o.addProperty(k, v);
        return o;
    }

    private String unique(String base) {
        if (!presets.containsKey(base)) return base;
        for (int i = 2; ; i++) if (!presets.containsKey(base + " (" + i + ")")) return base + " (" + i + ")";
    }

    private void openDialog(String mode, String from, String value) {
        dlg = mode;
        dlgFrom = from;
        if (nameBox != null) removeWidget(nameBox);
        int w = 220, x = (width - w) / 2, y = (height - 72) / 2;
        nameBox = new EditBox(font, x + 8, y + 25, w - 16, 16, Component.literal(""));
        nameBox.setMaxLength(40);
        nameBox.setValue(value);
        addWidget(nameBox);
        setFocused(nameBox);
        nameBox.setFocused(true);
    }

    private void closeDialog() {
        dlg = null;
        if (nameBox != null) removeWidget(nameBox);
        nameBox = null;
        setFocused(search);
    }

    private void confirmDialog() {
        String n = LuckyPool.safe(nameBox.getValue());
        if (n.isEmpty()) return;
        if ("rename".equals(dlg)) {
            if (!n.equals(dlgFrom)) {
                JsonObject o = named("preset_rename", "from", dlgFrom);
                o.addProperty("to", n);
                send(o);
            }
        } else {
            JsonObject o = named("preset_save", "name", n);
            o.add("pool", LuckyPool.Pool.compact(sel).toJson());
            send(o);
        }
        closeDialog();
    }

    // ---------- entrada ----------
    private int cellAt(double mx, double my) {
        if (!in(mx, my, gx + 2, gy + 2, cols * CELL, gh - 4)) return -1;
        int c = (int) (mx - gx - 2) / CELL, r = (int) (my - gy - 2) / CELL;
        int i = (r + scroll) * cols + c;
        return c < cols && i < view.size() ? i : -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (dlg != null) {
            if (nameBox.mouseClicked(mx, my, button)) return true;
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (in(mx, my, h.x, h.y, h.w, h.h) && button == 0) { h.left.run(); return true; }
            }
            return true;
        }
        if (st == St.OK && sel != null) {
            int ci = cellAt(mx, my);
            if (ci >= 0) {
                Item it = view.get(ci);
                if (button == 0 || button == 1) {
                    // izquierdo = lucky (verde), derecho = unlucky (rojo); repetir la misma categoría lo desmarca
                    dragTo = button == 0;
                    dragRemove = dragTo.equals(sel.get(it));
                    dragging = true;
                    dragged.clear();
                    paint(it);
                }
                return true;
            }
        }
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (!in(mx, my, h.x, h.y, h.w, h.h)) continue;
            if (button == 0 && h.left != null) { h.left.run(); return true; }
            if (button == 1 && h.right != null) { h.right.run(); return true; }
        }
        if (button == 0) confirmDel = null;
        return super.mouseClicked(mx, my, button);
    }

    private void paint(Item it) {
        if (!dragged.add(it)) return;
        if (dragRemove) sel.remove(it);
        else sel.put(it, dragTo);
        edited();
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging && dlg == null) {
            int ci = cellAt(mx, my);
            if (ci >= 0) paint(view.get(ci));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        dragged.clear();
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (dlg != null) return true;
        if (in(mx, my, px0, py0, pw, ph)) pScroll -= (int) Math.signum(sy);
        else if (in(mx, my, gx, gy, gw, gh)) scroll -= (int) Math.signum(sy) * 2;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (dlg != null) {
            if (key == 256) { closeDialog(); return true; }
            if (key == 257 || key == 335) { confirmDialog(); return true; }
            return nameBox.keyPressed(key, scan, mods) || true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (dlg != null) return nameBox.charTyped(c, mods);
        return super.charTyped(c, mods);
    }
}
