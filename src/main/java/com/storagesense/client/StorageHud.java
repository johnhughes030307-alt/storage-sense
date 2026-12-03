package com.storagesense.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** On-screen parts: the chest locator, the look-at tooltip and short alerts. */
final class StorageHud {
    private StorageHud() {}

    private static final int BG = 0xC0101826;
    private static final int ACCENT = 0xFF5FD4A0;
    private static final int TEXT = 0xFFF2F6FF;
    private static final int DIM = 0xFF9FB4D0;
    private static final int WARN = 0xFFF6C846;

    // Locator.
    private static final List<BlockPos> targets = new ArrayList<>();
    private static String targetDim = "";
    private static String targetLabel = "";
    private static long targetUntil = 0L;
    private static boolean flame = false;

    // Alerts.
    private static String toast = "";
    private static int toastColor = ACCENT;
    private static long toastUntil = 0L;
    private static String lowLine = "";
    private static String durabilityLine = "";
    private static int ticks = 0;

    static void locate(List<StorageData.ChestRecord> chests, String label, boolean useFlame) {
        targets.clear();
        targetDim = "";
        for (StorageData.ChestRecord r : chests) {
            if ("ender".equals(r.dim)) continue;
            targets.add(new BlockPos(r.x, r.y, r.z));
            targetDim = r.dim;
        }
        targetLabel = label;
        flame = useFlame;
        targetUntil = System.currentTimeMillis() + 45_000L;
    }

    static void locatePoint(String dim, int x, int y, int z, String label) {
        targets.clear();
        targets.add(new BlockPos(x, y, z));
        targetDim = dim;
        targetLabel = label;
        flame = true;
        targetUntil = System.currentTimeMillis() + 120_000L;
    }

    static void clearLocate() {
        targetUntil = 0L;
    }

    static void toast(String text, int color) {
        toast = text;
        toastColor = color;
        toastUntil = System.currentTimeMillis() + 3500L;
    }

    /** "minecraft:overworld" etc. Parsed from the key's text so it works across versions. */
    static String dimOf(ClientLevel level) {
        String s = level.dimension().toString(); // ResourceKey[minecraft:dimension / minecraft:overworld]
        int slash = s.lastIndexOf("/ ");
        if (slash >= 0) s = s.substring(slash + 2);
        if (s.endsWith("]")) s = s.substring(0, s.length() - 1);
        return s.trim();
    }

    /** Every tick: locator particles, warnings. */
    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        LocalPlayer p = mc.player;
        if (level == null || p == null) return;
        ticks++;

        if (System.currentTimeMillis() < targetUntil && dimOf(level).equals(targetDim) && ticks % 4 == 0) {
            for (BlockPos t : targets) {
                for (int i = 0; i < 6; i++) {
                    level.addParticle(flame ? ParticleTypes.FLAME : ParticleTypes.END_ROD,
                            t.getX() + 0.5, t.getY() + 1.1 + i * 0.35, t.getZ() + 0.5, 0, 0.01, 0);
                }
            }
        }

        Settings s = Settings.get();
        if (s.lowSupplyWarnings && ticks % 200 == 0) {
            Map<String, Integer> low = Overview.lowSupplies();
            if (low.isEmpty()) {
                lowLine = "";
            } else {
                StringBuilder b = new StringBuilder("Low: ");
                int n = 0;
                for (Map.Entry<String, Integer> e : low.entrySet()) {
                    if (n++ > 0) b.append(", ");
                    if (n > 3) { b.append("+").append(low.size() - 3).append(" more"); break; }
                    b.append(StorageData.name(e.getKey())).append(" ").append(e.getValue()).append("/")
                            .append(StorageData.store().watch.get(e.getKey()));
                }
                lowLine = b.toString();
            }
        }

        durabilityLine = "";
        if (s.durabilityAlerts) {
            ItemStack held = p.getItemBySlot(EquipmentSlot.MAINHAND);
            if (!held.isEmpty() && held.isDamageableItem() && held.getMaxDamage() > 0) {
                int left = held.getMaxDamage() - held.getDamageValue();
                if (left <= Math.max(5, held.getMaxDamage() / 10)) {
                    durabilityLine = held.getHoverName().getString() + " is about to break! (" + left + " left)";
                }
            }
        }
    }

    static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        Font font = mc.font;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();

        // Locator arrow text.
        if (System.currentTimeMillis() < targetUntil && !targets.isEmpty()) {
            BlockPos t = targets.get(0);
            String line;
            if (!dimOf(mc.level).equals(targetDim)) {
                line = targetLabel + " is in " + Categories.pretty(targetDim);
            } else {
                double dx = t.getX() + 0.5 - p.getX();
                double dz = t.getZ() + 0.5 - p.getZ();
                int dy = t.getY() - p.getBlockY();
                int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
                line = targetLabel + ": " + dist + "m " + compass(dx, dz)
                        + (dy > 1 ? " (↑" + dy + ")" : dy < -1 ? " (↓" + (-dy) + ")" : "")
                        + (targets.size() > 1 ? "  +" + (targets.size() - 1) + " more" : "");
            }
            panel(g, font, sw / 2 - (font.width(line) + 10) / 2, 30, line, ACCENT);
        }

        // Look-at tooltip.
        if (Settings.get().lookTooltip && mc.gui != null) {
            HitResult hit = mc.hitResult;
            if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
                BlockPos pos = bh.getBlockPos();
                StorageData.ChestRecord rec = StorageData.store().chests.get(
                        StorageData.keyOf(dimOf(mc.level), pos.getX(), pos.getY(), pos.getZ()));
                if (rec != null) lookTooltip(g, font, rec, sw, sh);
            }
        }

        // Alerts.
        int y = sh - 80;
        if (!durabilityLine.isEmpty()) {
            boolean flash = (System.currentTimeMillis() / 300) % 2 == 0;
            panel(g, font, sw / 2 - (font.width(durabilityLine) + 10) / 2, y, durabilityLine, flash ? 0xFFE8343F : WARN);
            y -= 16;
        }
        if (!lowLine.isEmpty()) {
            panel(g, font, 4, sh / 2, lowLine, WARN);
        }
        if (System.currentTimeMillis() < toastUntil) {
            panel(g, font, sw / 2 - (font.width(toast) + 10) / 2, 46, toast, toastColor);
        }
    }

    private static void lookTooltip(GuiGraphicsExtractor g, Font font, StorageData.ChestRecord rec, int sw, int sh) {
        List<String> lines = new ArrayList<>();
        List<Map.Entry<String, Integer>> items = new ArrayList<>(rec.items.entrySet());
        items.sort((a, b) -> b.getValue() - a.getValue());
        for (int i = 0; i < Math.min(6, items.size()); i++) {
            lines.add(items.get(i).getValue() + "x " + StorageData.name(items.get(i).getKey()));
        }
        if (items.size() > 6) lines.add("+" + (items.size() - 6) + " more types");
        if (items.isEmpty()) lines.add("Empty");
        String title = rec.displayName();
        String fill = Math.round(rec.fill() * 100) + "% full (" + (rec.slots - rec.usedSlots) + " free)";
        int w = Math.max(font.width(title), font.width(fill));
        for (String l : lines) w = Math.max(w, font.width(l));
        w += 10;
        int h = 6 + (lines.size() + 2) * (font.lineHeight + 1) + 2;
        int x = sw / 2 + 14;
        int y = sh / 2 - h / 2;
        g.fill(x, y, x + w, y + h, BG);
        g.fill(x, y, x + w, y + 1, ACCENT);
        int cy = y + 4;
        g.text(font, title, x + 5, cy, ACCENT, true);
        cy += font.lineHeight + 1;
        int fillColor = rec.fill() >= 0.9F ? 0xFFE8343F : rec.fill() >= 0.6F ? WARN : 0xFF46C46E;
        g.text(font, fill, x + 5, cy, fillColor, true);
        cy += font.lineHeight + 1;
        for (String l : lines) {
            g.text(font, l, x + 5, cy, TEXT, true);
            cy += font.lineHeight + 1;
        }
    }

    private static void panel(GuiGraphicsExtractor g, Font font, int x, int y, String text, int color) {
        int w = font.width(text) + 10;
        g.fill(x, y, x + w, y + font.lineHeight + 6, BG);
        g.outline(x, y, w, font.lineHeight + 6, color);
        g.text(font, text, x + 5, y + 4, color, true);
    }

    private static String compass(double dx, double dz) {
        double angle = Math.toDegrees(Math.atan2(dz, dx)); // 0 = east, 90 = south
        String[] dirs = {"E", "SE", "S", "SW", "W", "NW", "N", "NE"};
        int idx = (int) Math.round(((angle % 360) + 360) % 360 / 45.0) % 8;
        return dirs[idx];
    }

    static String compassTo(LocalPlayer p, StorageData.ChestRecord r) {
        return compass(r.x + 0.5 - p.getX(), r.z + 0.5 - p.getZ());
    }
}
