package com.storagesense.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Storage Sense — smart storage that runs only on your side, so it works on
 * any server. It remembers chests when you open them, and only moves items
 * when you press one of its buttons.
 */
public final class StorageSense implements ClientModInitializer {
    public static final String MOD_ID = "storagesense";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(id("storagesense"));
    private static KeyMapping dashboardKey;
    private static KeyMapping labelKey;

    private static int ticks = 0;
    private static boolean deathRecorded = false;

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitializeClient() {
        Settings.get();

        dashboardKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.storagesense.dashboard", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY));
        labelKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.storagesense.label", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, CATEGORY));

        // Remember which storage block you just opened.
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level instanceof ClientLevel clientLevel) {
                BlockPos pos = hit.getBlockPos();
                String block = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
                if (ChestWatcher.isStorageBlock(block)) {
                    ChestWatcher.pendingPos = pos.immutable();
                    ChestWatcher.pendingBlock = block;
                    ChestWatcher.pendingDim = StorageHud.dimOf(clientLevel);
                    ChestWatcher.pendingTime = System.currentTimeMillis();
                }
            }
            return InteractionResult.PASS;
        });

        // Watch container screens, and add the Sort / Deposit buttons.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof AbstractContainerScreen<?> acs)) return;
            boolean inventory = screen instanceof InventoryScreen;
            if (!inventory) {
                ChestWatcher.opened(acs);
                ScreenEvents.remove(screen).register(s -> ChestWatcher.closed(acs));
            }
            if (Settings.get().chestButtons && isSupported(screen)) addButtons(client, screen, acs, inventory);
        });

        ClientTickEvents.END_CLIENT_TICK.register(StorageSense::onTick);
        HudElementRegistry.addLast(id("hud"), StorageHud::extract);
    }

    /** Only screens where normal clicks move items (not creative mode). */
    private static boolean isSupported(Screen screen) {
        String name = screen.getClass().getSimpleName();
        return !name.contains("Creative");
    }

    private static void addButtons(Minecraft mc, Screen screen, AbstractContainerScreen<?> acs, boolean inventory) {
        AbstractContainerMenu menu = acs.getMenu();
        List<net.minecraft.client.gui.components.AbstractWidget> buttons = Screens.getWidgets(screen);
        int bw = 62;
        int gap = 3;
        int y = 3;
        if (inventory) {
            int x = screen.width / 2 - bw / 2;
            buttons.add(Button.builder(Component.literal("Sort Inv"), b -> InvActions.sortInventory(mc, menu))
                    .bounds(x, y, bw, 16).build());
            return;
        }
        String[] labels = {"Sort Chest", "Sort Inv", "Deposit =", "Deposit All", "Take All"};
        Runnable[] actions = {
                () -> InvActions.sortContainer(mc, menu),
                () -> InvActions.sortInventory(mc, menu),
                () -> {
                    int n = InvActions.depositMatching(mc, menu);
                    StorageHud.toast(n == 0 ? "Nothing matching to deposit" : "Deposited " + n + " matching stacks", 0xFF5FD4A0);
                },
                () -> InvActions.depositAll(mc, menu),
                () -> InvActions.takeAll(mc, menu)
        };
        int total = labels.length * bw + (labels.length - 1) * gap;
        int x = screen.width / 2 - total / 2;
        for (int i = 0; i < labels.length; i++) {
            Runnable r = actions[i];
            buttons.add(Button.builder(Component.literal(labels[i]), b -> r.run()).bounds(x, y, bw, 16).build());
            x += bw + gap;
        }
    }

    private static void onTick(Minecraft mc) {
        while (dashboardKey.consumeClick()) {
            mc.gui.setScreen(new DashboardScreen());
        }
        while (labelKey.consumeClick()) {
            labelLookedAt(mc);
        }

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            deathRecorded = false;
            return;
        }
        ticks++;
        ChestWatcher.tick(mc);
        StorageHud.tick(mc);

        Settings s = Settings.get();
        if (s.refillHotbar && !player.getAbilities().instabuild && ChestWatcher.openScreen() == null) {
            InvActions.refillTick(mc);
        }

        if (ticks % 20 == 0) discoveries(player, s);

        // Remember where you died.
        if (player.isDeadOrDying()) {
            if (!deathRecorded) {
                deathRecorded = true;
                StorageData.DeathPoint d = new StorageData.DeathPoint();
                d.dim = StorageHud.dimOf(mc.level);
                d.x = player.getBlockX();
                d.y = player.getBlockY();
                d.z = player.getBlockZ();
                d.time = System.currentTimeMillis();
                StorageData.store().death = d;
                StorageData.save();
            }
        } else {
            deathRecorded = false;
        }
    }

    /** Collection book: note every item the first time you ever hold it. */
    private static void discoveries(LocalPlayer player, Settings s) {
        StorageData.Collection c = StorageData.collection();
        boolean changed = false;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (st.isEmpty()) continue;
            String id = ChestWatcher.itemId(st);
            StorageData.NAMES.putIfAbsent(id, st.getItem().getDefaultInstance().getHoverName().getString());
            if (c.discovered.add(id)) {
                c.discoveredAt.put(id, System.currentTimeMillis());
                changed = true;
                if (s.discoveryToasts) {
                    int all = BuiltInRegistries.ITEM.size();
                    StorageHud.toast("New item discovered: " + StorageData.name(id)
                            + " (" + c.discovered.size() + "/" + all + ")", 0xFFF6C846);
                }
            }
        }
        if (changed) StorageData.save();
    }

    private static void labelLookedAt(Minecraft mc) {
        if (mc.level == null) return;
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = bh.getBlockPos();
            StorageData.ChestRecord rec = StorageData.store().chests.get(
                    StorageData.keyOf(StorageHud.dimOf(mc.level), pos.getX(), pos.getY(), pos.getZ()));
            if (rec != null) {
                mc.gui.setScreen(new LabelScreen(rec, null));
                return;
            }
        }
        StorageHud.toast("Look at a chest you've opened before, then press N", 0xFF9FB4D0);
    }
}
package com.storagesense.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Storage Sense — smart storage that runs only on your side, so it works on
 * any server. It remembers chests when you open them, and only moves items
 * when you press one of its buttons.
 */
public final class StorageSense implements ClientModInitializer {
    public static final String MOD_ID = "storagesense";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(id("storagesense"));
    private static KeyMapping dashboardKey;
    private static KeyMapping labelKey;

    private static int ticks = 0;
    private static boolean deathRecorded = false;

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitializeClient() {
        Settings.get();

        dashboardKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.storagesense.dashboard", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, CATEGORY));
        labelKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.storagesense.label", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, CATEGORY));

        // Remember which storage block you just opened.
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level instanceof ClientLevel clientLevel) {
                BlockPos pos = hit.getBlockPos();
                String block = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
                if (ChestWatcher.isStorageBlock(block)) {
                    ChestWatcher.pendingPos = pos.immutable();
                    ChestWatcher.pendingBlock = block;
                    ChestWatcher.pendingDim = StorageHud.dimOf(clientLevel);
                    ChestWatcher.pendingTime = System.currentTimeMillis();
                }
            }
            return InteractionResult.PASS;
        });

        // Watch container screens, and add the Sort / Deposit buttons.
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof AbstractContainerScreen<?> acs)) return;
            boolean inventory = screen instanceof InventoryScreen;
            if (!inventory) {
                ChestWatcher.opened(acs);
                ScreenEvents.remove(screen).register(s -> ChestWatcher.closed(acs));
            }
            if (Settings.get().chestButtons && isSupported(screen)) addButtons(client, screen, acs, inventory);
        });

        ClientTickEvents.END_CLIENT_TICK.register(StorageSense::onTick);
        HudElementRegistry.addLast(id("hud"), StorageHud::extract);
    }

    /** Only screens where normal clicks move items (not creative mode). */
    private static boolean isSupported(Screen screen) {
        String name = screen.getClass().getSimpleName();
        return !name.contains("Creative");
    }

    private static void addButtons(Minecraft mc, Screen screen, AbstractContainerScreen<?> acs, boolean inventory) {
        AbstractContainerMenu menu = acs.getMenu();
        List<net.minecraft.client.gui.components.AbstractWidget> buttons = Screens.getButtons(screen);
        int bw = 62;
        int gap = 3;
        int y = 3;
        if (inventory) {
            int x = screen.width / 2 - bw / 2;
            buttons.add(Button.builder(Component.literal("Sort Inv"), b -> InvActions.sortInventory(mc, menu))
                    .bounds(x, y, bw, 16).build());
            return;
        }
        String[] labels = {"Sort Chest", "Sort Inv", "Deposit =", "Deposit All", "Take All"};
        Runnable[] actions = {
                () -> InvActions.sortContainer(mc, menu),
                () -> InvActions.sortInventory(mc, menu),
                () -> {
                    int n = InvActions.depositMatching(mc, menu);
                    StorageHud.toast(n == 0 ? "Nothing matching to deposit" : "Deposited " + n + " matching stacks", 0xFF5FD4A0);
                },
                () -> InvActions.depositAll(mc, menu),
                () -> InvActions.takeAll(mc, menu)
        };
        int total = labels.length * bw + (labels.length - 1) * gap;
        int x = screen.width / 2 - total / 2;
        for (int i = 0; i < labels.length; i++) {
            Runnable r = actions[i];
            buttons.add(Button.builder(Component.literal(labels[i]), b -> r.run()).bounds(x, y, bw, 16).build());
            x += bw + gap;
        }
    }

    private static void onTick(Minecraft mc) {
        while (dashboardKey.consumeClick()) {
            mc.gui.setScreen(new DashboardScreen());
        }
        while (labelKey.consumeClick()) {
            labelLookedAt(mc);
        }

        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            deathRecorded = false;
            return;
        }
        ticks++;
        ChestWatcher.tick(mc);
        StorageHud.tick(mc);

        Settings s = Settings.get();
        if (s.refillHotbar && !player.getAbilities().instabuild && ChestWatcher.openScreen() == null) {
            InvActions.refillTick(mc);
        }

        if (ticks % 20 == 0) discoveries(player, s);

        // Remember where you died.
        if (player.isDeadOrDying()) {
            if (!deathRecorded) {
                deathRecorded = true;
                StorageData.DeathPoint d = new StorageData.DeathPoint();
                d.dim = StorageHud.dimOf(mc.level);
                d.x = player.getBlockX();
                d.y = player.getBlockY();
                d.z = player.getBlockZ();
                d.time = System.currentTimeMillis();
                StorageData.store().death = d;
                StorageData.save();
            }
        } else {
            deathRecorded = false;
        }
    }

    /** Collection book: note every item the first time you ever hold it. */
    private static void discoveries(LocalPlayer player, Settings s) {
        StorageData.Collection c = StorageData.collection();
        boolean changed = false;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack st = player.getInventory().getItem(i);
            if (st.isEmpty()) continue;
            String id = ChestWatcher.itemId(st);
            StorageData.NAMES.putIfAbsent(id, st.getItem().getDefaultInstance().getHoverName().getString());
            if (c.discovered.add(id)) {
                c.discoveredAt.put(id, System.currentTimeMillis());
                changed = true;
                if (s.discoveryToasts) {
                    int all = BuiltInRegistries.ITEM.size();
                    StorageHud.toast("New item discovered: " + StorageData.name(id)
                            + " (" + c.discovered.size() + "/" + all + ")", 0xFFF6C846);
                }
            }
        }
        if (changed) StorageData.save();
    }

    private static void labelLookedAt(Minecraft mc) {
        if (mc.level == null) return;
        HitResult hit = mc.hitResult;
        if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = bh.getBlockPos();
            StorageData.ChestRecord rec = StorageData.store().chests.get(
                    StorageData.keyOf(StorageHud.dimOf(mc.level), pos.getX(), pos.getY(), pos.getZ()));
            if (rec != null) {
                mc.gui.setScreen(new LabelScreen(rec, null));
                return;
            }
        }
        StorageHud.toast("Look at a chest you've opened before, then press N", 0xFF9FB4D0);
    }
}
