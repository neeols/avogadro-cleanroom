package io.github.wurtzitane.avogadro.client;

import io.github.wurtzitane.avogadro.Config;

/** Local material preferences; shader selection never changes stored artwork or server definitions. */
final class PeriodicTableMaterials {
    private PeriodicTableMaterials() {}

    /** Selects independent wall/item preferences, including ZIP and folder-based Euphoria variants. */
    static double brightness(boolean item, String shaderPack) {
        if (Config.PERIODIC_TABLE_SHADER_BRIGHTNESS.get()) {
            String family = shaderPack.toLowerCase(java.util.Locale.ROOT).replace(" ", "");
            if (family.startsWith("bsl"))
                return item ? Config.PERIODIC_TABLE_BSL_ITEM.get() : Config.PERIODIC_TABLE_BSL_WALL.get();
            if (family.contains("complementaryreimagined"))
                return item ? Config.PERIODIC_TABLE_REIMAGINED_ITEM.get() : Config.PERIODIC_TABLE_REIMAGINED_WALL.get();
            if (family.contains("complementaryunbound"))
                return item ? Config.PERIODIC_TABLE_UNBOUND_ITEM.get() : Config.PERIODIC_TABLE_UNBOUND_WALL.get();
        }
        return item ? Config.PERIODIC_TABLE_ITEM_BRIGHTNESS.get() : Config.PERIODIC_TABLE_BRIGHTNESS.get();
    }
}
