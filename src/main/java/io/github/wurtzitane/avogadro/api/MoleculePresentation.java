package io.github.wurtzitane.avogadro.api;

import java.util.Set;

import com.google.gson.JsonObject;

/**
 * Controls where a molecule appears without deleting its definition or changing its chemistry. Server pack rules supply
 * these values; a player's disabled tooltip/HUD options still take precedence over an enabled preview here.
 *
 * @param heiVisible whether to list the molecule in HEI
 * @param creativeVisible whether to list its generated sample in creative tabs
 * @param tooltips whether associated items may show molecule previews
 * @param worldHud whether blocks and fluids may show molecule previews
 * @param polymerPreviewUnits initial linear-polymer examiner length; zero uses the authored default
 * @param tags molecule grouping IDs, separate from item/fluid binding tags
 * @param heiItemSlot explicit HEI item-slot choice, or null to use the player preference
 */
public record MoleculePresentation(boolean heiVisible, boolean creativeVisible, boolean tooltips, boolean worldHud,
        int polymerPreviewUnits, Set<String> tags, Boolean heiItemSlot) {
    /**
     * Creates settings that inherit the player's HEI slot preference.
     *
     * @param heiVisible whether HEI lists the molecule
     * @param creativeVisible whether creative tabs list its generated sample
     * @param tooltips whether item tooltips may show the molecule
     * @param worldHud whether world HUDs may show the molecule
     * @param polymerPreviewUnits initial polymer length, or zero for the authored default
     * @param tags molecule grouping IDs
     */
    public MoleculePresentation(boolean heiVisible, boolean creativeVisible, boolean tooltips, boolean worldHud,
            int polymerPreviewUnits, Set<String> tags) {
        this(heiVisible, creativeVisible, tooltips, worldHud, polymerPreviewUnits, tags, null);
    }

    /** Ordinary definitions remain visible and retain their authored preview lengths. */
    public static final MoleculePresentation DEFAULT = new MoleculePresentation(true, true, true, true, 0, Set.of());
    /** Supported settings in a stable display order. */
    public static final java.util.List<String> KEYS = java.util.List.of("hei_visible", "creative_visible", "tooltips",
            "world_hud", "polymer_preview_units", "hei_item_slot");

    /** Copies caller-owned collections and rejects invalid preview lengths. */
    public MoleculePresentation {
        if (polymerPreviewUnits < 0 || polymerPreviewUnits > PolymerGeometry.MAX_UNITS)
            throw new IllegalArgumentException(
                    "polymer_preview_units must be between 0 and " + PolymerGeometry.MAX_UNITS);
        tags = Set.copyOf(tags);
    }

    /** Returns explicit setting values as JSON, with no geometry or item associations. */
    public JsonObject values() {
        var result = new JsonObject();
        result.addProperty("hei_visible", heiVisible);
        result.addProperty("creative_visible", creativeVisible);
        result.addProperty("tooltips", tooltips);
        result.addProperty("world_hud", worldHud);
        result.addProperty("polymer_preview_units", polymerPreviewUnits);
        if (heiItemSlot != null)
            result.addProperty("hei_item_slot", heiItemSlot);
        return result;
    }

    /**
     * Reads explicit presentation values. Missing values retain ordinary defaults.
     *
     * @param json values from a molecule definition
     * @param tags validated molecule tags
     * @return immutable display settings
     */
    public static MoleculePresentation fromJson(JsonObject json, Set<String> tags) {
        validateValues(json);
        return new MoleculePresentation(flag(json, "hei_visible"), flag(json, "creative_visible"),
                flag(json, "tooltips"), flag(json, "world_hud"),
                json.has("polymer_preview_units") ? json.get("polymer_preview_units").getAsInt() : 0, tags,
                json.has("hei_item_slot") ? json.get("hei_item_slot").getAsBoolean() : null);
    }

    /** Validates partial assignments before a rule can affect any definition, including rules matching nothing. */
    public static void validateValues(JsonObject json) {
        for (var entry : json.entrySet()) {
            String key = entry.getKey();
            if (!KEYS.contains(key))
                throw new IllegalArgumentException("Unknown molecule setting: " + key);
            var value = entry.getValue();
            if (key.equals("polymer_preview_units")) {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
                    throw new IllegalArgumentException(key + " must be an integer");
                int units;
                try {
                    units = value.getAsBigDecimal().intValueExact();
                } catch (ArithmeticException invalid) {
                    throw new IllegalArgumentException(key + " must be an integer", invalid);
                }
                if (units < 0 || units > PolymerGeometry.MAX_UNITS)
                    throw new IllegalArgumentException(key + " must be between 0 and " + PolymerGeometry.MAX_UNITS);
            } else if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean())
                throw new IllegalArgumentException(key + " must be a boolean");
        }
    }

    /** Missing boolean values mean enabled. */
    private static boolean flag(JsonObject json, String key) {
        return !json.has(key) || json.get(key).getAsBoolean();
    }
}
