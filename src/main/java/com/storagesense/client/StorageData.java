package com.storagesense.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Everything Storage Sense remembers, saved as JSON under .minecraft/config/storagesense/.
 * One file per server (chests, history, watch list, death point) plus one shared
 * collection file.
 */
public final class StorageData {

    /** One remembered container. */
    public static final class ChestRecord {
        public String dim;
        public int x;
        public int y;
        public int z;
        public String block = "";
        public String label = "";
        public int slots;
        public int usedSlots;
        public Map<String, Integer> items = new LinkedHashMap<>();
        public long lastSeen;
        public int opens;

        String key() {
            return keyOf(dim, x, y, z);
        }

        String displayName() {
            if (label != null && !label.isBlank()) return label;
            return Categories.pretty(block);
        }

        float fill() {
            return slots <= 0 ? 0F : usedSlots / (float) slots;
        }
    }

    /** One deposit (+) or withdrawal (-). */
    public static final class HistoryEntry {
        public long time;
        public String chest;
        public String item;
        public int delta;
    }

    public static final class DeathPoint {
        public String dim;
        public int x;
        public int y;
        public int z;
        public long time;
    }

    /** Per-server data. */
    public static final class ServerStore {
        public Map<String, ChestRecord> chests = new LinkedHashMap<>();
        public List<HistoryEntry> history = new ArrayList<>();
        /** Item id -> minimum you want to keep. */
        public Map<String, Integer> watch = new LinkedHashMap<>();
        public DeathPoint death;
        public List<String> recentSearches = new ArrayList<>();
    }

    /** Shared across every server and world. */
    public static final class Collection {
        public Set<String> discovered = new HashSet<>();
        public Map<String, Long> discoveredAt = new LinkedHashMap<>();
        public long itemsPickedUp;
    }

    /** Item id -> nice name, learned as items are seen. */
    public static final Map<String, String> NAMES = new LinkedHashMap<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static String loadedServer;
    private static ServerStore store = new ServerStore();
    private static Collection collection;

    private StorageData() {}

    static String keyOf(String dim, int x, int y, int z) {
        return dim + "|" + x + "|" + y + "|" + z;
    }

    private static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("storagesense");
    }

    /** A file-safe name for the server you're on. */
    static String serverId() {
        Minecraft mc = Minecraft.getInstance();
        ServerData server = mc.getCurrentServer();
        String raw = server != null ? server.ip : "singleplayer";
        return raw.toLowerCase().replaceAll("[^a-z0-9._-]", "_");
    }

    public static ServerStore store() {
        String id = serverId();
        if (!id.equals(loadedServer)) {
            store = read(dir().resolve(id + ".json"), ServerStore.class, new ServerStore());
            if (store.chests == null) store.chests = new LinkedHashMap<>();
            if (store.history == null) store.history = new ArrayList<>();
            if (store.watch == null) store.watch = new LinkedHashMap<>();
            if (store.recentSearches == null) store.recentSearches = new ArrayList<>();
            loadedServer = id;
        }
        return store;
    }

    public static Collection collection() {
        if (collection == null) {
            collection = read(dir().resolve("collection.json"), Collection.class, new Collection());
            if (collection.discovered == null) collection.discovered = new HashSet<>();
            if (collection.discoveredAt == null) collection.discoveredAt = new LinkedHashMap<>();
        }
        return collection;
    }

    public static void save() {
        if (loadedServer != null) write(dir().resolve(loadedServer + ".json"), store);
        if (collection != null) write(dir().resolve("collection.json"), collection);
    }

    private static <T> T read(Path path, Class<T> type, T fallback) {
        if (!Files.exists(path)) return fallback;
        try (Reader r = Files.newBufferedReader(path)) {
            T t = GSON.fromJson(r, type);
            return t != null ? t : fallback;
        } catch (Exception e) {
            StorageSense.LOGGER.warn("Could not read {}", path, e);
            return fallback;
        }
    }

    private static void write(Path path, Object data) {
        try {
            Files.createDirectories(path.getParent());
            try (Writer w = Files.newBufferedWriter(path)) {
                GSON.toJson(data, w);
            }
        } catch (Exception e) {
            StorageSense.LOGGER.warn("Could not write {}", path, e);
        }
    }

    static String name(String id) {
        String n = NAMES.get(id);
        return n != null ? n : Categories.pretty(id);
    }
}
