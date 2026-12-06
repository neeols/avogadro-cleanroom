package io.github.wurtzitane.avogadro;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

/**
 * Mod configuration management utility handling configuration loading, synchronization, migration, and value wrappers.
 */
public final class Config {

    /** Bundled English tooltips also supply comments when no client language manager exists. */
    private static final Properties DESCRIPTIONS = loadDescriptions();

    /** Forge configuration instance. */
    public static Configuration configuration;

    // Category name constants for configuration sections
    public static final String TOOLTIPS = "tooltips";
    public static final String APPEARANCE = "appearance";
    public static final String RECIPE_BROWSER = "recipebrowser";
    public static final String ATOMS = "atoms";
    public static final String WORLD_HUD = "worldhud";
    public static final String PERIODIC_TABLE = "periodictable";
    public static final String ELEMENTS = "elements";
    public static final String EXPORTS = "exports";
    public static final String CACHING = "caching";

    /** Unmodifiable list of all configuration category names. */
    public static final List<String> CATEGORIES = List.of(TOOLTIPS, APPEARANCE, RECIPE_BROWSER, WORLD_HUD, ATOMS,
            EXPORTS, CACHING, PERIODIC_TABLE, ELEMENTS);

    /** Retain completed UI preparation results so reopening a model can reuse them. */
    public static final Value<Boolean> UI_CACHE_ENABLED = new Value<>(true);
    /** Prepare and retain the complete client catalog before opening model menus. */
    public static final Value<Boolean> PRELOAD_MODELS = new Value<>(false);
    /** GPU memory available to the retained catalog, in MiB. */
    public static final Value<Integer> PRELOAD_MEMORY_MIB = new Value<>(512);
    /** Shared CPU preview cache budget; GPU storage keeps its separate renderer safety limits. */
    public static final Value<Integer> UI_CACHE_MEMORY_MIB = new Value<>(128);
    /** Maximum number of completed preview results retained in memory or on disk. */
    public static final Value<Integer> UI_CACHE_ENTRIES = new Value<>(256);
    /** Cache prepared geometry on disk between game sessions. */
    public static final Value<Boolean> UI_CACHE_PERSIST = new Value<>(true);
    public static final Value<Integer> UI_CACHE_DISK_MIB = new Value<>(256);
    public static final Value<Boolean> UI_CACHE_CLEAR_WORLD_LEAVE = new Value<>(false);
    public static final Value<Boolean> UI_CACHE_CLEAR_WORLD_LOAD = new Value<>(false);
    public static final Value<Boolean> UI_CACHE_CLEAR_GAME_CLOSE = new Value<>(false);
    public static final Value<Boolean> UI_CACHE_CLEAR_GAME_OPEN = new Value<>(false);

    // --- Export & Performance Configuration Values ---
    public static final Value<ExportPerformance> EXPORT_PERFORMANCE = new Value<>(ExportPerformance.SMOOTH_GAMEPLAY);

    // --- Periodic Table Configuration Values ---
    public static final Value<Boolean> PERIODIC_TABLE_GLOWING = new Value<>(false);
    /** Surface brightness of 3D table artwork before world lighting; GUI colors are unchanged. */
    public static final Value<Double> PERIODIC_TABLE_BRIGHTNESS = new Value<>(0.75);
    /** Independent local material brightness for 3D table items. */
    public static final Value<Double> PERIODIC_TABLE_ITEM_BRIGHTNESS = new Value<>(0.85);
    /** Selects the matching client shader family's editable brightness values. */
    public static final Value<Boolean> PERIODIC_TABLE_SHADER_BRIGHTNESS = new Value<>(true);
    /** Reimagined and its Euphoria variants use separate wall and item material settings. */
    public static final Value<Double> PERIODIC_TABLE_REIMAGINED_WALL = new Value<>(0.60);
    public static final Value<Double> PERIODIC_TABLE_REIMAGINED_ITEM = new Value<>(0.80);
    /** Unbound and its Euphoria variants use separate wall and item material settings. */
    public static final Value<Double> PERIODIC_TABLE_UNBOUND_WALL = new Value<>(0.65);
    public static final Value<Double> PERIODIC_TABLE_UNBOUND_ITEM = new Value<>(0.80);
    /** BSL retains the original material brightness unless the client changes its profile. */
    public static final Value<Double> PERIODIC_TABLE_BSL_WALL = new Value<>(1.0);
    public static final Value<Double> PERIODIC_TABLE_BSL_ITEM = new Value<>(1.0);
    public static final Value<Boolean> PERIODIC_TABLE_CRAFTING = new Value<>(true);
    public static final Value<Integer> PERIODIC_TABLE_FLASH_COLOR = new Value<>(0xFF0000);
    public static final Value<Integer> PERIODIC_TABLE_FLASH_COUNT = new Value<>(2);
    public static final Value<Integer> PERIODIC_TABLE_FLASH_MILLIS = new Value<>(220);

    // --- Element & Isotope Configuration Values ---
    public static final Value<Boolean> AUTO_LOAD_ELEMENTS = new Value<>(true);
    public static final Value<Boolean> AUTO_LOAD_ISOTOPES = new Value<>(false);

    // --- Atom & 3D Export Rendering Configuration Values ---
    public static final Value<Boolean> ATOM_CLOUD = new Value<>(true);
    public static final Value<Boolean> ATOM_ORBITS = new Value<>(true);
    public static final Value<Boolean> ATOM_NUCLEUS = new Value<>(true);
    public static final Value<Boolean> ATOM_ELECTRONS = new Value<>(true);
    /** Fixed dropped-item pitch in degrees; random mode uses the two range endpoints instead. */
    public static final Value<Double> DROPPED_ITEM_TILT = new Value<>(0.0);
    /** Chooses a stable random pitch for each dropped stack. */
    public static final Value<Boolean> RANDOM_DROPPED_ITEM_TILT = new Value<>(false);
    /** Inclusive lower and upper random pitch bounds in degrees. */
    public static final Value<Integer> DROPPED_ITEM_TILT_MIN = new Value<>(-15);
    public static final Value<Integer> DROPPED_ITEM_TILT_MAX = new Value<>(15);
    public static final Value<Double> ATOM_REVEAL_ZOOM = new Value<>(1.5);
    public static final Value<Boolean> ATOM_DETAILS = new Value<>(true);
    public static final Value<Boolean> PREDICT_NEUTRAL_ELECTRON_CONFIGS = new Value<>(false);
    public static final Value<Integer> ATOM_WIDTH = new Value<>(1000);
    public static final Value<Integer> ATOM_HEIGHT = new Value<>(640);
    public static final Value<Integer> ATOM_FPS = new Value<>(24);
    public static final Value<Integer> VIEWER_FPS = new Value<>(0);
    public static final Value<Integer> OFFSCREEN_FPS = new Value<>(0);
    public static final Value<Boolean> SOLID_ATOMS_ON_ZOOM = new Value<>(false);
    public static final Value<Boolean> SHOW_ATOM_HOVER_LABEL = new Value<>(true);
    public static final Value<Boolean> CONFIRM_LARGE_CRYSTALS = new Value<>(true);
    public static final Value<Double> ATOM_TEXT_SCALE = new Value<>(1.0);

    // --- Tooltip Configuration Values ---
    public static final Value<Boolean> ENABLE_TOOLTIPS = new Value<>(true);
    public static final Value<Boolean> SHOW_TOOLTIP_MASS = new Value<>(true);
    public static final Value<Integer> TOOLTIP_SIZE = new Value<>(64);
    /** Whether the atomic-tooltip key is held down or toggles the preview until the menu closes. */
    public static final Value<HudMode> TOOLTIP_ATOM_MODE = new Value<>(HudMode.HOLD);

    // --- Visual Appearance & Rendering Configuration Values ---
    public static final Value<Double> SPIN_SECONDS = new Value<>(6.0);
    public static final Value<RotationDirection> ROTATION_DIRECTION = new Value<>(RotationDirection.FORWARD);
    public static final Value<Boolean> JEI_CATEGORY = new Value<>(true);
    /** Recipe-card width in GUI pixels; names and formulas wrap within this width without shrinking to fit. */
    /** Whether molecule cards show associated item slots unless a definition overrides the preference. */
    public static final Value<Boolean> RECIPE_ITEM_SLOTS = new Value<>(true);
    public static final Value<Integer> RECIPE_CARD_WIDTH = new Value<>(220);
    /** Height reserved for the model below the recipe card's text. */
    public static final Value<Integer> RECIPE_MODEL_HEIGHT = new Value<>(88);
    /** Visible wrapped name lines; additional lines remain accessible by hovering and scrolling. */
    public static final Value<Integer> RECIPE_NAME_LINES = new Value<>(3);
    /** Visible wrapped formula lines; additional lines remain accessible by hovering and scrolling. */
    public static final Value<Integer> RECIPE_FORMULA_LINES = new Value<>(2);
    /** Name scale for recipe cards, independent of tooltip and examiner text. */
    public static final Value<Double> RECIPE_NAME_SCALE = new Value<>(1.0);
    /** Formula scale for recipe cards, independent of name length and formula length. */
    public static final Value<Double> RECIPE_FORMULA_SCALE = new Value<>(1.0);
    /** Minimum radial detail tier used for small molecule previews. */
    public static final Value<Integer> MESH_MIN_SEGMENTS = new Value<>(16);
    /** Maximum radial detail tier used for enlarged previews and media exports. */
    public static final Value<Integer> MESH_MAX_SEGMENTS = new Value<>(64);
    /** Maximum approximate sphere silhouette error in framebuffer pixels. */
    public static final Value<Double> MESH_PIXEL_ERROR = new Value<>(0.25);
    /** Enables multisample antialiasing for molecule and atomic previews. */
    public static final Value<Boolean> PREVIEW_ANTIALIASING = new Value<>(true);
    /** Requested sample count; unsupported counts are reduced to hardware limits. */
    public static final Value<Integer> PREVIEW_SAMPLES = new Value<>(4);
    public static final Value<Boolean> CUBIC_ATOMS = new Value<>(false);
    public static final Value<RenderingMode> RENDERING_MODE = new Value<>(RenderingMode.LIVE);
    public static final Value<Double> TEXT_SCALE = new Value<>(1.0);
    /** Filename of the selected UI theme, without its JSON extension. */
    public static final Value<String> UI_THEME = new Value<>("default_theme");

    // --- World HUD Configuration Values ---
    public static final Value<Boolean> WORLD_HUD_ENABLED = new Value<>(true);
    /** Allows fluid and underlying block HUDs to be shown together instead of one native panel. */
    public static final Value<Boolean> TOPCE_CENTER_HEADERS = new Value<>(false);
    public static final Value<HudMode> WORLD_HUD_MODE = new Value<>(HudMode.HOLD);
    public static final Value<HudProvider> WORLD_HUD_PROVIDER = new Value<>(HudProvider.AUTO);

    // --- Creative Inventory Sorting & Tabs Configuration Values ---
    public static final Value<CreativeSort> CREATIVE_SORT = new Value<>(CreativeSort.NAME);
    public static final Value<Boolean> SPLIT_CREATIVE_TABS = new Value<>(true);
    public static final Value<Boolean> SPLIT_CRYSTAL_TAB = new Value<>(true);
    public static final Value<Boolean> SPLIT_POLYMER_TAB = new Value<>(true);
    public static final Value<CreativeSort> ELEMENT_SORT = new Value<>(CreativeSort.ATOMIC_NUMBER);

    /** Enum representing creative inventory sort modes. */
    public enum CreativeSort {
        NAME, FORMULA, ATOMIC_NUMBER, ID, REGISTRATION
    }

    /** Enum representing world HUD operational modes. */
    public enum HudMode {
        HOLD, TOGGLE
    }

    /** Enum representing world HUD providers. */
    public enum HudProvider {
        AUTO, PROBE, WAILA
    }

    /** Enum representing rendering modes. */
    public enum RenderingMode {
        LIVE, PRERENDERED
    }

    /** Enum representing export performance modes. */
    public enum ExportPerformance {
        SMOOTH_GAMEPLAY, FASTEST_EXPORT
    }

    /** Enum representing automatic rotation directions. */
    public enum RotationDirection {
        FORWARD(1), REVERSE(-1);

        /** Rotation direction sign integer. */
        private final int sign;

        /**
         * Constructs a rotation direction enum constant with a sign.
         *
         * @param sign sign integer
         */
        RotationDirection(int sign) {
            this.sign = sign;
        }

        /**
         * Returns the rotation direction sign integer.
         *
         * @return sign integer
         */
        public int sign() {
            return sign;
        }
    }

    private Config() {}

    /**
     * Loads and initializes the configuration from a configuration file, migrating obsolete properties and applying
     * system overrides.
     *
     * @param file file to load and save settings in
     */
    public static void load(File file) {
        configuration = new Configuration(file);
        configuration.load();

        // Remove obsolete tooltip configuration properties
        for (String obsolete : List.of("diagramSize", "diagramActivation", "diagramHint")) {
            configuration.getCategory(TOOLTIPS).remove(obsolete);
        }

        // Migrate legacy properties to their proper categories
        migrate("enableTooltips", TOOLTIPS);
        migrate("tooltipSize", TOOLTIPS);
        migrate("spinSeconds", APPEARANCE);
        migrate("cubicAtoms", APPEARANCE);
        migrate("jeiCategory", RECIPE_BROWSER);

        // Clean up empty general categories
        if (configuration.hasCategory("general") && configuration.getCategory("general").isEmpty()) {
            configuration.removeCategory(configuration.getCategory("general"));
        }

        // Set language translation keys for all configuration categories
        for (String category : CATEGORIES) {
            configuration.setCategoryLanguageKey(category, "avogadro.configuration.category." + category);
        }

        // Sync configuration values
        sync();

        // Apply system property overrides for neutral electron configuration predictions if present
        String predictionOverride = System.getProperty("avogadro.predictNeutralElectronConfigs");
        if ("true".equalsIgnoreCase(predictionOverride) || "false".equalsIgnoreCase(predictionOverride)) {
            boolean enabled = Boolean.parseBoolean(predictionOverride);
            configuration.getCategory(ATOMS).get("predictNeutralElectronConfigs").set(enabled);
            PREDICT_NEUTRAL_ELECTRON_CONFIGS.value = enabled;
        }
    }

    /** Synchronizes configuration property values into their respective value wrappers and saves changes. */
    public static void sync() {
        UI_CACHE_ENABLED.value = bool(CACHING, "uiCacheEnabled", true);
        PRELOAD_MODELS.value = bool(CACHING, "preloadModels", false);
        PRELOAD_MEMORY_MIB.value = configuration.getInt("preloadMemoryMiB", CACHING, 512, 128, 4096,
                description("preloadMemoryMiB"), languageKey("preloadMemoryMiB"));
        UI_CACHE_MEMORY_MIB.value = configuration.getInt("uiCacheMemoryMiB", CACHING, 128, 8, 1024,
                description("uiCacheMemoryMiB"), languageKey("uiCacheMemoryMiB"));
        UI_CACHE_ENTRIES.value = configuration.getInt("uiCacheEntries", CACHING, 256, 16, 4096,
                description("uiCacheEntries"), languageKey("uiCacheEntries"));
        UI_CACHE_PERSIST.value = bool(CACHING, "uiCachePersist", true);
        UI_CACHE_DISK_MIB.value = configuration.getInt("uiCacheDiskMiB", CACHING, 256, 8, 4096,
                description("uiCacheDiskMiB"), languageKey("uiCacheDiskMiB"));
        UI_CACHE_CLEAR_WORLD_LEAVE.value = bool(CACHING, "uiCacheClearWorldLeave", false);
        UI_CACHE_CLEAR_WORLD_LOAD.value = bool(CACHING, "uiCacheClearWorldLoad", false);
        UI_CACHE_CLEAR_GAME_CLOSE.value = bool(CACHING, "uiCacheClearGameClose", false);
        UI_CACHE_CLEAR_GAME_OPEN.value = bool(CACHING, "uiCacheClearGameOpen", false);
        Property selectedTheme = configuration.get(APPEARANCE, "theme", "default_theme", description("theme"))
                .setLanguageKey(languageKey("theme"));
        UI_THEME.value = selectedTheme.getString();
        DROPPED_ITEM_TILT.value = (double) configuration.getInt("droppedItemTilt", APPEARANCE, 0, -180, 180,
                description("droppedItemTilt"), languageKey("droppedItemTilt"));
        RANDOM_DROPPED_ITEM_TILT.value = bool(APPEARANCE, "randomDroppedItemTilt", false);
        DROPPED_ITEM_TILT_MIN.value = configuration.getInt("droppedItemTiltMin", APPEARANCE, -15, -180, 180,
                description("droppedItemTiltMin"), languageKey("droppedItemTiltMin"));
        DROPPED_ITEM_TILT_MAX.value = configuration.getInt("droppedItemTiltMax", APPEARANCE, 15, -180, 180,
                description("droppedItemTiltMax"), languageKey("droppedItemTiltMax"));
        // --- Exports & Performance ---
        EXPORT_PERFORMANCE.value = option(EXPORTS, "performanceMode", ExportPerformance.SMOOTH_GAMEPLAY,
                ExportPerformance.class);

        // --- Elements & Isotopes ---
        AUTO_LOAD_ELEMENTS.value = configuration
                .get(ELEMENTS, "autoLoadElements", true, description("elements.autoLoadElements"))
                .setLanguageKey(languageKey("elements.autoLoadElements")).setRequiresMcRestart(true).getBoolean();

        AUTO_LOAD_ISOTOPES.value = configuration
                .get(ELEMENTS, "autoLoadIsotopes", false, description("elements.autoLoadIsotopes"))
                .setLanguageKey(languageKey("elements.autoLoadIsotopes")).setRequiresMcRestart(true).getBoolean();

        // --- Periodic Table ---
        PERIODIC_TABLE_GLOWING.value = bool(PERIODIC_TABLE, "glowingPainting", false);
        PERIODIC_TABLE_BRIGHTNESS.value = tableBrightness("posterBrightness", 0.75);
        PERIODIC_TABLE_ITEM_BRIGHTNESS.value = tableBrightness("tableItemBrightness", 0.85);
        PERIODIC_TABLE_SHADER_BRIGHTNESS.value = bool(PERIODIC_TABLE, "shaderBrightnessProfiles", true);
        PERIODIC_TABLE_REIMAGINED_WALL.value = tableBrightness("reimaginedWallBrightness", 0.60);
        PERIODIC_TABLE_REIMAGINED_ITEM.value = tableBrightness("reimaginedItemBrightness", 0.80);
        PERIODIC_TABLE_UNBOUND_WALL.value = tableBrightness("unboundWallBrightness", 0.65);
        PERIODIC_TABLE_UNBOUND_ITEM.value = tableBrightness("unboundItemBrightness", 0.80);
        PERIODIC_TABLE_BSL_WALL.value = tableBrightness("bslWallBrightness", 1.0);
        PERIODIC_TABLE_BSL_ITEM.value = tableBrightness("bslItemBrightness", 1.0);
        Property flashColor = configuration
                .get(PERIODIC_TABLE, "categoryFlashColor", "#FF0000", description("categoryFlashColor"))
                .setLanguageKey(languageKey("categoryFlashColor"))
                .setValidationPattern(java.util.regex.Pattern.compile("#?[0-9a-fA-F]{6}"));
        String hex = flashColor.getString().trim();
        if (!hex.matches("#?[0-9a-fA-F]{6}")) {
            hex = "#FF0000";
            flashColor.set(hex);
        }
        PERIODIC_TABLE_FLASH_COLOR.value = Integer.parseInt(hex.startsWith("#") ? hex.substring(1) : hex, 16);
        PERIODIC_TABLE_FLASH_COUNT.value = configuration.getInt("categoryFlashCount", PERIODIC_TABLE, 2, 0, 20,
                description("categoryFlashCount"), languageKey("categoryFlashCount"));
        PERIODIC_TABLE_FLASH_MILLIS.value = configuration.getInt("categoryFlashMillis", PERIODIC_TABLE, 220, 20, 5000,
                description("categoryFlashMillis"), languageKey("categoryFlashMillis"));

        PERIODIC_TABLE_CRAFTING.value = configuration
                .get(PERIODIC_TABLE, "enableCrafting", true, description("periodicTable.enableCrafting"))
                .setLanguageKey(languageKey("periodicTable.enableCrafting")).setRequiresMcRestart(true).getBoolean();

        // --- Atoms & 3D Exports ---
        double revealZoom = configuration.get(ATOMS, "atomRevealZoom", 1.5, description("atomRevealZoom"), 1.0, 16.0)
                .setLanguageKey(languageKey("atomRevealZoom")).getDouble();
        ATOM_REVEAL_ZOOM.value = Double.isFinite(revealZoom) ? Math.clamp(revealZoom, 1.0, 16.0) : 1.5;

        ATOM_CLOUD.value = bool(ATOMS, "atomCloud", true);
        ATOM_ORBITS.value = bool(ATOMS, "atomOrbits", true);
        ATOM_NUCLEUS.value = bool(ATOMS, "atomNucleus", true);
        ATOM_ELECTRONS.value = bool(ATOMS, "atomElectrons", true);
        ATOM_DETAILS.value = bool(ATOMS, "atomDetails", true);
        SOLID_ATOMS_ON_ZOOM.value = bool(ATOMS, "solidAtomsOnZoom", false);
        SHOW_ATOM_HOVER_LABEL.value = bool(ATOMS, "showAtomHoverLabel", true);
        CONFIRM_LARGE_CRYSTALS.value = bool(ATOMS, "confirmLargeCrystals", true);

        PREDICT_NEUTRAL_ELECTRON_CONFIGS.value = bool(ATOMS, "predictNeutralElectronConfigs", false);

        ATOM_WIDTH.value = configuration.getInt("atomWidth", ATOMS, 1000, 320, 4096, description("atomWidth"),
                languageKey("atomWidth"));
        ATOM_HEIGHT.value = configuration.getInt("atomHeight", ATOMS, 640, 240, 4096, description("atomHeight"),
                languageKey("atomHeight"));
        ATOM_FPS.value = configuration.getInt("atomFps", ATOMS, 24, 1, Integer.MAX_VALUE, description("atomFps"),
                languageKey("atomFps"));

        VIEWER_FPS.value = configuration.getInt("viewerFps", ATOMS, 0, 0, 10000, description("viewerFps"),
                languageKey("viewerFps"));
        OFFSCREEN_FPS.value = configuration.getInt("offscreenFps", ATOMS, 0, 0, 10000, description("offscreenFps"),
                languageKey("offscreenFps"));

        double atomScale = configuration.get(ATOMS, "atomTextScale", 1.0, description("atomTextScale"), 0.75, 1.5)
                .setLanguageKey(languageKey("atomTextScale")).getDouble();
        ATOM_TEXT_SCALE.value = Double.isFinite(atomScale) ? Math.clamp(atomScale, 0.75, 1.5) : 1.0;

        // --- Tooltips ---
        ENABLE_TOOLTIPS.value = bool(TOOLTIPS, "enableTooltips", true);
        SHOW_TOOLTIP_MASS.value = bool(TOOLTIPS, "showTooltipMass", true);

        TOOLTIP_SIZE.value = configuration.getInt("tooltipSize", TOOLTIPS, 64, 16, 128, description("tooltipSize"),
                languageKey("tooltipSize"));
        TOOLTIP_ATOM_MODE.value = option(TOOLTIPS, "atomPreviewMode", HudMode.HOLD, HudMode.class);

        // --- Appearance & Styling ---
        double spinSeconds = configuration.get(APPEARANCE, "spinSeconds", 6.0, description("spinSeconds"), 0.5, 60.0)
                .setLanguageKey(languageKey("spinSeconds")).getDouble();
        SPIN_SECONDS.value = Double.isFinite(spinSeconds) ? Math.clamp(spinSeconds, 0.5, 60.0) : 6.0;

        ROTATION_DIRECTION.value = option(APPEARANCE, "rotationDirection", RotationDirection.FORWARD,
                RotationDirection.class);

        JEI_CATEGORY.value = bool(RECIPE_BROWSER, "jeiCategory", true);
        RECIPE_ITEM_SLOTS.value = bool(RECIPE_BROWSER, "showItemSlots", true);
        RECIPE_CARD_WIDTH.value = configuration.getInt("cardWidth", RECIPE_BROWSER, 220, 180, 300,
                description("cardWidth"), languageKey("cardWidth"));
        RECIPE_MODEL_HEIGHT.value = configuration.getInt("cardModelHeight", RECIPE_BROWSER, 88, 48, 128,
                description("cardModelHeight"), languageKey("cardModelHeight"));
        RECIPE_NAME_LINES.value = configuration.getInt("cardNameLines", RECIPE_BROWSER, 3, 1, 4,
                description("cardNameLines"), languageKey("cardNameLines"));
        RECIPE_FORMULA_LINES.value = configuration.getInt("cardFormulaLines", RECIPE_BROWSER, 2, 1, 4,
                description("cardFormulaLines"), languageKey("cardFormulaLines"));
        RECIPE_NAME_SCALE.value = recipeScale("cardNameScale");
        RECIPE_FORMULA_SCALE.value = recipeScale("cardFormulaScale");

        Property splitTabs = configuration.get(APPEARANCE, "splitCreativeTabs", true, description("splitCreativeTabs"))
                .setLanguageKey(languageKey("splitCreativeTabs")).setRequiresMcRestart(true);
        SPLIT_CREATIVE_TABS.value = splitTabs.getBoolean();

        SPLIT_CRYSTAL_TAB.value = configuration
                .get(APPEARANCE, "separateCrystalTab", true, description("separateCrystalTab"))
                .setLanguageKey(languageKey("separateCrystalTab")).setRequiresMcRestart(true).getBoolean();

        SPLIT_POLYMER_TAB.value = configuration
                .get(APPEARANCE, "separatePolymerTab", true, description("separatePolymerTab"))
                .setLanguageKey(languageKey("separatePolymerTab")).setRequiresMcRestart(true).getBoolean();

        CREATIVE_SORT.value = option(APPEARANCE, "creativeSort", CreativeSort.NAME, CreativeSort.class);

        ELEMENT_SORT.value = option(APPEARANCE, "elementSort", CreativeSort.ATOMIC_NUMBER, CreativeSort.class);

        MESH_MIN_SEGMENTS.value = configuration.getInt("meshMinSegments", APPEARANCE, 16, 8, 128,
                description("meshMinSegments"), languageKey("meshMinSegments"));
        MESH_MAX_SEGMENTS.value = configuration.getInt("meshMaxSegments", APPEARANCE, 64, 8, 128,
                description("meshMaxSegments"), languageKey("meshMaxSegments"));
        double meshError = configuration.get(APPEARANCE, "meshPixelError", .25, description("meshPixelError"), .05, 2)
                .setLanguageKey(languageKey("meshPixelError")).getDouble();
        MESH_PIXEL_ERROR.value = Double.isFinite(meshError) ? Math.clamp(meshError, .05, 2) : .25;
        PREVIEW_ANTIALIASING.value = bool(APPEARANCE, "previewAntialiasing", true);
        PREVIEW_SAMPLES.value = configuration.getInt("previewSamples", APPEARANCE, 4, 2, 8,
                description("previewSamples"), languageKey("previewSamples"));

        CUBIC_ATOMS.value = bool(APPEARANCE, "cubicAtoms", false);

        RENDERING_MODE.value = option(APPEARANCE, "renderingMode", RenderingMode.LIVE, RenderingMode.class);

        Property textScale = configuration.get(APPEARANCE, "textScale", 1.0, description("textScale"), 0.5, 3.0)
                .setLanguageKey(languageKey("textScale"));
        double scale = textScale.getDouble();
        TEXT_SCALE.value = Double.isFinite(scale) ? Math.clamp(scale, 0.5, 3.0) : 1.0;
        if (Double.compare(scale, TEXT_SCALE.value) != 0)
            textScale.set(TEXT_SCALE.value);

        // --- World HUD ---
        WORLD_HUD_ENABLED.value = bool(WORLD_HUD, "enabled", true);
        TOPCE_CENTER_HEADERS.value = bool(WORLD_HUD, "allowTopCeHeaderCentering", false);
        configuration.getCategory(WORLD_HUD).get("allowTopCeHeaderCentering").setShowInGui(Config.class.getClassLoader()
                .getResource("mcjty/theoneprobe/rendering/ProbeInfoColumnLayout.class") != null);
        // Removed stacked-HUD options must not remain visible in existing installations.
        for (String removed : new String[]{"animateTopCeHuds", "stackedHuds", "stackedDelayMillis",
                "stackedTargetGraceMillis"})
            configuration.getCategory(WORLD_HUD).remove(removed);
        WORLD_HUD_MODE.value = option(WORLD_HUD, "mode", HudMode.HOLD, HudMode.class);
        WORLD_HUD_PROVIDER.value = option(WORLD_HUD, "provider", HudProvider.AUTO, HudProvider.class);

        // --- Save Changes ---
        if (configuration.hasChanged()) {
            configuration.save();
        }
    }

    /**
     * Migrates a property from the general configuration category to a target category.
     *
     * @param name property name string
     * @param category target category name string
     */
    private static void migrate(String name, String category) {
        if (!configuration.hasKey("general", name))
            return;
        if (!configuration.hasKey(category, name)) {
            configuration.moveProperty("general", name, category);
        } else {
            configuration.getCategory("general").remove(name);
        }
    }

    /**
     * Returns a boolean configuration property value with language keys and descriptions.
     *
     * @param category category name string
     * @param name property name string
     * @param defaultValue fallback when the setting is absent
     * @return boolean property value
     */
    /** Reads a client material preference; malformed values return to the documented default. */
    private static double tableBrightness(String name, double fallback) {
        double value = configuration.get(PERIODIC_TABLE, name, fallback, description(name), 0.25, 1.0)
                .setLanguageKey(languageKey(name)).getDouble();
        return Double.isFinite(value) ? Math.clamp(value, 0.25, 1.0) : fallback;
    }

    private static boolean bool(String category, String name, boolean defaultValue) {
        String key = category.equals(WORLD_HUD) ? "worldHud." + name : name;
        return configuration.getBoolean(name, category, defaultValue, description(key), languageKey(key));
    }

    /** Loads a readable recipe-label scale, repairing nonfinite or out-of-range edited configuration values. */
    private static double recipeScale(String name) {
        Property property = configuration.get(RECIPE_BROWSER, name, 1.0, description(name), 1.0, 1.5)
                .setLanguageKey(languageKey(name));
        double stored = property.getDouble();
        double value = Double.isFinite(stored) ? Math.clamp(stored, 1.0, 1.5) : 1.0;
        if (Double.compare(stored, value) != 0)
            property.set(value);
        return value;
    }

    /**
     * Returns an enum option configuration property value.
     *
     * @param category category name string
     * @param name property name string
     * @param defaultValue default enum value
     * @param type enum class type
     * @param <E> enum type
     * @return parsed enum value
     */
    private static <E extends Enum<E>> E option(String category, String name, E defaultValue, Class<E> type) {
        String[] values = Arrays.stream(type.getEnumConstants()).map(Enum::name).toArray(String[]::new);
        String key = category.equals(WORLD_HUD) ? "worldHud." + name : name;
        Property property = configuration.get(category, name, defaultValue.name(), description(key), values)
                .setLanguageKey(languageKey(key));
        try {
            E result = Enum.valueOf(type, property.getString().toUpperCase(Locale.ROOT));
            if (!property.getString().equals(result.name()))
                property.set(result.name());
            return result;
        } catch (IllegalArgumentException ignored) {
            property.set(defaultValue.name());
            return defaultValue;
        }
    }

    /**
     * Generates a language key string for a configuration property name.
     *
     * @param name property name string
     * @return language key string
     */
    private static String languageKey(String name) {
        return "avogadro.configuration." + name;
    }

    /** Uses the same entry as the options tooltip, avoiding a second copy of every description in Java. */
    private static String description(String name) {
        String key = languageKey(name);
        return DESCRIPTIONS.getProperty(key + ".tooltip", DESCRIPTIONS.getProperty(key, name));
    }

    /** Reads a classpath resource on both sides; dedicated servers must not load the client I18n class. */
    private static Properties loadDescriptions() {
        Properties descriptions = new Properties();
        try {
            // A partial language contribution must not hide the bundled configuration help.
            var resources = Config.class.getClassLoader().getResources("assets/avogadro/lang/en_us.lang");
            while (resources.hasMoreElements()) {
                Properties entries = new Properties();
                try (var reader = new InputStreamReader(resources.nextElement().openStream(), StandardCharsets.UTF_8)) {
                    entries.load(reader);
                }
                entries.forEach(descriptions::putIfAbsent);
            }
        } catch (IOException failure) {
            Avogadro.LOGGER.warn("Cannot read bundled configuration descriptions", failure);
        }
        return descriptions;
    }

    /** Generic thread-safe configuration value wrapper container. */
    public static final class Value<T> {

        /** Wrapped value instance. */
        private volatile T value;

        /**
         * Constructs a configuration value wrapper.
         *
         * @param value initial value
         */
        private Value(T value) {
            this.value = value;
        }

        /**
         * Returns the wrapped configuration value.
         *
         * @return current setting value
         */
        public T get() {
            return value;
        }
    }
}
