package io.github.wurtzitane.avogadro.cas;

import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import com.google.gson.*;

import io.github.wurtzitane.avogadro.api.ElementCatalog;
import io.github.wurtzitane.avogadro.api.MoleculeBuilder;
import io.github.wurtzitane.avogadro.api.MoleculeSpec;
import io.github.wurtzitane.avogadro.molecule.MoleculeLoader;

import org.apache.commons.lang3.StringEscapeUtils;

/** CAS requests and definition generation shared by the client command and standalone launcher. */
public final class CasService {
    /** A user-facing error generated locally, containing no authentication headers or remote response body. */
    public static final class Problem extends IllegalArgumentException {
        /** Retains a safe explanation supplied by the command implementation. */
        public Problem(String message) {
            super(message);
        }
    }
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern NAME_TAG = Pattern.compile("</?[a-zA-Z][a-zA-Z0-9]*(?:\\s+[^<>]*)?/?>");
    private static final Set<String> SWITCHES = Set.of("--dry-run", "--overwrite", "--generate-item",
            "--no-generate-item");
    private static final Set<String> BINDINGS = Set.of("--item", "--fluid", "--item-tag", "--fluid-tag", "--material");
    private final Path root;
    private final Consumer<MoleculeSpec> preview;
    /** One application-owned transport avoids retaining a selector thread for each command. */
    private static final HttpClient DEFAULT_HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final HttpClient http;
    /** Supplies the installation root and optional host-owned preview callback. */
    public CasService(Path root, Consumer<MoleculeSpec> preview) {
        this(root, preview, DEFAULT_HTTP);
    }

    /** Test transport injection stays package-local; production requests always use the official HTTPS origin. */
    CasService(Path root, Consumer<MoleculeSpec> preview, HttpClient http) {
        this.root = root.toAbsolutePath().normalize();
        this.preview = preview;
        this.http = http;
    }

    /** Short plain-text help pages shared with the standalone tool; the client adds colors and navigation links. */
    public static List<String> help(String topic) {
        return switch (topic) {
            case "commands" -> List.of("CAS — Search and import", "Commands below omit the cas prefix.",
                    "  search <query> [--page N] — Find compounds", "  names <CAS RN> — List available names",
                    "  preview <CAS RN> — Preview a structure", "  import <CAS RN> — Save a molecule JSON",
                    "  import-list <file> — Import a list of CAS RNs", "Example: cas preview 50-78-2");
            case "options" -> List.of("CAS — Import names and IDs", "Use with import; batches keep primary names.",
                    "  --synonym N — Choose a name; 0 is primary", "  --name NAME — Set the display name",
                    "  --filename NAME — Set the JSON filename", "  --namespace ID — Set the molecule namespace",
                    "  --id ID — Set the molecule ID", "Quote names containing spaces.");
            case "files" -> List.of("CAS — Import files and safety", "Add these options after import or import-list.",
                    "  --directory PATH — Choose the output folder", "  --offline PATH — Read a saved CAS response",
                    "  --dry-run — Check without saving files", "  --overwrite — Allow replacing existing files",
                    "Batches cannot use --offline.", "Existing files are protected by default.");
            case "items" -> List.of("CAS — Samples and bindings",
                    "  --generate-item — Add a sample to the creative tab",
                    "  --no-generate-item — Turn off sample generation", "  --item SELECTOR — Bind an existing item",
                    "  --fluid SELECTOR — Bind an existing fluid", "  --item-tag ID — Bind an item tag",
                    "  --fluid-tag ID — Bind a fluid tag", "  --material ID — Bind a GregTech material");
            case "presentation" ->
                List.of("CAS — Presentation and batches", "  --hei-item-slot true|false — Show or hide the HEI slot",
                        "  --match-containers true|false — Match filled containers",
                        "Batch entries can have their own options in JSON.",
                        "Use objects with rn and options, or plain CAS numbers.");
            case "tools" -> List.of("CAS — Setup, jobs and cache", "Commands below omit the cas prefix.",
                    "  configure — Set up your API key", "  status — Check the current operation",
                    "  cancel — Cancel the current operation", "  cache open — Show the cache folder",
                    "  cache clear --yes — Delete cached responses", "Clearing the cache keeps imported molecules.");
            default -> throw new Problem("Unknown help page. Use cas help for available pages.");
        };
    }

    /** Options that have an effect for each operation, in display order. */
    public static List<String> options(String command) {
        return switch (command) {
            case "search" -> List.of("--page");
            case "names" -> List.of("--offline");
            case "preview" -> List.of("--synonym", "--name", "--namespace", "--id", "--offline");
            case "import" -> List.of("--synonym", "--name", "--filename", "--namespace", "--id", "--directory",
                    "--offline", "--dry-run", "--overwrite", "--generate-item", "--no-generate-item", "--item",
                    "--fluid", "--item-tag", "--fluid-tag", "--material", "--hei-item-slot", "--match-containers");
            case "import-list" -> List.of("--namespace", "--directory", "--dry-run", "--overwrite", "--generate-item",
                    "--no-generate-item", "--hei-item-slot", "--match-containers");
            default -> List.of();
        };
    }

    /** Whether an option uses the following argument. */
    public static boolean takesValue(String option) {
        return !SWITCHES.contains(option);
    }

    /** Whether an option accepts multiple selectors in a single command. */
    public static boolean repeatable(String option) {
        return BINDINGS.contains(option);
    }

    private record Arguments(Map<String, String> values, Map<String, List<String>> bindings, List<String> position) {
    }

    private record BatchImport(String rn, Arguments options) {
    }

    private static Arguments parseArguments(List<String> args, List<String> allowed) {
        var values = new HashMap<String, String>();
        var bindings = new HashMap<String, List<String>>();
        var position = new ArrayList<String>();
        for (int i = 0; i < args.size(); i++) {
            String flag = args.get(i);
            if (!flag.startsWith("--")) {
                position.add(flag);
                continue;
            }
            if (!allowed.contains(flag)) {
                throw new Problem("Option is unavailable for this command: " + flag);
            }
            if (takesValue(flag)
                    && (i + 1 == args.size() || args.get(i + 1).isBlank() || args.get(i + 1).startsWith("--"))) {
                throw new Problem("Missing value for " + flag);
            }
            String value = takesValue(flag) ? args.get(++i) : "true";
            if (repeatable(flag)) {
                bindings.computeIfAbsent(flag, ignored -> new ArrayList<>()).add(value);
                continue;
            }
            if (flag.equals("--no-generate-item")) {
                flag = "--generate-item";
                value = "false";
            }
            if ((flag.equals("--hei-item-slot") || flag.equals("--match-containers")) && !value.equals("true")
                    && !value.equals("false")) {
                throw new Problem(flag + " expects true or false");
            }
            if (values.putIfAbsent(flag, value) != null) {
                throw new Problem("Duplicate option: " + flag);
            }
        }
        bindings.replaceAll((flag, selectors) -> List.copyOf(selectors));
        return new Arguments(Map.copyOf(values), Map.copyOf(bindings), List.copyOf(position));
    }

    /** Processes the same argument vector in both hosts. Keys are read only from the environment or local key file. */
    public void execute(String[] input, Consumer<String> out) throws Exception {
        execute(input, out, (message, directory) -> out.accept(message));
    }

    /** Reports directory destinations separately so a host can add a local link. */
    public void execute(String[] input, Consumer<String> out, BiConsumer<String, Path> directoryOut) throws Exception {
        var args = new ArrayList<>(List.of(input));
        if (!args.isEmpty() && args.getFirst().equals("cas"))
            args.removeFirst();
        if (args.isEmpty() || args.getFirst().equals("help")) {
            if (args.size() > 2)
                throw new Problem("Use cas help <page>");
            help(args.size() < 2 ? "commands" : args.get(1)).forEach(out);
            out.accept("More: cas help options, files, items, presentation or tools");
            return;
        }
        String command = args.removeFirst();
        if (command.equals("configure")) {
            out.accept("Set CAS_API_KEY in the environment, or store only your key in "
                    + root.resolve("config/avogadro/cas-api-key"));
            return;
        }
        if (command.equals("cache") && args.equals(List.of("open"))) {
            Path directory = Files.createDirectories(cache());
            directoryOut.accept(directory.toString(), directory);
            return;
        }
        if (command.equals("cache")) {
            if (!args.equals(List.of("clear", "--yes")))
                throw new Problem("Use cas cache clear --yes; imported definitions are retained");
            int removed = 0;
            if (Files.isDirectory(cache()))
                try (var files = Files.list(cache())) {
                    for (Path file : files.filter(Files::isRegularFile).toList()) {
                        String name = file.getFileName().toString();
                        if (name.matches("[0-9]{2,7}-[0-9]{2}-[0-9]\\.json")
                                || name.matches("[0-9]{2,7}-[0-9]{2}-[0-9]\\.metadata\\.json")
                                || name.endsWith(".json.import.json")) {
                            Files.delete(file);
                            removed++;
                        }
                    }
                }
            out.accept("Removed " + removed + " CAS cache files; imported molecule files were retained.");
            return;
        }
        if (command.equals("status") || command.equals("cancel")) {
            out.accept("Standalone operations run in the foreground; Ctrl+C cancels the current process.");
            return;
        }
        Arguments parsed = parseArguments(args, options(command));
        var options = parsed.values();
        var position = parsed.position();
        if (command.equals("import-list")) {
            if (position.isEmpty())
                throw new Problem("Supply a list file or JSON array");
            String supplied = String.join(" ", position);
            String inputText = supplied;
            if (!supplied.stripLeading().startsWith("[")) {
                if (position.size() != 1)
                    throw new Problem("Quote paths containing spaces");
                Path list = root.resolve(position.getFirst());
                if (Files.size(list) > 1024 * 1024)
                    throw new Problem("List exceeds 1 MiB");
                inputText = Files.readString(list);
            }
            for (var entry : batchImports(inputText, options)) {
                if (Thread.currentThread().isInterrupted())
                    throw new InterruptedException();
                importRecord(record(entry.rn(), entry.options().values()), entry.options(), out, directoryOut);
            }
            return;
        }
        if (command.equals("search")) {
            if (position.isEmpty())
                throw new Problem("Enter a search query");
            int page = Integer.parseInt(options.getOrDefault("--page", "1"));
            if (page < 1 || page > 10000)
                throw new Problem("Page out of range");
            var result = JsonParser
                    .parseString(request(
                            "search?q=" + encode(String.join(" ", position)) + "&size=20&offset=" + ((page - 1) * 20)))
                    .getAsJsonObject();
            out.accept("Matches: " + result.get("count"));
            for (var item : result.getAsJsonArray("results")) {
                var row = item.getAsJsonObject();
                out.accept(string(row, "rn") + "  " + plainName(string(row, "name")));
            }
            return;
        }
        if (!Set.of("names", "preview", "import").contains(command) || position.size() != 1)
            throw new Problem("Use cas help");
        JsonObject record = record(position.getFirst(), options);
        if (command.equals("names")) {
            var names = names(record);
            for (int i = 0; i < names.size(); i++)
                out.accept(i + ": " + names.get(i));
            return;
        }
        if (command.equals("preview")) {
            if (preview == null)
                out.accept(JSON.toJson(JsonParser.parseString(definition(record, options).json())));
            else
                preview.accept(definition(record, options));
            return;
        }
        importRecord(record, parsed, out, directoryOut);
    }

    /** Parses a bounded text list or JSON array of explicit CAS identifiers before any request is made. */
    public static List<String> identifiers(String input) {
        return batchImports(input, Map.of()).stream().map(BatchImport::rn).distinct().toList();
    }

    private static List<BatchImport> batchImports(String input, Map<String, String> defaults) {
        if (input.length() > 1024 * 1024)
            throw new Problem("List exceeds 1 MiB");
        String text = input.strip();
        if (text.startsWith("\ufeff"))
            text = text.substring(1).strip();
        var result = new LinkedHashSet<BatchImport>();
        if (text.startsWith("[")) {
            JsonArray array;
            try {
                array = JsonParser.parseString(text).getAsJsonArray();
            } catch (JsonParseException | IllegalStateException invalid) {
                throw new Problem("Supply a valid JSON array");
            }
            if (array.size() > 1000)
                throw new Problem("At most 1000 entries per batch");
            var entryFlags = new ArrayList<>(options("import"));
            entryFlags.remove("--offline");
            for (var element : array) {
                if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                    result.add(batchEntry(element.getAsString(), defaults, List.of(), entryFlags));
                    continue;
                }
                if (!element.isJsonObject()) {
                    throw new Problem("Use a CAS number string or an object with rn and options");
                }
                var object = element.getAsJsonObject();
                if (!object.has("rn") || !Set.of("rn", "options").containsAll(object.keySet())
                        || !object.get("rn").isJsonPrimitive() || !object.getAsJsonPrimitive("rn").isString()) {
                    throw new Problem("Each import object needs a CAS number string in rn");
                }
                var flags = new ArrayList<String>();
                if (object.has("options")) {
                    if (!object.get("options").isJsonArray()) {
                        throw new Problem("Entry options must be an array of command arguments");
                    }
                    for (var flag : object.getAsJsonArray("options")) {
                        if (!flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isString()) {
                            throw new Problem("Every entry option and value must be a string");
                        }
                        flags.add(flag.getAsString());
                    }
                }
                result.add(batchEntry(object.get("rn").getAsString(), defaults, flags, entryFlags));
            }
        } else {
            for (String line : text.split("\\R")) {
                String value = line.trim();
                if (!value.isEmpty() && !value.startsWith("#"))
                    result.add(batchEntry(value, defaults, List.of(), List.of()));
            }
        }
        if (result.isEmpty() || result.size() > 1000)
            throw new Problem("Supply 1–1000 CAS entries");
        return List.copyOf(result);
    }

    private static BatchImport batchEntry(String rn, Map<String, String> defaults, List<String> args,
            List<String> entryFlags) {
        rn = rn.strip();
        if (!rn.matches("[0-9]{2,7}-[0-9]{2}-[0-9]")) {
            throw new Problem("Every entry must be a dashed CAS number");
        }
        Arguments parsed = parseArguments(args, entryFlags);
        if (!parsed.position().isEmpty()) {
            throw new Problem("Entry options accept flags and their values only");
        }
        var values = new HashMap<>(defaults);
        values.putAll(parsed.values());
        return new BatchImport(rn, new Arguments(Map.copyOf(values), parsed.bindings(), List.of()));
    }

    /** Reads bounded original detail bytes and keeps provenance separate from the unchanged response. */
    private JsonObject record(String rn, Map<String, String> options) throws Exception {
        if (options.containsKey("--offline")) {
            Path path = root.resolve(options.get("--offline"));
            if (Files.size(path) > 4 * 1024 * 1024)
                throw new Problem("Response too large");
            return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        }
        if (!rn.matches("[0-9]{2,7}-[0-9]{2}-[0-9]"))
            throw new Problem("Use a dashed CAS registry number");
        String raw = request("detail?cas_rn=" + encode(rn));
        JsonObject result = JsonParser.parseString(raw).getAsJsonObject();
        if (!rn.equals(string(result, "rn")))
            throw new Problem("CAS returned a different registry number");
        atomic(cache().resolve(rn + ".json"), raw.getBytes(StandardCharsets.UTF_8), true);
        JsonObject provenance = new JsonObject();
        provenance.addProperty("source", "https://commonchemistry.cas.org/detail?cas_rn=" + rn);
        provenance.addProperty("retrieved", java.time.Instant.now().toString());
        provenance.addProperty("sha256", java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8))));
        provenance.addProperty("license", "https://creativecommons.org/licenses/by-nc/4.0/");
        atomic(cache().resolve(rn + ".metadata.json"), JSON.toJson(provenance).getBytes(StandardCharsets.UTF_8), true);
        return result;
    }

    private static String plainName(String name) {
        return StringEscapeUtils.unescapeHtml4(NAME_TAG.matcher(name).replaceAll("")).strip();
    }

    /** Returns the primary name at index zero, followed by distinct CAS synonyms, in plain text. */
    public static List<String> names(JsonObject record) {
        var names = new LinkedHashSet<String>();
        String primary = plainName(string(record, "name"));
        if (primary.isBlank())
            throw new Problem("Record has no name");
        names.add(primary);
        if (record.has("synonyms")) {
            for (var synonym : record.getAsJsonArray("synonyms")) {
                String name = plainName(synonym.getAsString());
                if (!name.isBlank()) {
                    names.add(name);
                }
            }
        }
        return List.copyOf(names);
    }

    /** Validates the complete imported structure using the ordinary public Java builder. */
    public static MoleculeSpec definition(JsonObject record, Map<String, String> options) {
        return definition(record, options, Map.of());
    }

    private static MoleculeSpec definition(JsonObject record, Map<String, String> options,
            Map<String, List<String>> bindings) {
        var names = names(record);
        int selected = Integer.parseInt(options.getOrDefault("--synonym", "0"));
        if (selected < 0 || selected >= names.size())
            throw new Problem("Synonym index out of range; use cas names first");
        String name = options.getOrDefault("--name", names.get(selected));
        String smiles = string(record, "smile");
        if (smiles.isBlank())
            smiles = string(record, "canonicalSmile");
        if (smiles.isBlank())
            throw new Problem("CAS record has no supported SMILES structure");
        String id = options.getOrDefault("--id",
                options.getOrDefault("--namespace", "imported") + ":"
                        + (options.containsKey("--filename")
                                ? filename(options.get("--filename").replaceFirst("\\.json$", ""))
                                : filename(name)));
        var builder = new MoleculeBuilder(id).name(name).smiles(smiles);
        if (options.containsKey("--generate-item")) {
            builder.generateItem(Boolean.parseBoolean(options.get("--generate-item")));
        }
        if (options.containsKey("--hei-item-slot")) {
            builder.heiItemSlot(Boolean.parseBoolean(options.get("--hei-item-slot")));
        }
        if (options.containsKey("--match-containers")) {
            builder.matchContainers(Boolean.parseBoolean(options.get("--match-containers")));
        }
        bindings.forEach((option, selectors) -> {
            Object[] values = selectors.toArray();
            switch (option) {
                case "--item" -> builder.items(values);
                case "--fluid" -> builder.fluids(values);
                case "--item-tag" -> builder.itemTags(values);
                case "--fluid-tag" -> builder.fluidTags(values);
                case "--material" -> builder.materials(values);
                default -> throw new IllegalStateException("Unexpected CAS binding option " + option);
            }
        });
        MoleculeSpec spec = builder.build();
        var loaded = MoleculeLoader.load(Map.of(spec.id(), spec.json()), Map.of(), ignored -> {});
        var definition = loaded.definitions().get(spec.id());
        if (definition == null)
            throw new Problem("Unsupported CAS structure");
        var structure = definition.structure();
        var configured = new HashSet<String>();
        for (int index = 0; index < structure.atoms().size(); index++) {
            String symbol = structure.atoms().get(index).element().symbol();
            if (symbol.equals("*")) {
                continue;
            }
            boolean first = configured.add(symbol);
            Integer isotope = structure.isotopeMasses().get(index);
            if (!first && isotope == null) {
                continue;
            }
            var element = ElementCatalog.bySymbol(symbol);
            int protons = element.atomicNumber();
            int[] shells = element.electronShells().stream().mapToInt(Integer::intValue).toArray();
            if (first) {
                builder.element(symbol, protons, element.referenceMassNumber() - protons, shells);
            }
            if (isotope != null && isotope >= protons && isotope - protons <= 10000) {
                builder.atomConfiguration(index, protons, isotope - protons, 0, shells);
            }
        }
        return builder.build();
    }

    private void importRecord(JsonObject record, Arguments arguments, Consumer<String> out,
            BiConsumer<String, Path> directoryOut) throws Exception {
        var options = arguments.values();
        MoleculeSpec spec = definition(record, options, arguments.bindings());
        String name = JsonParser.parseString(spec.json()).getAsJsonObject().get("name").getAsString();
        String filename = options.containsKey("--filename")
                ? filename(options.get("--filename").replaceFirst("\\.json$", "")) + ".json"
                : spec.id().getPath() + ".json";
        if (!filename.endsWith(".json"))
            filename += ".json";
        if (!filename.matches("[a-zA-Z0-9_.-]+\\.json") || filename.startsWith("."))
            throw new Problem("Use a plain JSON filename without directories");
        Path directory = options.containsKey("--directory")
                ? root.resolve(options.get("--directory"))
                : root.resolve("config/avogadro/server/data/" + spec.id().getNamespace() + "/molecules");
        Path target = directory.resolve(filename).toAbsolutePath().normalize();
        if (!options.containsKey("--directory")
                && !filename.substring(0, filename.length() - 5).equals(spec.id().getPath()))
            throw new Problem("Default-directory filename must match the molecule ID path");
        JsonObject output = JsonParser.parseString(spec.json()).getAsJsonObject();
        String destination = spec.id() + " → " + target;
        if (options.containsKey("--dry-run")) {
            if (Files.isDirectory(target.getParent())) {
                directoryOut.accept(destination, target.getParent());
            } else {
                out.accept(destination);
            }
            return;
        }
        atomic(target, (JSON.toJson(output) + "\n").getBytes(StandardCharsets.UTF_8),
                options.containsKey("--overwrite"));
        directoryOut.accept(destination, target.getParent());
        JsonObject meta = new JsonObject();
        meta.addProperty("cas", string(record, "rn"));
        meta.addProperty("definition", target.toString());
        meta.addProperty("conversion",
                "CAS SMILES converted using Avogadro MoleculeBuilder; CAS Common Chemistry, CC BY-NC 4.0");
        atomic(cache().resolve(filename + ".import.json"), JSON.toJson(meta).getBytes(StandardCharsets.UTF_8), true);
        if (options.containsKey("--directory")) {
            out.accept("Saved. For a custom folder, put the definition in a loaded molecule pack before reloading.");
        }
        out.accept("Run /avogadro reload or reopen your local world to register imported molecules.");
    }

    /** Produces a portable, deterministic file stem without silently changing the display name. */
    public static String filename(String name) {
        String value = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
        if (value.isEmpty() || value.length() > 120 || value.matches("con|prn|aux|nul|com[0-9]|lpt[0-9]"))
            throw new Problem("Choose a shorter portable name with --name");
        return value;
    }

    private Path cache() {
        return root.resolve("data/avogadro/cas");
    }

    private static String string(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : "";
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private String request(String query) throws Exception {
        String key = System.getenv("CAS_API_KEY");
        if (key == null || key.isBlank()) {
            Path p = root.resolve("config/avogadro/cas-api-key");
            if (Files.isRegularFile(p) && Files.size(p) < 4096)
                key = Files.readString(p).trim();
        }
        if (key == null || key.isBlank() || key.contains("\n") || key.contains("\r"))
            throw new Problem("Configure a local CAS API key first; use cas configure");
        for (int attempt = 0; attempt < 3; attempt++) {
            var request = HttpRequest.newBuilder(URI.create("https://commonchemistry.cas.org/direct-api/" + query))
                    .timeout(Duration.ofSeconds(30)).header("Accept", "application/json")
                    .header("x-origin", "https://commonchemistry.cas.org/api-overview").header("X-API-KEY", key).GET()
                    .build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var body = response.body()) {
                if (response.statusCode() == 429 || response.statusCode() >= 500) {
                    if (attempt == 2)
                        throw new Problem("CAS is busy or throttling requests; try later");
                    long delay = 1000L << attempt;
                    String retry = response.headers().firstValue("Retry-After").orElse("");
                    if (!retry.isBlank()) {
                        try {
                            delay = Math.max(delay, Math.multiplyExact(Long.parseLong(retry), 1000L));
                        } catch (NumberFormatException invalid) {
                            delay = Math.max(delay,
                                    java.time.ZonedDateTime
                                            .parse(retry, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
                                            .toInstant().toEpochMilli() - System.currentTimeMillis());
                        }
                    }
                    if (delay > 60000)
                        throw new Problem("CAS requested a longer wait; retry later");
                    Thread.sleep(delay);
                    continue;
                }
                if (response.statusCode() == 401 || response.statusCode() == 403)
                    throw new Problem("CAS rejected the key or access permission; renew/check your credentials");
                if (response.statusCode() != 200)
                    throw new Problem("CAS request failed (HTTP " + response.statusCode() + ")");
                byte[] bytes = body.readNBytes(4 * 1024 * 1024 + 1);
                if (bytes.length > 4 * 1024 * 1024)
                    throw new Problem("CAS response exceeds 4 MiB");
                return new String(bytes, StandardCharsets.UTF_8);
            }
        }
        throw new Problem("CAS request failed");
    }

    /** Stores a locally entered token without sending it to a game server or including it in diagnostics. */
    public static void saveKey(Path path, char[] token) throws Exception {
        String key = new String(token).trim();
        if (key.isEmpty() || key.length() > 4096 || key.chars().anyMatch(c -> c < 33 || c > 126))
            throw new Problem("Invalid key");
        Files.createDirectories(path.toAbsolutePath().getParent());
        Path pending = Files.createTempFile(path.toAbsolutePath().getParent(), ".cas-key-", ".tmp");
        try {
            try {
                Files.setPosixFilePermissions(pending,
                        java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException ignored) {
            }
            Files.writeString(pending, key, StandardCharsets.UTF_8);
            Files.move(pending, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
            Arrays.fill(token, '\0');
        }
    }

    /** Publishes a complete file, refusing existing destinations unless replacement was explicitly requested. */
    private static void atomic(Path target, byte[] bytes, boolean overwrite) throws Exception {
        Files.createDirectories(target.getParent());
        Path pending = Files.createTempFile(target.getParent(), ".cas-", ".tmp");
        try {
            Files.write(pending, bytes);
            if (overwrite)
                Files.move(pending, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            else {
                Files.createLink(target, pending);
                Files.delete(pending);
            }
        } finally {
            Files.deleteIfExists(pending);
        }
    }
}
