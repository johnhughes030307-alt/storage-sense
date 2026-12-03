package com.storagesense.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Give a chest your own name. Only you see it. */
final class LabelScreen extends Screen {
    private final StorageData.ChestRecord record;
    private final Screen parent;
    private EditBox box;

    LabelScreen(StorageData.ChestRecord record, Screen parent) {
        super(Component.literal("Label Chest"));
        this.record = record;
        this.parent = parent;
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int y = this.height / 2 - 40;
        addRenderableWidget(new StringWidget(cx - 100, y, 200, 10,
                Component.literal("Name this " + Categories.pretty(record.block)), this.font));
        y += 14;
        box = new EditBox(this.font, cx - 100, y, 200, 20, Component.literal("Label"));
        box.setMaxLength(40);
        box.setValue(record.label == null ? "" : record.label);
        box.setHint(Component.literal("e.g. Ores, Food, Redstone..."));
        addRenderableWidget(box);
        setInitialFocus(box);
        y += 26;
        addRenderableWidget(Button.builder(Component.literal("Save"), b -> {
            record.label = box.getValue().trim();
            StorageData.save();
            StorageHud.toast("Labeled: " + record.displayName(), 0xFF5FD4A0);
            onClose();
        }).bounds(cx - 100, y, 98, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                .bounds(cx + 2, y, 98, 20).build());
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }
}
