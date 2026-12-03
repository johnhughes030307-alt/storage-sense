package com.storagesense.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/**
 * The central terminal: headline numbers, a search box, and tabs for
 * Items, History, Chests and Settings. Opened with K.
 */
final class DashboardScreen extends Screen {

    private enum Tab { ITEMS, HISTORY, CHESTS, SETTINGS }

    /** One line in the list with up to two extra buttons. */
    private record Row(String text, Runnable main, String b1, Runnable a1, String b2, Runnable a2) {}

    private static final int ROWS = 8;
    private static Tab tab = Tab.ITEMS;
    private static String query = "";

    private final List<Row> rows = new ArrayList<>();
    private final Button[] mainButtons = new Button[ROWS];
    private final Button[] b1Buttons = new Button[ROWS];
    private final Button[] b2Buttons = new Button[ROWS];
    private Button pageLabel;
    private int page = 0;

    DashboardScreen() {
        super(Component.literal("Storage Dashboard"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int w = Math.min(400, this.width - 20);
        int left = cx - w / 2;
        int y = 6;

        for (String line : Overview.headline()) {
            addRenderableWidget(new StringWidget(left, y, w, 10, Component.literal(line), this.font));
            y += 11;
        }
        y += 3;

        EditBox search = new EditBox(this.font, left, y, w, 18, Component.literal("Search"));
        search.setValue(query);
        search.setHint(Component.literal("Search items, categories (e.g. wood, ores, food)..."));
        search.setResponder(text -> {
            query = text;
            page = 0;
            refresh();
        });
        addRenderableWidget(search);
        setInitialFocus(search);
        y += 22;

        int tw = (w - 9) / 4;
        tabButton(Tab.ITEMS, "Items", left, y, tw);
        tabButton(Tab.HISTORY, "History", left + (tw + 3), y, tw);
        tabButton(Tab.CHESTS, "Chests", left + (tw + 3) * 2, y, tw);
        tabButton(Tab.SETTINGS, "Settings", left + (tw + 3) * 3, y, tw);
        y += 24;

        int smallW = 56;
        int mainW = w - (smallW + 3) * 2;
        for (int i = 0; i < ROWS; i++) {
            final int idx = i;
            mainButtons[i] = addRenderableWidget(Button.builder(Component.empty(), b -> run(idx, 0))
                    .bounds(left, y, mainW, 18).build());
            b1Buttons[i] = addRenderableWidget(Button.builder(Component.empty(), b -> run(idx, 1))
                    .bounds(left + mainW + 3, y, smallW, 18).build());
            b2Buttons[i] = addRenderableWidget(Button.builder(Component.empty(), b -> run(idx, 2))
                    .bounds(left + mainW + 3 + smallW + 3, y, smallW, 18).build());
            y += 20;
        }
        y += 2;

        addRenderableWidget(Button.builder(Component.literal("<"), b -> { if (page > 0) { page--; refresh(); } })
                .bounds(left, y, 30, 18).build());
        pageLabel = addRenderableWidget(Button.builder(Component.empty(), b -> {}).bounds(left + 33, y, 80, 18).build());
        pageLabel.active = false;
        addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; refresh(); })
                .bounds(left + 116, y, 30, 18).build());

        int bw = (w - 150 - 9) / 3;
        int bx = left + 150;
        addRenderableWidget(Button.builder(Component.literal("Full Chests"), b -> {
            List<StorageData.ChestRecord> full = new ArrayList<>();
            for (StorageData.ChestRecord r : StorageData.store().chests.values()) if (r.fill() >= 0.9F) full.add(r);
            StorageHud.locate(full, "Nearly full chests", true);
            onClose();
        }).bounds(bx, y, bw, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Death Point"), b -> {
            StorageData.DeathPoint d = StorageData.store().death;
            if (d != null) {
                StorageHud.locatePoint(d.dim, d.x, d.y, d.z, "Where you died");
                onClose();
            } else {
                StorageHud.toast("No death point saved yet", 0xFF9FB4D0);
            }
        }).bounds(bx + bw + 3, y, bw, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(bx + (bw + 3) * 2, y, bw, 18).build());

        refresh();
    }

    private void tabButton(Tab t, String name, int x, int y, int w) {
        addRenderableWidget(Button.builder(Component.literal(tab == t ? "§a" + name : name), b -> {
            tab = t;
            page = 0;
            rebuildWidgets();
        }).bounds(x, y, w, 20).build());
    }

    private void run(int index, int which) {
        int i = page * ROWS + index;
        if (i >= rows.size()) return;
        Row r = rows.get(i);
        Runnable action = which == 0 ? r.main() : which == 1 ? r.a1() : r.a2();
        if (action != null) action.run();
    }

    private void refresh() {
        rows.clear();
        switch (tab) {
            case ITEMS -> buildItems();
            case HISTORY -> buildHistory();
            case CHESTS -> buildChests();
            case SETTINGS -> buildSettings();
        }
        int pages = Math.max(1, (rows.size() + ROWS - 1) / ROWS);
        if (page >= pages) page = pages - 1;
        for (int i = 0; i < ROWS; i++) {
            int idx = page * ROWS + i;
            boolean has = idx < rows.size();
            Row r = has ? rows.get(idx) : null;
            mainButtons[i].visible = has;
            b1Buttons[i].visible = has && r.b1() != null;
            b2Buttons[i].visible = has && r.b2() != null;
            if (has) {
                mainButtons[i].setMessage(Component.literal(r.text()));
                if (r.b1() != null) b1Buttons[i].setMessage(Component.literal(r.b1()));
                if (r.b2() != null) b2Buttons[i].setMessage(Component.literal(r.b2()));
            }
        }
        pageLabel.setMessage(Component.literal((page + 1) + " / " + pages));
    }

    private boolean matches(String id) {
        if (query.isBlank()) return true;
        String q = query.toLowerCase(Locale.ROOT).trim();
        return id.toLowerCase(Locale.ROOT).contains(q.replace(' ', '_'))
                || StorageData.name(id).toLowerCase(Locale.ROOT).contains(q)
                || Categories.of(id).toLowerCase(Locale.ROOT).contains(q);
    }

    // ------------------------------------------------------------------ tabs

    private void buildItems() {
        Map<String, Integer> totals = Overview.storageTotals();
        Map<String, Integer> carried = Overview.carried();
        for (String id : carried.keySet()) totals.putIfAbsent(id, 0);
        List<Map.Entry<String, Integer>> list = new ArrayList<>(totals.entrySet());
        list.removeIf(e -> !matches(e.getKey()));
        list.sort((a, b) -> b.getValue() - a.getValue());
        for (Map.Entry<String, Integer> e : list) {
            String id = e.getKey();
            int chests = Overview.chestsWith(id).size();
            int carrying = carried.getOrDefault(id, 0);
            String text = String.format("%,d  %s", e.getValue(), StorageData.name(id))
                    + (chests > 0 ? "  (" + chests + (chests == 1 ? " chest)" : " chests)") : "")
                    + (carrying > 0 ? "  +" + carrying + " on you" : "");
            Integer min = StorageData.store().watch.get(id);
            rows.add(new Row(text,
                    () -> locate(id),
                    "Find", () -> locate(id),
                    min == null ? "Watch" : "Min " + min, () -> cycleWatch(id)));
        }
        if (rows.isEmpty()) {
            rows.add(new Row(StorageData.store().chests.isEmpty()
                    ? "Open your chests once and they'll show up here"
                    : "Nothing matches \"" + query + "\"", null, null, null, null, null));
        }
    }

    private void buildHistory() {
        LocalPlayer p = this.minecraft.player;
        long now = System.currentTimeMillis();
        for (StorageData.HistoryEntry h : StorageData.store().history) {
            if (!matches(h.item)) continue;
            StorageData.ChestRecord rec = StorageData.store().chests.get(h.chest);
            String where = rec != null ? rec.displayName() : "a chest";
            String text = (h.delta > 0 ? "§a+" + h.delta : "§c" + h.delta) + "§r " + StorageData.name(h.item)
                    + (h.delta > 0 ? " → " : " ← ") + where + "  §7" + ago(now - h.time);
            rows.add(new Row(text, null,
                    rec != null ? "Find" : null,
                    rec != null ? () -> { StorageHud.locate(List.of(rec), rec.displayName(), false); onClose(); } : null,
                    null, null));
        }
        if (rows.isEmpty()) rows.add(new Row("Nothing yet: put items in or take them out of a chest", null, null, null, null, null));
    }

    private void buildChests() {
        List<StorageData.ChestRecord> list = new ArrayList<>(StorageData.store().chests.values());
        LocalPlayer p = this.minecraft.player;
        if (p != null) list.sort((a, b) -> Double.compare(Overview.dist2(p, a), Overview.dist2(p, b)));
        for (StorageData.ChestRecord r : list) {
            if (!query.isBlank()) {
                boolean hit = r.displayName().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
                for (String id : r.items.keySet()) if (matches(id)) hit = true;
                if (!hit) continue;
            }
            String dist = "ender".equals(r.dim) || p == null ? "" :
                    "  " + Math.round(Math.sqrt(Overview.dist2(p, r))) + "m " + StorageHud.compassTo(p, r);
            String text = r.displayName() + "  " + Math.round(r.fill() * 100) + "% full" + dist;
            rows.add(new Row(text,
                    () -> { StorageHud.locate(List.of(r), r.displayName(), false); onClose(); },
                    "Label", () -> this.minecraft.gui.setScreen(new LabelScreen(r, this)),
                    "Forget", () -> {
                        StorageData.store().chests.remove(r.key());
                        StorageData.save();
                        refresh();
                    }));
        }
        if (rows.isEmpty()) rows.add(new Row("No chests remembered yet", null, null, null, null, null));
    }

    private void buildSettings() {
        Settings s = Settings.get();
        toggleRow("Refill hotbar when a stack runs out", () -> s.refillHotbar, v -> s.refillHotbar = v);
        toggleRow("Sort / Deposit buttons on chests", () -> s.chestButtons, v -> s.chestButtons = v);
        toggleRow("Chest info when you look at a chest", () -> s.lookTooltip, v -> s.lookTooltip = v);
        toggleRow("Low supply warnings", () -> s.lowSupplyWarnings, v -> s.lowSupplyWarnings = v);
        toggleRow("New item discovered pop-ups", () -> s.discoveryToasts, v -> s.discoveryToasts = v);
        toggleRow("Tool about to break alerts", () -> s.durabilityAlerts, v -> s.durabilityAlerts = v);
        rows.add(new Row("Clear all history for this server", null, "Clear", () -> {
            StorageData.store().history.clear();
            StorageData.save();
            StorageHud.toast("History cleared", 0xFF5FD4A0);
        }, null, null));
    }

    private void toggleRow(String name, java.util.function.BooleanSupplier get, java.util.function.Consumer<Boolean> set) {
        rows.add(new Row(name + ": " + (get.getAsBoolean() ? "§aON" : "§cOFF"),
                () -> {
                    set.accept(!get.getAsBoolean());
                    Settings.save();
                    refresh();
                }, null, null, null, null));
    }

    // --------------------------------------------------------------- actions

    private void locate(String id) {
        List<StorageData.ChestRecord> chests = Overview.chestsWith(id);
        if (chests.isEmpty()) {
            StorageHud.toast(StorageData.name(id) + " isn't in any remembered chest", 0xFF9FB4D0);
            return;
        }
        List<String> recent = StorageData.store().recentSearches;
        recent.remove(id);
        recent.add(0, id);
        while (recent.size() > 20) recent.remove(recent.size() - 1);
        StorageData.save();
        StorageHud.locate(chests, StorageData.name(id), false);
        onClose();
    }

    private void cycleWatch(String id) {
        Map<String, Integer> watch = StorageData.store().watch;
        Integer now = watch.get(id);
        int[] steps = {16, 64, 256, 1024};
        if (now == null) {
            watch.put(id, steps[0]);
        } else {
            int next = -1;
            for (int i = 0; i < steps.length - 1; i++) if (steps[i] == now) next = steps[i + 1];
            if (next < 0) watch.remove(id); else watch.put(id, next);
        }
        StorageData.save();
        refresh();
    }

    private static String ago(long ms) {
        long m = ms / 60000;
        if (m < 1) return "just now";
        if (m < 60) return m + "m ago";
        long h = m / 60;
        if (h < 48) return h + "h ago";
        return (h / 24) + "d ago";
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
