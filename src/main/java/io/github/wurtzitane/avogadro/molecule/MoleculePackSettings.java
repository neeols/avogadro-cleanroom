package io.github.wurtzitane.avogadro.molecule;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.github.wurtzitane.avogadro.api.MoleculeClassification;
import io.github.wurtzitane.avogadro.api.MoleculePresentation;

/**
 * Applies shared display settings to matching molecules. Files run in the caller's explicit order; each file applies
 * its defaults, then its rules in array order. A later assignment replaces an earlier value for that setting only.
 * Source definitions and previously published views are never modified.
 */
public final class MoleculePackSettings {
    private MoleculePackSettings() {}

    /** One validated file and its relative, player-readable origin; no machine-specific paths are synchronized. */
    public record Layer(String source, JsonObject defaults, List<Rule> rules) {
        /** Keeps parsed rule input isolated from callers. */
        public Layer {
            MoleculePresentation.validateValues(defaults);
            if (source == null || source.isBlank())
                throw new IllegalArgumentException("Settings source is required");
            if (rules.size() > 1024)
                throw new IllegalArgumentException("At most 1024 rules per file");
            defaults = defaults.deepCopy();
            rules = List.copyOf(rules);
        }

        /** Returns a copy so callers cannot change subsequent evaluations. */
        @Override
        public JsonObject defaults() {
            return defaults.deepCopy();
        }
    }

    /** One named exception, with optional exclusions and a partial set of assignments. */
    public record Rule(String name, Selector match, Selector exclude, JsonObject values) {
        /** Copies assignments before retaining them. */
        public Rule {
            if (name == null || name.isBlank() || name.length() > 128 || match == null || values.isEmpty())
                throw new IllegalArgumentException("A rule requires a name, selector and assignments");
            MoleculePresentation.validateValues(values);
            values = values.deepCopy();
        }

        /** Returns a copy of this rule's assignments. */
        @Override
        public JsonObject values() {
            return values.deepCopy();
        }
    }

    /**
     * Matches any value within a selector list and all supplied selector lists together. An empty selector matches
     * everything; an omitted exclusion means no exclusions. Tags describe molecules, not their associated items.
     */
    public record Selector(Map<String, Set<String>> fields) {
        /** Deeply copies selection lists. */
        public Selector {
            var copied = new LinkedHashMap<String, Set<String>>();
            fields.forEach((key, value) -> {
                if (!Set.of("ids", "namespaces", "classifications", "molecule_tags").contains(key) || value.isEmpty())
                    throw new IllegalArgumentException("Invalid selector: " + key);
                var normalized = new java.util.LinkedHashSet<String>();
                for (String text : value) {
                    switch (key) {
                        case "ids", "molecule_tags" -> text = MoleculeLoader
                                .identifier(text.startsWith("#") ? text.substring(1) : text).toString();
                        case "namespaces" -> {
                            if (!text.matches("[a-z0-9_.-]+"))
                                throw new IllegalArgumentException("Invalid namespace: " + text);
                        }
                        case "classifications" -> {
                            var classification = MoleculeClassification.valueOf(text.toUpperCase(Locale.ROOT));
                            if (classification == MoleculeClassification.AUTO)
                                throw new IllegalArgumentException("Select a resolved classification");
                            text = classification.name().toLowerCase(Locale.ROOT);
                        }
                    }
                    normalized.add(text);
                }
                copied.put(key, Set.copyOf(normalized));
            });
            fields = Map.copyOf(copied);
        }

        /** Tests a fully resolved definition, so automatic classifications use its actual structure. */
        public boolean matches(MoleculeDef definition) {
            for (var entry : fields.entrySet()) {
                boolean accepted = switch (entry.getKey()) {
                    case "ids" -> entry.getValue().contains(definition.id().toString());
                    case "namespaces" -> entry.getValue().contains(definition.id().getNamespace());
                    case "classifications" -> entry.getValue()
                            .contains(MoleculeClassification.of(definition).name().toLowerCase(Locale.ROOT));
                    case "molecule_tags" ->
                        entry.getValue().stream().anyMatch(definition.presentation().tags()::contains);
                    default -> throw new IllegalStateException("Unvalidated selector");
                };
                if (!accepted)
                    return false;
            }
            return true;
        }
    }

    /** Reads an optional instance/world settings file, with the same byte bound as a molecule JSON file. */
    public static Layer read(Path path, String source) throws IOException {
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS))
            return null;
        if (Files.isSymbolicLink(path) || !Files.isRegularFile(path))
            throw new IOException("Invalid settings file: " + path);
        try (var input = Files.newInputStream(path)) {
            byte[] bytes = input.readNBytes(MoleculeResources.MAX_FILE_BYTES + 1);
            if (bytes.length > MoleculeResources.MAX_FILE_BYTES)
                throw new IOException("Settings exceed 256 KiB: " + path);
            return parse(java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes)).toString(), source);
        } catch (RuntimeException invalid) {
            throw new IOException(source + ": " + invalid.getMessage(), invalid);
        }
    }

    /** Parses and validates every rule, including ones that currently match no molecules. */
    public static Layer parse(String json, String source) {
        var root = JsonParser.parseString(json).getAsJsonObject();
        keys(root, Set.of("defaults", "rules"));
        var defaults = object(root, "defaults", new JsonObject());
        MoleculePresentation.validateValues(defaults);
        List<Rule> rules = new ArrayList<>();
        if (root.has("rules")) {
            if (!root.get("rules").isJsonArray())
                throw new IllegalArgumentException("rules must be an array");
            if (root.getAsJsonArray("rules").size() > 1024)
                throw new IllegalArgumentException("At most 1024 rules per file");
            int index = 0;
            for (var value : root.getAsJsonArray("rules")) {
                var rule = value.getAsJsonObject();
                keys(rule, Set.of("name", "match", "exclude", "set"));
                String name = "rule " + (++index);
                if (rule.has("name")) {
                    if (!rule.get("name").isJsonPrimitive() || !rule.get("name").getAsJsonPrimitive().isString())
                        throw new IllegalArgumentException("Rule name must be text");
                    name = rule.get("name").getAsString();
                    if (name.isBlank() || name.length() > 128)
                        throw new IllegalArgumentException("Rule names require 1–128 characters");
                }
                var assignments = object(rule, "set", null);
                if (assignments == null || assignments.isEmpty())
                    throw new IllegalArgumentException("Each rule needs nonempty set values");
                MoleculePresentation.validateValues(assignments);
                rules.add(new Rule(name, selector(object(rule, "match", new JsonObject())),
                        rule.has("exclude") ? selector(object(rule, "exclude", null)) : null, assignments));
            }
        }
        return new Layer(source, defaults, rules);
    }

    /** Validates exact selector values; misspelled keys never silently broaden a rule. */
    private static Selector selector(JsonObject json) {
        keys(json, Set.of("ids", "namespaces", "classifications", "molecule_tags"));
        Map<String, Set<String>> fields = new LinkedHashMap<>();
        for (var entry : json.entrySet()) {
            if (!entry.getValue().isJsonArray() || entry.getValue().getAsJsonArray().isEmpty())
                throw new IllegalArgumentException(entry.getKey() + " must be a nonempty array");
            Set<String> values = new java.util.LinkedHashSet<>();
            for (var value : entry.getValue().getAsJsonArray()) {
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
                    throw new IllegalArgumentException("Selector values must be strings");
                String text = value.getAsString();
                switch (entry.getKey()) {
                    case "ids", "molecule_tags" ->
                        text = MoleculeLoader.identifier(text.startsWith("#") ? text.substring(1) : text).toString();
                    case "namespaces" -> {
                        if (!text.matches("[a-z0-9_.-]+"))
                            throw new IllegalArgumentException("Invalid namespace: " + text);
                    }
                    case "classifications" -> {
                        var classification = MoleculeClassification.valueOf(text.toUpperCase(Locale.ROOT));
                        if (classification == MoleculeClassification.AUTO)
                            throw new IllegalArgumentException("Select a resolved classification instead of auto");
                        text = classification.name().toLowerCase(Locale.ROOT);
                    }
                }
                values.add(text);
            }
            fields.put(entry.getKey(), values);
        }
        return new Selector(fields);
    }

    /** Rejects unsupported fields so typing errors cannot silently disable an intended rule. */
    private static void keys(JsonObject json, Set<String> allowed) {
        for (String key : json.keySet())
            if (!allowed.contains(key))
                throw new IllegalArgumentException("Unknown settings field: " + key);
    }

    /** Reads a required object or returns the supplied default when the key is absent. */
    private static JsonObject object(JsonObject json, String key, JsonObject fallback) {
        if (!json.has(key))
            return fallback;
        if (!json.get(key).isJsonObject())
            throw new IllegalArgumentException(key + " must be an object");
        return json.getAsJsonObject(key);
    }

    /**
     * Writes effective display values into the synchronized JSON. Geometry, associations and tags remain intact.
     * Definition-local values are the baseline; ordered pack/instance/world rules override them.
     *
     * @param data merged definitions before policy evaluation
     * @param layers settings in increasing precedence
     * @return new resource data, or the original data when no settings files exist
     */
    public static MoleculeResources.Data apply(MoleculeResources.Data data, List<Layer> layers) {
        if (layers.isEmpty())
            return data;
        var loaded = MoleculeLoader.load(data.molecules(), data.moleculeFallbacks());
        var raw = new LinkedHashMap<>(loaded.raw());
        loaded.definitions().forEach((id, definition) -> {
            var values = definition.presentation().values();
            var sources = new JsonObject();
            for (String key : MoleculePresentation.KEYS)
                sources.addProperty(key, "definition/default");
            for (Layer layer : layers) {
                assign(values, sources, layer.defaults, layer.source + " / defaults");
                for (Rule rule : layer.rules)
                    if (rule.match.matches(definition) && (rule.exclude == null || !rule.exclude.matches(definition)))
                        assign(values, sources, rule.values, layer.source + " / " + rule.name);
            }
            var json = JsonParser.parseString(raw.get(id)).getAsJsonObject();
            json.add("presentation", values);
            raw.put(id, json.toString());
        });
        return new MoleculeResources.Data(raw, data.itemTags(), data.fluidTags());
    }

    /** Explains installed rules on demand without adding diagnostic fields to molecule settings or network data. */
    public static Map<String, String> explain(MoleculeDef definition, List<Layer> layers) {
        var values = definition.presentation().values();
        var sources = new JsonObject();
        for (String key : MoleculePresentation.KEYS)
            sources.addProperty(key, "definition/default");
        for (Layer layer : layers) {
            assign(values, sources, layer.defaults, layer.source + " / defaults");
            for (Rule rule : layer.rules)
                if (rule.match.matches(definition) && (rule.exclude == null || !rule.exclude.matches(definition)))
                    assign(values, sources, rule.values, layer.source + " / " + rule.name);
        }
        Map<String, String> result = new LinkedHashMap<>();
        sources.entrySet().forEach(entry -> result.put(entry.getKey(), entry.getValue().getAsString()));
        return java.util.Collections.unmodifiableMap(result);
    }

    /** Replaces only explicitly assigned settings and records the rule that supplied each value. */
    private static void assign(JsonObject values, JsonObject sources, JsonObject assignments, String source) {
        assignments.entrySet().forEach(entry -> {
            values.add(entry.getKey(), entry.getValue().deepCopy());
            sources.addProperty(entry.getKey(), source);
        });
    }
}
