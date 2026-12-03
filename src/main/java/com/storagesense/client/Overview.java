package com.storagesense.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/** Totals worked out from every remembered chest (and what you're carrying). */
final class Overview {
    private Overview() {}

    /** Item id -> total in storage. */
    static Map<String, Integer> storageTotals() {
        Map<String, Integer> totals = new LinkedHashMap<>();
        for (StorageData.ChestRecord rec : StorageData.store().chests.values()) {
            for (Map.Entry<String, Integer> e : rec.items.entrySet()) totals.merge(e.getKey(), e.getValue(), Integer::sum);
        }
        return totals;
    }

    /** Item id -> total you're carrying (including inside shulkers). */
    static Map<String, Integer> carried() {
        Map<String, Integer> out = new LinkedHashMap<>();
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return out;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.isEmpty()) ChestWatcher.add(out, st);
        }
        return out;
    }

    /** Chests that hold an item, nearest first. */
    static List<StorageData.ChestRecord> chestsWith(String itemId) {
        List<StorageData.ChestRecord> out = new ArrayList<>();
        for (StorageData.ChestRecord rec : StorageData.store().chests.values()) {
            if (rec.items.containsKey(itemId)) out.add(rec);
        }
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) {
            out.sort((a, b) -> Double.compare(dist2(p, a), dist2(p, b)));
        }
        return out;
    }

    static double dist2(LocalPlayer p, StorageData.ChestRecord r) {
        if ("ender".equals(r.dim)) return Double.MAX_VALUE;
        double dx = r.x + 0.5 - p.getX();
        double dy = r.y + 0.5 - p.getY();
        double dz = r.z + 0.5 - p.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    /** Watched items below their minimum: id -> have. */
    static Map<String, Integer> lowSupplies() {
        Map<String, Integer> totals = storageTotals();
        Map<String, Integer> carried = carried();
        Map<String, Integer> low = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> w : StorageData.store().watch.entrySet()) {
            int have = totals.getOrDefault(w.getKey(), 0) + carried.getOrDefault(w.getKey(), 0);
            if (have < w.getValue()) low.put(w.getKey(), have);
        }
        return low;
    }

    /** The dashboard's headline numbers. */
    static String[] headline() {
        StorageData.ServerStore s = StorageData.store();
        Map<String, Integer> totals = storageTotals();
        long total = 0;
        for (int v : totals.values()) total += v;
        int slots = 0;
        int used = 0;
        int nearlyFull = 0;
        for (StorageData.ChestRecord r : s.chests.values()) {
            slots += r.slots;
            used += r.usedSlots;
            if (r.slots > 0 && r.fill() >= 0.9F) nearlyFull++;
        }
        int capacity = slots == 0 ? 0 : Math.round(used * 100F / slots);
        int found = StorageData.collection().discovered.size();
        int all = net.minecraft.core.registries.BuiltInRegistries.ITEM.size();
        return new String[]{
                String.format("%,d items  •  %,d types  •  %d chests", total, totals.size(), s.chests.size()),
                "Capacity " + capacity + "% (" + (slots - used) + " empty slots)  •  Nearly full: " + nearlyFull
                        + "  •  Low supplies: " + lowSupplies().size(),
                "Collection: " + found + "/" + all + " items (" + (all == 0 ? 0 : found * 100 / all) + "%)"
        };
    }
}
