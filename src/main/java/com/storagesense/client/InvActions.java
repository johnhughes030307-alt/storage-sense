package com.storagesense.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Inventory actions that run only when you press a button, using the same
 * clicks you could make yourself: sort, merge stacks, deposit, take all,
 * and hotbar refill.
 */
final class InvActions {
    private InvActions() {}

    // Hotbar refill memory.
    private static int lastSelected = -1;
    private static String lastItem = "";
    private static int lastCount = 0;

    private static void click(Minecraft mc, AbstractContainerMenu menu, int slot, int button, ContainerInput type) {
        if (mc.gameMode == null || mc.player == null) return;
        mc.gameMode.handleContainerInput(menu.containerId, slot, button, type, mc.player);
    }

    private static List<Slot> containerSlots(AbstractContainerMenu menu) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : menu.slots) if (!(s.container instanceof Inventory)) out.add(s);
        return out;
    }

    /** Your main inventory (not hotbar, armor or offhand) inside this menu. */
    private static List<Slot> mainInventorySlots(AbstractContainerMenu menu) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : menu.slots) {
            if (s.container instanceof Inventory) {
                int i = s.getContainerSlot();
                if (i >= 9 && i <= 35) out.add(s);
            }
        }
        return out;
    }

    /** Sort order: category, then name, then biggest stacks first. */
    static final Comparator<ItemStack> ORDER = Comparator
            .comparingInt((ItemStack s) -> Categories.rank(Categories.of(ChestWatcher.itemId(s))))
            .thenComparing(s -> ChestWatcher.itemId(s))
            .thenComparing(s -> s.getHoverName().getString())
            .thenComparing((ItemStack s) -> -s.getCount());

    /** Merge half-full stacks, then sort. */
    static void sortContainer(Minecraft mc, AbstractContainerMenu menu) {
        sortSlots(mc, menu, containerSlots(menu));
    }

    static void sortInventory(Minecraft mc, AbstractContainerMenu menu) {
        sortSlots(mc, menu, mainInventorySlots(menu));
    }

    static void mergeStacks(Minecraft mc, AbstractContainerMenu menu, List<Slot> slots) {
        for (int i = 0; i < slots.size(); i++) {
            Slot a = slots.get(i);
            ItemStack sa = a.getItem();
            if (sa.isEmpty() || sa.getCount() >= sa.getMaxStackSize()) continue;
            for (int j = i + 1; j < slots.size(); j++) {
                Slot b = slots.get(j);
                ItemStack sb = b.getItem();
                if (sb.isEmpty() || !ItemStack.isSameItemSameComponents(sa, sb)) continue;
                click(mc, menu, b.index, 0, ContainerInput.PICKUP);
                click(mc, menu, a.index, 0, ContainerInput.PICKUP);
                click(mc, menu, b.index, 0, ContainerInput.PICKUP);
                sa = a.getItem();
                if (sa.getCount() >= sa.getMaxStackSize()) break;
            }
        }
    }

    private static void sortSlots(Minecraft mc, AbstractContainerMenu menu, List<Slot> slots) {
        if (slots.isEmpty()) return;
        mergeStacks(mc, menu, slots);

        List<ItemStack> wanted = new ArrayList<>();
        for (Slot s : slots) if (!s.getItem().isEmpty()) wanted.add(s.getItem().copy());
        wanted.sort(ORDER);

        for (int i = 0; i < wanted.size(); i++) {
            ItemStack want = wanted.get(i);
            Slot target = slots.get(i);
            ItemStack here = target.getItem();
            if (!here.isEmpty() && ItemStack.isSameItemSameComponents(here, want) && here.getCount() == want.getCount()) {
                continue;
            }
            // Find where that stack is now (after earlier moves).
            Slot from = null;
            for (int j = i + 1; j < slots.size(); j++) {
                ItemStack sj = slots.get(j).getItem();
                if (!sj.isEmpty() && ItemStack.isSameItemSameComponents(sj, want) && sj.getCount() == want.getCount()) {
                    from = slots.get(j);
                    break;
                }
            }
            if (from == null) continue;
            if (!here.isEmpty() && ItemStack.isSameItemSameComponents(here, want)) continue; // would merge, leave it
            click(mc, menu, from.index, 0, ContainerInput.PICKUP);   // pick up the stack we want
            click(mc, menu, target.index, 0, ContainerInput.PICKUP); // drop it here (swaps if something's here)
            if (!menu.getCarried().isEmpty()) {
                click(mc, menu, from.index, 0, ContainerInput.PICKUP); // put the swapped stack where ours was
            }
        }
    }

    /** Shift-click every item in your main inventory that this chest already has. */
    static int depositMatching(Minecraft mc, AbstractContainerMenu menu) {
        Set<String> inChest = new HashSet<>();
        for (Slot s : containerSlots(menu)) if (!s.getItem().isEmpty()) inChest.add(ChestWatcher.itemId(s.getItem()));
        int moved = 0;
        for (Slot s : mainInventorySlots(menu)) {
            ItemStack st = s.getItem();
            if (!st.isEmpty() && inChest.contains(ChestWatcher.itemId(st))) {
                click(mc, menu, s.index, 0, ContainerInput.QUICK_MOVE);
                moved++;
            }
        }
        return moved;
    }

    /** Shift-click your whole main inventory (hotbar stays). */
    static void depositAll(Minecraft mc, AbstractContainerMenu menu) {
        for (Slot s : mainInventorySlots(menu)) {
            if (!s.getItem().isEmpty()) click(mc, menu, s.index, 0, ContainerInput.QUICK_MOVE);
        }
    }

    /** Shift-click everything out of the chest. */
    static void takeAll(Minecraft mc, AbstractContainerMenu menu) {
        for (Slot s : containerSlots(menu)) {
            if (!s.getItem().isEmpty()) click(mc, menu, s.index, 0, ContainerInput.QUICK_MOVE);
        }
    }

    /**
     * Hotbar refill: when the stack in your hand runs out, swap in the
     * same item from your inventory, like you'd do by hand.
     */
    static void refillTick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) return;
        Inventory inv = player.getInventory();
        int sel = inv.getSelectedSlot();
        ItemStack held = inv.getItem(sel);

        if (sel == lastSelected && held.isEmpty() && lastCount == 1 && !lastItem.isEmpty()) {
            for (int i = 9; i <= 35; i++) {
                ItemStack st = inv.getItem(i);
                if (!st.isEmpty() && ChestWatcher.itemId(st).equals(lastItem)) {
                    // Inventory slot i is menu slot i in your own inventory screen.
                    mc.gameMode.handleContainerInput(player.inventoryMenu.containerId, i, sel, ContainerInput.SWAP, player);
                    break;
                }
            }
        }
        lastSelected = sel;
        ItemStack now = inv.getItem(sel);
        lastItem = now.isEmpty() ? "" : ChestWatcher.itemId(now);
        lastCount = now.getCount();
    }
}
package com.storagesense.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Inventory actions that run only when you press a button, using the same
 * clicks you could make yourself: sort, merge stacks, deposit, take all,
 * and hotbar refill.
 */
final class InvActions {
    private InvActions() {}

    // Hotbar refill memory.
    private static int lastSelected = -1;
    private static String lastItem = "";
    private static int lastCount = 0;

    private static void click(Minecraft mc, AbstractContainerMenu menu, int slot, int button, ClickType type) {
        if (mc.gameMode == null || mc.player == null) return;
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, button, type, mc.player);
    }

    private static List<Slot> containerSlots(AbstractContainerMenu menu) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : menu.slots) if (!(s.container instanceof Inventory)) out.add(s);
        return out;
    }

    /** Your main inventory (not hotbar, armor or offhand) inside this menu. */
    private static List<Slot> mainInventorySlots(AbstractContainerMenu menu) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : menu.slots) {
            if (s.container instanceof Inventory) {
                int i = s.getContainerSlot();
                if (i >= 9 && i <= 35) out.add(s);
            }
        }
        return out;
    }

    /** Sort order: category, then name, then biggest stacks first. */
    static final Comparator<ItemStack> ORDER = Comparator
            .comparingInt((ItemStack s) -> Categories.rank(Categories.of(ChestWatcher.itemId(s))))
            .thenComparing(s -> ChestWatcher.itemId(s))
            .thenComparing(s -> s.getHoverName().getString())
            .thenComparing((ItemStack s) -> -s.getCount());

    /** Merge half-full stacks, then sort. */
    static void sortContainer(Minecraft mc, AbstractContainerMenu menu) {
        sortSlots(mc, menu, containerSlots(menu));
    }

    static void sortInventory(Minecraft mc, AbstractContainerMenu menu) {
        sortSlots(mc, menu, mainInventorySlots(menu));
    }

    static void mergeStacks(Minecraft mc, AbstractContainerMenu menu, List<Slot> slots) {
        for (int i = 0; i < slots.size(); i++) {
            Slot a = slots.get(i);
            ItemStack sa = a.getItem();
            if (sa.isEmpty() || sa.getCount() >= sa.getMaxStackSize()) continue;
            for (int j = i + 1; j < slots.size(); j++) {
                Slot b = slots.get(j);
                ItemStack sb = b.getItem();
                if (sb.isEmpty() || !ItemStack.isSameItemSameComponents(sa, sb)) continue;
                click(mc, menu, b.index, 0, ClickType.PICKUP);
                click(mc, menu, a.index, 0, ClickType.PICKUP);
                click(mc, menu, b.index, 0, ClickType.PICKUP);
                sa = a.getItem();
                if (sa.getCount() >= sa.getMaxStackSize()) break;
            }
        }
    }

    private static void sortSlots(Minecraft mc, AbstractContainerMenu menu, List<Slot> slots) {
        if (slots.isEmpty()) return;
        mergeStacks(mc, menu, slots);

        List<ItemStack> wanted = new ArrayList<>();
        for (Slot s : slots) if (!s.getItem().isEmpty()) wanted.add(s.getItem().copy());
        wanted.sort(ORDER);

        for (int i = 0; i < wanted.size(); i++) {
            ItemStack want = wanted.get(i);
            Slot target = slots.get(i);
            ItemStack here = target.getItem();
            if (!here.isEmpty() && ItemStack.isSameItemSameComponents(here, want) && here.getCount() == want.getCount()) {
                continue;
            }
            // Find where that stack is now (after earlier moves).
            Slot from = null;
            for (int j = i + 1; j < slots.size(); j++) {
                ItemStack sj = slots.get(j).getItem();
                if (!sj.isEmpty() && ItemStack.isSameItemSameComponents(sj, want) && sj.getCount() == want.getCount()) {
                    from = slots.get(j);
                    break;
                }
            }
            if (from == null) continue;
            if (!here.isEmpty() && ItemStack.isSameItemSameComponents(here, want)) continue; // would merge, leave it
            click(mc, menu, from.index, 0, ClickType.PICKUP);   // pick up the stack we want
            click(mc, menu, target.index, 0, ClickType.PICKUP); // drop it here (swaps if something's here)
            if (!menu.getCarried().isEmpty()) {
                click(mc, menu, from.index, 0, ClickType.PICKUP); // put the swapped stack where ours was
            }
        }
    }

    /** Shift-click every item in your main inventory that this chest already has. */
    static int depositMatching(Minecraft mc, AbstractContainerMenu menu) {
        Set<String> inChest = new HashSet<>();
        for (Slot s : containerSlots(menu)) if (!s.getItem().isEmpty()) inChest.add(ChestWatcher.itemId(s.getItem()));
        int moved = 0;
        for (Slot s : mainInventorySlots(menu)) {
            ItemStack st = s.getItem();
            if (!st.isEmpty() && inChest.contains(ChestWatcher.itemId(st))) {
                click(mc, menu, s.index, 0, ClickType.QUICK_MOVE);
                moved++;
            }
        }
        return moved;
    }

    /** Shift-click your whole main inventory (hotbar stays). */
    static void depositAll(Minecraft mc, AbstractContainerMenu menu) {
        for (Slot s : mainInventorySlots(menu)) {
            if (!s.getItem().isEmpty()) click(mc, menu, s.index, 0, ClickType.QUICK_MOVE);
        }
    }

    /** Shift-click everything out of the chest. */
    static void takeAll(Minecraft mc, AbstractContainerMenu menu) {
        for (Slot s : containerSlots(menu)) {
            if (!s.getItem().isEmpty()) click(mc, menu, s.index, 0, ClickType.QUICK_MOVE);
        }
    }

    /**
     * Hotbar refill: when the stack in your hand runs out, swap in the
     * same item from your inventory, like you'd do by hand.
     */
    static void refillTick(Minecraft mc) {
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) return;
        Inventory inv = player.getInventory();
        int sel = inv.getSelectedSlot();
        ItemStack held = inv.getItem(sel);

        if (sel == lastSelected && held.isEmpty() && lastCount == 1 && !lastItem.isEmpty()) {
            for (int i = 9; i <= 35; i++) {
                ItemStack st = inv.getItem(i);
                if (!st.isEmpty() && ChestWatcher.itemId(st).equals(lastItem)) {
                    // Inventory slot i is menu slot i in your own inventory screen.
                    mc.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, i, sel, ClickType.SWAP, player);
                    break;
                }
            }
        }
        lastSelected = sel;
        ItemStack now = inv.getItem(sel);
        lastItem = now.isEmpty() ? "" : ChestWatcher.itemId(now);
        lastCount = now.getCount();
    }
}
