package com.storagesense.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** On/off switches, changed from the dashboard. Saved to config/storagesense/settings.json. */
public final class Settings {
    public boolean refillHotbar = true;
    public boolean chestButtons = true;
    public boolean lookTooltip = true;
    public boolean lowSupplyWarnings = true;
    public boolean discoveryToasts = true;
    public boolean durabilityAlerts = true;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Settings instance;

    public static Settings get() {
        if (instance == null) {
            Path p = path();
            instance = new Settings();
            if (Files.exists(p)) {
                try (Reader r = Files.newBufferedReader(p)) {
                    Settings s = GSON.fromJson(r, Settings.class);
                    if (s != null) instance = s;
                } catch (Exception e) {
                    StorageSense.LOGGER.warn("Could not read settings", e);
                }
            }
        }
        return instance;
    }

    public static void save() {
        try {
            Path p = path();
            Files.createDirectories(p.getParent());
            try (Writer w = Files.newBufferedWriter(p)) {
                GSON.toJson(get(), w);
            }
        } catch (Exception e) {
            StorageSense.LOGGER.warn("Could not write settings", e);
        }
    }

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("storagesense").resolve("settings.json");
    }
}
