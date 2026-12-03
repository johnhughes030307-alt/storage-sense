package com.storagesense.client;

/** Sorts items into storage categories by their id, and makes ids readable. */
final class Categories {
    private Categories() {}

    static final String[] ORDER = {
            "Ores & Materials", "Tools", "Combat", "Food", "Redstone", "Wood", "Stone & Building",
            "Plants & Farming", "Mob Drops", "Shulkers & Storage", "Potions & Magic", "Other"
    };

    static String of(String id) {
        String p = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        if (has(p, "shulker_box", "chest", "barrel", "bundle")) return "Shulkers & Storage";
        if (has(p, "_ore", "raw_", "ingot", "nugget", "diamond", "emerald", "lapis", "quartz", "coal",
                "netherite_scrap", "amethyst_shard", "copper", "redstone_block", "gold_block", "iron_block")
                && !has(p, "_sword", "_pickaxe", "_axe", "_shovel", "_hoe", "_helmet", "_chestplate",
                "_leggings", "_boots")) return "Ores & Materials";
        if (has(p, "_pickaxe", "_axe", "_shovel", "_hoe", "shears", "fishing_rod", "flint_and_steel",
                "brush", "spyglass", "compass", "clock", "lead", "bucket")) return "Tools";
        if (has(p, "_sword", "bow", "arrow", "trident", "mace", "shield", "_helmet", "_chestplate",
                "_leggings", "_boots", "totem")) return "Combat";
        if (has(p, "bread", "apple", "beef", "pork", "chicken", "mutton", "cod", "salmon", "potato",
                "carrot", "melon_slice", "cookie", "pie", "stew", "soup", "berries", "steak", "cake",
                "honey_bottle", "kelp")) return "Food";
        if (has(p, "redstone", "repeater", "comparator", "piston", "observer", "hopper", "dropper",
                "dispenser", "lever", "button", "pressure_plate", "rail", "tnt", "daylight", "target",
                "lamp", "crafter")) return "Redstone";
        if (has(p, "_log", "_wood", "_planks", "stick", "_stairs", "_slab", "_fence", "_door",
                "_trapdoor") && has(p, "oak", "spruce", "birch", "jungle", "acacia", "dark_oak",
                "mangrove", "cherry", "bamboo", "crimson", "warped", "pale_oak", "stick", "planks"))
            return "Wood";
        if (has(p, "seeds", "wheat", "sapling", "leaves", "flower", "tulip", "rose", "dandelion",
                "poppy", "cactus", "sugar_cane", "pumpkin", "melon", "vine", "moss", "grass", "fern",
                "bone_meal", "mushroom")) return "Plants & Farming";
        if (has(p, "bone", "string", "gunpowder", "rotten_flesh", "spider_eye", "ender_pearl",
                "blaze_rod", "slime_ball", "leather", "feather", "ink_sac", "phantom_membrane",
                "ghast_tear", "magma_cream", "prismarine", "shulker_shell", "breeze_rod")) return "Mob Drops";
        if (has(p, "potion", "enchanted_book", "experience_bottle", "nether_wart", "glowstone",
                "brewing", "enchanting")) return "Potions & Magic";
        if (has(p, "stone", "cobble", "brick", "dirt", "sand", "gravel", "glass", "concrete",
                "terracotta", "wool", "deepslate", "tuff", "granite", "diorite", "andesite",
                "blackstone", "basalt", "netherrack", "end_stone", "obsidian", "_stairs", "_slab",
                "_wall", "clay", "mud", "copper_")) return "Stone & Building";
        return "Other";
    }

    static int rank(String category) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i].equals(category)) return i;
        return ORDER.length;
    }

    private static boolean has(String s, String... parts) {
        for (String p : parts) if (s.contains(p)) return true;
        return false;
    }

    /** "minecraft:oak_planks" -> "Oak Planks". */
    static String pretty(String id) {
        if (id == null || id.isEmpty()) return "Storage";
        String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        StringBuilder out = new StringBuilder();
        for (String w : path.split("[_/]")) {
            if (w.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return out.toString();
    }
}
