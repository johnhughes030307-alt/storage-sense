package com.storagesense.client;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * Remembers what's inside every container you open. The game only tells
 * your client what a chest holds while you have it open, so that's when
 * Storage Sense reads it. When you close it, the difference is saved as
 * history (what you put in or took out).
 */
final class ChestWatcher {
    private ChestWatcher() {}

    /** Set when you right-click a storage block; matched to the screen that opens next. */
    static BlockPos pendingPos;
    static String pendingBlock = "";
    static String pendingDim = "";
    static long pendingTime;

    private static AbstractContainerScreen<?> current;
    private static StorageData.ChestRecord currentRecord;
    private static Map<String, Integer> openedWith;

    static boolean isStorageBlock(String blockId) {
        String p = blockId.contains(":") ? blockId.substring(blockId.indexOf(':') + 1) : blockId;
        return p.contains("chest") || p.contains("barrel") || p.contains("shulker_box")
                || p.equals("hopper") || p.equals("dropper") || p.equals("dispenser") || p.contains("crafter");
    }

    static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** Called every tick: keep the record up to date while the chest is open. */
    static void tick(Minecraft mc) {
        if (current != null && currentRecord != null) read(current.getMenu(), currentRecord);
    }

    static AbstractContainerScreen<?> openScreen() {
        return current;
    }

    static StorageData.ChestRecord openRecord() {
        return currentRecord;
    }

    /** A container screen just opened (or was resized). */
    static void opened(AbstractContainerScreen<?> screen) {
        if (screen == current) return;
        finish();
        start(screen);
    }

    /** A container screen closed. */
    static void closed(AbstractContainerScreen<?> screen) {
        if (screen == current) finish();
    }

    private static void start(AbstractContainerScreen<?> screen) {
        current = screen;
        currentRecord = null;
        if (pendingPos == null || System.currentTimeMillis() - pendingTime > 4000) return;
        if (countContainerSlots(screen.getMenu()) == 0) return;

        StorageData.ServerStore store = StorageData.store();
        boolean ender = pendingBlock.endsWith("ender_chest");
        String key = ender ? "ender" : StorageData.keyOf(pendingDim, pendingPos.getX(), pendingPos.getY(), pendingPos.getZ());
        StorageData.ChestRecord rec = store.chests.get(key);
        if (rec == null) {
            rec = new StorageData.ChestRecord();
            rec.dim = ender ? "ender" : pendingDim;
            rec.x = pendingPos.getX();
            rec.y = pendingPos.getY();
            rec.z = pendingPos.getZ();
            rec.block = pendingBlock;
            store.chests.put(key, rec);
        }
        rec.opens++;
        currentRecord = rec;
        read(screen.getMenu(), rec);
        openedWith = new HashMap<>(rec.items);
        pendingPos = null;
    }

    private static int countContainerSlots(AbstractContainerMenu menu) {
        int n = 0;
        for (Slot s : menu.slots) if (!(s.container instanceof Inventory)) n++;
        return n;
    }

    /** Copy the container's slots (not your own inventory) into the record. */
    private static void read(AbstractContainerMenu menu, StorageData.ChestRecord rec) {
        Map<String, Integer> items = new LinkedHashMap<>();
        int slots = 0;
        int used = 0;
        for (Slot s : menu.slots) {
            if (s.container instanceof Inventory) continue;
            slots++;
            ItemStack stack = s.getItem();
            if (stack.isEmpty()) continue;
            used++;
            add(items, stack);
        }
        rec.items = items;
        rec.slots = slots;
        rec.usedSlots = used;
        rec.lastSeen = System.currentTimeMillis();
    }

    /** Count an item, and anything packed inside it (shulker boxes, bundles). */
    static void add(Map<String, Integer> items, ItemStack stack) {
        String id = itemId(stack);
        items.merge(id, stack.getCount(), Integer::sum);
        StorageData.NAMES.putIfAbsent(id, stack.getItem().getDefaultInstance().getHoverName().getString());
        ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
        if (inside != null) {
            for (ItemStack in : (Iterable<ItemStack>) inside.nonEmptyItemCopyStream()::iterator) {
                String inId = itemId(in);
                items.merge(inId, in.getCount(), Integer::sum);
                StorageData.NAMES.putIfAbsent(inId, in.getItem().getDefaultInstance().getHoverName().getString());
            }
        }
    }

    /** Save the difference as history when the chest closes. */
    private static void finish() {
        if (currentRecord != null && openedWith != null) {
            StorageData.ServerStore store = StorageData.store();
            Map<String, Integer> now = currentRecord.items;
            java.util.Set<String> all = new java.util.HashSet<>(openedWith.keySet());
            all.addAll(now.keySet());
            for (String id : all) {
                int delta = now.getOrDefault(id, 0) - openedWith.getOrDefault(id, 0);
                if (delta == 0) continue;
                StorageData.HistoryEntry h = new StorageData.HistoryEntry();
                h.time = System.currentTimeMillis();
                h.chest = currentRecord.key();
                h.item = id;
                h.delta = delta;
                store.history.add(0, h);
            }
            while (store.history.size() > 1000) store.history.remove(store.history.size() - 1);
            StorageData.save();
        }
        current = null;
        currentRecord = null;
        openedWith = null;
    }
}
package com.storagesense.client;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/**
 * Remembers what's inside every container you open. The game only tells
 * your client what a chest holds while you have it open, so that's when
 * Storage Sense reads it. When you close it, the difference is saved as
 * history (what you put in or took out).
 */
final class ChestWatcher {
    private ChestWatcher() {}

    /** Set when you right-click a storage block; matched to the screen that opens next. */
    static BlockPos pendingPos;
    static String pendingBlock = "";
    static String pendingDim = "";
    static long pendingTime;

    private static AbstractContainerScreen<?> current;
    private static StorageData.ChestRecord currentRecord;
    private static Map<String, Integer> openedWith;

    static boolean isStorageBlock(String blockId) {
        String p = blockId.contains(":") ? blockId.substring(blockId.indexOf(':') + 1) : blockId;
        return p.contains("chest") || p.contains("barrel") || p.contains("shulker_box")
                || p.equals("hopper") || p.equals("dropper") || p.equals("dispenser") || p.contains("crafter");
    }

    static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /** Called every tick: keep the record up to date while the chest is open. */
    static void tick(Minecraft mc) {
        if (current != null && currentRecord != null) read(current.getMenu(), currentRecord);
    }

    static AbstractContainerScreen<?> openScreen() {
        return current;
    }

    static StorageData.ChestRecord openRecord() {
        return currentRecord;
    }

    /** A container screen just opened (or was resized). */
    static void opened(AbstractContainerScreen<?> screen) {
        if (screen == current) return;
        finish();
        start(screen);
    }

    /** A container screen closed. */
    static void closed(AbstractContainerScreen<?> screen) {
        if (screen == current) finish();
    }

    private static void start(AbstractContainerScreen<?> screen) {
        current = screen;
        currentRecord = null;
        if (pendingPos == null || System.currentTimeMillis() - pendingTime > 4000) return;
        if (countContainerSlots(screen.getMenu()) == 0) return;

        StorageData.ServerStore store = StorageData.store();
        boolean ender = pendingBlock.endsWith("ender_chest");
        String key = ender ? "ender" : StorageData.keyOf(pendingDim, pendingPos.getX(), pendingPos.getY(), pendingPos.getZ());
        StorageData.ChestRecord rec = store.chests.get(key);
        if (rec == null) {
            rec = new StorageData.ChestRecord();
            rec.dim = ender ? "ender" : pendingDim;
            rec.x = pendingPos.getX();
            rec.y = pendingPos.getY();
            rec.z = pendingPos.getZ();
            rec.block = pendingBlock;
            store.chests.put(key, rec);
        }
        rec.opens++;
        currentRecord = rec;
        read(screen.getMenu(), rec);
        openedWith = new HashMap<>(rec.items);
        pendingPos = null;
    }

    private static int countContainerSlots(AbstractContainerMenu menu) {
        int n = 0;
        for (Slot s : menu.slots) if (!(s.container instanceof Inventory)) n++;
        return n;
    }

    /** Copy the container's slots (not your own inventory) into the record. */
    private static void read(AbstractContainerMenu menu, StorageData.ChestRecord rec) {
        Map<String, Integer> items = new LinkedHashMap<>();
        int slots = 0;
        int used = 0;
        for (Slot s : menu.slots) {
            if (s.container instanceof Inventory) continue;
            slots++;
            ItemStack stack = s.getItem();
            if (stack.isEmpty()) continue;
            used++;
            add(items, stack);
        }
        rec.items = items;
        rec.slots = slots;
        rec.usedSlots = used;
        rec.lastSeen = System.currentTimeMillis();
    }

    /** Count an item, and anything packed inside it (shulker boxes, bundles). */
    static void add(Map<String, Integer> items, ItemStack stack) {
        String id = itemId(stack);
        items.merge(id, stack.getCount(), Integer::sum);
        StorageData.NAMES.putIfAbsent(id, stack.getItem().getDefaultInstance().getHoverName().getString());
        ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
        if (inside != null) {
            for (ItemStack in : inside.nonEmptyItems()) {
                String inId = itemId(in);
                items.merge(inId, in.getCount(), Integer::sum);
                StorageData.NAMES.putIfAbsent(inId, in.getItem().getDefaultInstance().getHoverName().getString());
            }
        }
    }

    /** Save the difference as history when the chest closes. */
    private static void finish() {
        if (currentRecord != null && openedWith != null) {
            StorageData.ServerStore store = StorageData.store();
            Map<String, Integer> now = currentRecord.items;
            java.util.Set<String> all = new java.util.HashSet<>(openedWith.keySet());
            all.addAll(now.keySet());
            for (String id : all) {
                int delta = now.getOrDefault(id, 0) - openedWith.getOrDefault(id, 0);
                if (delta == 0) continue;
                StorageData.HistoryEntry h = new StorageData.HistoryEntry();
                h.time = System.currentTimeMillis();
                h.chest = currentRecord.key();
                h.item = id;
                h.delta = delta;
                store.history.add(0, h);
            }
            while (store.history.size() > 1000) store.history.remove(store.history.size() - 1);
            StorageData.save();
        }
        current = null;
        currentRecord = null;
        openedWith = null;
    }
}
