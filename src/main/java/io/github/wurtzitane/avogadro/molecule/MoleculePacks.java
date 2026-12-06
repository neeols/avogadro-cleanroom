package io.github.wurtzitane.avogadro.molecule;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

import com.google.gson.JsonParser;

/**
 * Reads server-installed molecule packs without extracting archives or enabling client assets. Packs are ordered by
 * their case-sensitive filename. A name ending in {@code .disabled} is ignored. All enabled packs must be readable and
 * valid before a reload can publish any changes.
 */
public final class MoleculePacks {
    /**
     * Bounds include unrelated archive entries, preventing an assets-heavy archive from bypassing enumeration limits.
     */
    static final int MAX_ENTRIES = 16384, MAX_FILE_BYTES = 256 * 1024;
    /** Each pack may contribute at most 32 MiB of JSON; a directory of packs may contribute at most 64 MiB. */
    static final long MAX_BYTES = 32L * 1024 * 1024;

    private MoleculePacks() {}

    /**
     * Checks several pack directories as one collection before distribution, without installing any definitions. Later
     * directories and later filenames win. Supply external copy dependencies in base; missing dependencies reject the
     * check instead of silently dropping a pack definition. This method does not load client resources.
     *
     * @param directories pack roots in increasing precedence
     * @param base definitions and tags supplied by the intended host mods
     * @return exact combined synchronization budget after applying pack rules
     * @throws IOException if any pack is unreadable or invalid
     */
    public static MoleculeSync.Budget check(List<Path> directories, MoleculeResources.Data base) throws IOException {
        var packs = new ArrayList<Pack>();
        var settings = new ArrayList<MoleculePackSettings.Layer>();
        var accumulator = new MoleculeResources.Accumulator(base);
        for (Path directory : directories)
            for (Pack pack : read(directory)) {
                packs.add(pack);
                accumulator.add(pack.data());
                if (pack.settings() != null)
                    settings.add(pack.settings());
            }
        var combined = accumulator.toData();
        validate(packs, combined);
        try {
            var selected = MoleculePackSettings.apply(combined, settings);
            var loaded = MoleculeLoader.load(selected.molecules(), selected.moleculeFallbacks());
            MoleculeResources.parseTags(selected.itemTags());
            MoleculeResources.parseTags(selected.fluidTags());
            return MoleculeSync
                    .measure(new MoleculeResources.Data(loaded.raw(), selected.itemTags(), selected.fluidTags()));
        } catch (RuntimeException invalid) {
            throw new IOException("Pack check failed: " + invalid.getMessage(), invalid);
        }
    }

    /** A named immutable contribution retained for diagnostics and validation of overridden definitions. */
    record Pack(Path path, MoleculeResources.Data data, MoleculePackSettings.Layer settings) {
        /** Existing callers may supply chemistry without a settings file. */
        Pack(Path path, MoleculeResources.Data data) {
            this(path, data, null);
        }
    }

    /**
     * Reads direct child directories and ZIPs. No directory means an empty contribution.
     *
     * @param directory instance or world pack directory
     * @return packs in increasing filename order; later packs have higher precedence
     * @throws IOException for malformed, oversized, linked or unreadable enabled packs
     */
    static List<Pack> read(Path directory) throws IOException {
        if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS))
            return List.of();
        if (Files.isSymbolicLink(directory) || !Files.isDirectory(directory))
            throw new IOException("Invalid pack directory: " + directory);
        List<Pack> packs = new ArrayList<>();
        long bytes = 0;
        try (var children = Files.list(directory)) {
            var candidates = children.limit(MAX_ENTRIES + 1L).toList();
            if (candidates.size() > MAX_ENTRIES)
                throw new IOException("Too many entries in pack directory: " + directory);
            for (Path path : candidates.stream().sorted(java.util.Comparator.comparing(p -> p.getFileName().toString()))
                    .toList()) {
                String name = path.getFileName().toString();
                if (name.endsWith(".disabled"))
                    continue;
                if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)
                        && !name.toLowerCase(java.util.Locale.ROOT).endsWith(".zip"))
                    continue;
                if (packs.size() >= 128)
                    throw new IOException("Too many molecule packs in " + directory + " (maximum 128)");
                Map<String, String> entries = readPack(path);
                bytes += entries.values().stream().mapToLong(s -> s.getBytes(StandardCharsets.UTF_8).length).sum();
                if (bytes > 2 * MAX_BYTES)
                    throw new IOException("Molecule packs exceed 64 MiB in " + directory);
                try {
                    String settings = entries.remove("avogadro-settings.json");
                    packs.add(new Pack(path, MoleculeResources.packEntries(entries), settings == null
                            ? null
                            : MoleculePackSettings.parse(settings, path.getFileName() + "/avogadro-settings.json")));
                } catch (RuntimeException invalid) {
                    throw new IOException(path + ": " + invalid.getMessage(), invalid);
                }
            }
        }
        return List.copyOf(packs);
    }

    /**
     * Uses the existing layer accumulator so tag append/replace and invalid-override fallbacks retain their semantics.
     */
    static MoleculeResources.Data merge(List<Pack> packs) {
        var result = new MoleculeResources.Accumulator(MoleculeResources.Data.empty());
        packs.forEach(pack -> result.add(pack.data));
        return result.toData();
    }

    /**
     * Validates even shadowed pack definitions against the real combined copy sources. Legacy non-pack sources retain
     * their tolerant loader behavior. No pack definition may silently fall back to an older same-ID definition.
     */
    static void validate(List<Pack> packs, MoleculeResources.Data context) throws IOException {
        for (Pack pack : packs) {
            try {
                var raw = new LinkedHashMap<>(context.molecules());
                raw.putAll(pack.data.molecules());
                var fallbacks = new LinkedHashMap<>(context.moleculeFallbacks());
                pack.data.molecules().keySet().forEach(fallbacks::remove);
                var errors = new ArrayList<String>();
                var loaded = MoleculeLoader.load(raw, fallbacks, errors::add);
                for (var entry : pack.data.molecules().entrySet()) {
                    if (!entry.getValue().equals(loaded.raw().get(entry.getKey())))
                        throw new IllegalArgumentException(entry.getKey() + ": " + String.join("; ", errors));
                }
                pack.data.itemTags().values().forEach(MoleculeResources::tagObject);
                pack.data.fluidTags().values().forEach(MoleculeResources::tagObject);
            } catch (RuntimeException invalid) {
                throw new IOException(pack.path + ": " + invalid.getMessage(), invalid);
            }
        }
    }

    /** Bounded UTF-8 reads are shared by directory and archive inputs; compressed sizes are never trusted. */
    private static String text(InputStream stream) throws IOException {
        byte[] bytes = stream.readNBytes(MAX_FILE_BYTES + 1);
        if (bytes.length > MAX_FILE_BYTES)
            throw new IOException("JSON exceeds 256 KiB");
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
    }

    /** Rejects traversal, absolute paths, alternate separators and duplicate archive names before reading content. */
    private static void path(String name) throws IOException {
        if (name.isEmpty() || name.startsWith("/") || name.contains("\\") || name.contains(":"))
            throw new IOException("Invalid pack entry: " + name);
        String value = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
        if (value.split("/", -1).length > 64)
            throw new IOException("Pack path exceeds 64 levels: " + name);
        for (String part : value.split("/", -1))
            if (part.isEmpty() || part.equals(".") || part.equals(".."))
                throw new IOException("Invalid pack entry: " + name);
    }

    /** Reads only metadata and supported data JSON; assets remain solely in the client resource-pack pipeline. */
    private static Map<String, String> readPack(Path source) throws IOException {
        var entries = new LinkedHashMap<String, String>();
        var seen = new HashSet<String>();
        long[] bytes = {0};
        String metadata = null;
        try {
            if (Files.isSymbolicLink(source))
                throw new IOException("Symbolic pack links are not supported");
            if (Files.isDirectory(source)) {
                try (var paths = Files.walk(source)) {
                    var iterator = paths.iterator();
                    int count = 0;
                    while (iterator.hasNext()) {
                        Path file = iterator.next();
                        if (file.equals(source))
                            continue;
                        if (++count > MAX_ENTRIES)
                            throw new IOException("Too many pack entries (maximum 16384)");
                        if (Files.isSymbolicLink(file))
                            throw new IOException("Symbolic pack entry: " + file);
                        String name = source.relativize(file).toString().replace('\\', '/');
                        path(name);
                        if (Files.isRegularFile(file) && relevant(name)) {
                            try (var input = Files.newInputStream(file)) {
                                String json = text(input);
                                if (name.equals("pack.mcmeta"))
                                    metadata = json;
                                else
                                    add(entries, name, json, bytes);
                            } catch (Exception invalid) {
                                throw new IOException(name + ": " + invalid.getMessage(), invalid);
                            }
                        }
                    }
                }
            } else {
                try (var zip = new ZipFile(source.toFile())) {
                    var iterator = zip.entries();
                    while (iterator.hasMoreElements()) {
                        var entry = iterator.nextElement();
                        String name = entry.getName();
                        path(name);
                        if (!seen.add(name))
                            throw new IOException("Duplicate pack entry: " + name);
                        if (seen.size() > MAX_ENTRIES)
                            throw new IOException("Too many pack entries (maximum 16384)");
                        if (!entry.isDirectory() && relevant(name)) {
                            try (var input = zip.getInputStream(entry)) {
                                String json = text(input);
                                if (name.equals("pack.mcmeta"))
                                    metadata = json;
                                else
                                    add(entries, name, json, bytes);
                            } catch (Exception invalid) {
                                throw new IOException(name + ": " + invalid.getMessage(), invalid);
                            }
                        }
                    }
                }
            }
            if (metadata == null)
                throw new IOException("Missing pack.mcmeta at pack root");
            var pack = JsonParser.parseString(metadata).getAsJsonObject().getAsJsonObject("pack");
            if (pack == null || !pack.has("pack_format") || !pack.get("pack_format").isJsonPrimitive()
                    || !pack.get("pack_format").getAsJsonPrimitive().isNumber()
                    || !pack.get("pack_format").getAsString().equals("3") || !pack.has("description")
                    || !pack.get("description").isJsonPrimitive()
                    || !pack.get("description").getAsJsonPrimitive().isString())
                throw new IOException("pack.mcmeta requires pack.pack_format: 3 and a string pack.description");
            return entries;
        } catch (Exception invalid) {
            throw new IOException(source + ": " + invalid.getMessage(), invalid);
        }
    }

    /** The existing molecule and tag directory names, under a strictly validated namespace. */
    private static boolean relevant(String name) {
        return name.equals("pack.mcmeta") || name.equals("avogadro-settings.json")
                || name.matches("data/[^/]+/(molecules|tags/items|tags/fluids)/.+\\.json");
    }

    /** Checks syntax and shared tag contracts before an accumulator can tolerate or hide an invalid resource. */
    private static void add(Map<String, String> entries, String name, String json, long[] bytes) throws IOException {
        bytes[0] += json.getBytes(StandardCharsets.UTF_8).length;
        if (bytes[0] > MAX_BYTES)
            throw new IOException("Pack JSON exceeds 32 MiB");
        JsonParser.parseString(json).getAsJsonObject();
        if (name.matches("data/[^/]+/tags/(items|fluids)/.+"))
            MoleculeResources.tagObject(json);
        entries.put(name.equals("avogadro-settings.json") ? name : name.substring(5), json);
    }
}
