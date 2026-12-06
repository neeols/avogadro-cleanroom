package io.github.wurtzitane.avogadro.compat.crafttweaker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.github.wurtzitane.avogadro.api.NetworkPreviewRequest;
import io.github.wurtzitane.avogadro.api.PolymerNetworkDefinition;
import io.github.wurtzitane.avogadro.api.client.*;
import io.github.wurtzitane.avogadro.client.UiThemes;
import io.github.wurtzitane.avogadro.client.export.*;
import io.github.wurtzitane.avogadro.molecule.MoleculeDef;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.common.FMLCommonHandler;

import crafttweaker.annotations.ZenRegister;
import crafttweaker.api.item.IItemStack;
import crafttweaker.api.liquid.ILiquidStack;
import stanhebben.zenscript.annotations.*;

/**
 * Client-event ZenScript tools: {@code import mods.avogadro.Client;}.
 *
 * <p>
 * Call drawing during a client render event and submit exports on the client thread. Common startup scripts must not
 * call these methods. Runtime guards reject dedicated-server calls before loading the private client bridge.
 * Definitions, matching and shared geometry remain owned by Avogadro. Media option JSON uses the same keys as export
 * command flags; render option JSON uses the Java builder names.
 */
@ZenRegister
@ZenClass("mods.avogadro.Client")
public final class CraftTweakerClient {
    private CraftTweakerClient() {}

    /**
     * Captures the current client presentation, including local overrides.
     *
     * @return explicitly labelled immutable query snapshot
     */
    @ZenMethod
    public static CraftTweakerQuery snapshot() {
        client();
        return Bridge.snapshot();
    }

    /**
     * Draws a registered molecule in an existing client-event viewport. This does not create a new screen.
     *
     * @param id exact molecule ID in the client view
     * @param x left edge in GUI pixels
     * @param y top edge in GUI pixels
     * @param width viewport width
     * @param height viewport height
     * @param optionsJson render style object; see {@link #style(String)} for supported keys
     * @param elapsedSeconds caller-owned animation time
     */
    @ZenMethod
    public static void render(String id, int x, int y, int width, int height, String optionsJson,
            double elapsedSeconds) {
        client();
        Bridge.render(id, x, y, width, height, optionsJson, elapsedSeconds);
    }

    /** Callback supplied by a client event or integration. */
    @ZenRegister
    @ZenClass("mods.avogadro.ClientAction")
    @FunctionalInterface
    public interface ClientAction {
        /** Runs the caller's client work. */
        @ZenMethod
        void run();
    }

    /**
     * Runs a tooltip draw with the exact fluid and tags supplied by the caller.
     *
     * @param fluid fluid shown by the tooltip
     * @param draw ordinary tooltip drawing callback
     */
    @ZenMethod
    public static void withFluidTooltip(ILiquidStack fluid, ClientAction draw) {
        client();
        Bridge.withFluidTooltip(fluid, draw);
    }

    /**
     * Schedules work on the Minecraft client thread.
     *
     * @param action client work to run
     */
    @ZenMethod
    public static void onClientThread(ClientAction action) {
        client();
        Bridge.onClientThread(action);
    }

    /** Creates an editable style for a client render event. */
    @ZenMethod
    public static RenderSettings renderSettings() {
        client();
        return new RenderSettings();
    }

    /** Draws a registered molecule using typed render settings and caller-owned animation time. */
    @ZenMethod
    public static void render(String id, int x, int y, int width, int height, RenderSettings settings,
            double elapsedSeconds) {
        client();
        Bridge.render(id, x, y, width, height, settings, elapsedSeconds);
    }

    /** Camera and appearance options for a client viewport. */
    @ZenRegister
    @ZenClass("mods.avogadro.RenderSettings")
    public static final class RenderSettings {
        private final MoleculeRenderOptions.Builder builder = MoleculeRenderOptions.builder();
        private final Map<String, Integer> palette = new LinkedHashMap<>();

        private RenderSettings() {}

        /** Sets the yaw, pitch and roll in degrees. */
        @ZenMethod
        public RenderSettings orientation(double yaw, double pitch, double roll) {
            builder.orientation((float) yaw, (float) pitch, (float) roll);
            return this;
        }

        /** Sets the viewport background as packed ARGB. */
        @ZenMethod
        public RenderSettings background(int argb) {
            builder.background(argb);
            return this;
        }

        /** Sets the model zoom factor. */
        @ZenMethod
        public RenderSettings zoom(double value) {
            builder.zoom((float) value);
            return this;
        }

        /** Sets the sizes of atoms and bonds relative to the model. */
        @ZenMethod
        public RenderSettings modelScale(double atoms, double bonds) {
            builder.atomScale((float) atoms).bondScale((float) bonds);
            return this;
        }

        /** Sets one element's display color as packed RGB. */
        @ZenMethod
        public RenderSettings elementColor(String symbol, int rgb) {
            palette.put(symbol, rgb);
            return this;
        }

        /** Sets the rotation rate in degrees per second. */
        @ZenMethod
        public RenderSettings rotationSpeed(double value) {
            builder.rotationSpeed(value);
            return this;
        }

        private MoleculeRenderOptions build() {
            return builder.palette(palette).build();
        }
    }

    /**
     * Draws a molecule with a zoom factor supplied by the client render event.
     *
     * @param id registered molecule ID
     * @param x left edge in GUI pixels
     * @param y top edge in GUI pixels
     * @param width viewport width
     * @param height viewport height
     * @param zoom camera zoom factor
     * @param elapsedSeconds caller-owned animation time
     */
    @ZenMethod
    public static void renderZoomed(String id, int x, int y, int width, int height, double zoom,
            double elapsedSeconds) {
        client();
        Bridge.renderZoomed(id, x, y, width, height, zoom, elapsedSeconds);
    }

    /**
     * Opens the network viewer for a registered polymer network.
     *
     * @param id registered network ID
     */
    @ZenMethod
    public static void openNetwork(String id) {
        client();
        Bridge.openNetwork(id);
    }

    /**
     * Starts a GIF export with an explicit filename and dimensions.
     *
     * @param id registered molecule ID
     * @param filename output filename
     * @param width output width
     * @param height output height
     * @return job-specific progress and cancellation handle
     */
    @ZenMethod
    public static Job exportSizedGif(String id, String filename, int width, int height) {
        client();
        return Bridge.exportSizedGif(id, filename, width, height);
    }

    /**
     * Starts an export settings draft with the default GIF settings.
     *
     * @param moleculeCount number of molecules on the export canvas
     * @return editable settings for a molecule, gallery, item or atom export
     */
    @ZenMethod
    public static ExportSettings exportSettings(int moleculeCount) {
        client();
        return new ExportSettings(ExportOptions.builder(moleculeCount));
    }

    /** Exports one registered molecule using typed settings. */
    @ZenMethod
    public static Job exportMolecule(String id, ExportSettings settings) {
        client();
        return Bridge.submit(MediaExportRequest.molecule(Bridge.definition(id)).options(settings.builder.build()));
    }

    /** Exports the supplied molecule IDs in gallery order using typed settings. */
    @ZenMethod
    public static Job exportGallery(String[] ids, ExportSettings settings) {
        client();
        return Bridge.submit(MediaExportRequest.molecules(java.util.Arrays.stream(ids).map(Bridge::definition).toList())
                .options(settings.builder.build()));
    }

    /** Exports one atom, addressed by its zero-based index, using typed settings. */
    @ZenMethod
    public static Job exportAtom(String id, int atom, boolean details, ExportSettings settings) {
        client();
        return Bridge.submit(MediaExportRequest.atom(new AtomExportOptions(Bridge.definition(id), atom, details))
                .options(settings.builder.build()));
    }

    /** Exports a native item card using typed settings. */
    @ZenMethod
    public static Job exportItem(IItemStack item, int scale, ExportSettings settings) {
        client();
        return Bridge.item((ItemStack) item.getInternal(), scale, settings.builder.build());
    }

    /** Creates an editable request for a registered network's default realization. */
    @ZenMethod
    public static CraftTweakerAssembly.Request networkRequest(String id) {
        client();
        return Bridge.networkRequest(id);
    }

    /** Consumes a typed realization request and exports its preview with reproduction metadata. */
    @ZenMethod
    public static Job exportRealization(CraftTweakerAssembly.Request request, String name, ExportSettings settings) {
        client();
        return Bridge
                .submit(MediaExportRequest.polymer(request.realizePreview(), name).options(settings.builder.build()));
    }

    /** Exports a finite geometry without registering it. */
    @ZenMethod
    public static Job exportGeometry(CraftTweakerMolecules.Geometry geometry, String name, ExportSettings settings) {
        client();
        return Bridge.exportGeometry(geometry, name, settings.builder.build());
    }

    /** Editable media dimensions, timing and appearance for a client export. */
    @ZenRegister
    @ZenClass("mods.avogadro.ExportSettings")
    public static final class ExportSettings {
        private final ExportOptions.Builder builder;

        private ExportSettings(ExportOptions.Builder builder) {
            this.builder = builder;
        }

        /** Sets the full output canvas in pixels. */
        @ZenMethod
        public ExportSettings size(int width, int height) {
            builder.size(width, height);
            return this;
        }

        /** Sets the number of columns in a gallery. */
        @ZenMethod
        public ExportSettings columns(int value) {
            builder.columns(value);
            return this;
        }

        /** Sets the frames per second and the seconds for one rotation. */
        @ZenMethod
        public ExportSettings timing(int fps, double secondsPerRotation) {
            builder.fps(fps).secondsPerRotation(secondsPerRotation);
            return this;
        }

        /** Sets the opaque background color as packed RGB. */
        @ZenMethod
        public ExportSettings background(int rgb) {
            builder.background(rgb);
            return this;
        }

        /** Sets the output filename. */
        @ZenMethod
        public ExportSettings filename(String value) {
            builder.filename(value);
            return this;
        }

        /** Selects MP4 and specifies the FFmpeg executable. */
        @ZenMethod
        public ExportSettings mp4(String encoder) {
            builder.format(ExportOptions.Format.MP4).encoder(encoder);
            return this;
        }

        /** Controls the title, formula and text size. */
        @ZenMethod
        public ExportSettings labels(boolean title, boolean formula, double scale) {
            builder.showName(title).showFormula(formula).textScale(scale);
            return this;
        }
    }

    /**
     * Exports one molecule with the normal title/formula controls.
     *
     * @param id registered client molecule ID
     * @param optionsJson export flag object, for example {@code {"filename":"water.gif","width":850,"height":600}}
     * @return job-specific progress and cancellation handle
     */
    @ZenMethod
    public static Job exportMolecule(String id, String optionsJson) {
        client();
        return Bridge.submit(MediaExportRequest.molecule(Bridge.definition(id)), optionsJson, 1);
    }

    /**
     * Exports a gallery without changing the source definitions.
     *
     * @param ids registered client molecule IDs in gallery order
     * @param optionsJson export flags; use columns, width and height to lay out the gallery
     * @return retained job handle
     */
    @ZenMethod
    public static Job exportGallery(String[] ids, String optionsJson) {
        client();
        return Bridge.submit(
                MediaExportRequest.molecules(java.util.Arrays.stream(ids).map(Bridge::definition).toList()),
                optionsJson, ids.length);
    }

    /**
     * Exports an atomic model using the supplied nuclear data.
     *
     * @param id registered molecule ID
     * @param atom zero-based atom index, unlike the one-based export command
     * @param details whether to show the element information card
     * @param optionsJson export flags; use an opaque background for atom cards
     * @return retained job handle
     */
    @ZenMethod
    public static Job exportAtom(String id, int atom, boolean details, String optionsJson) {
        client();
        return Bridge.submit(MediaExportRequest.atom(new AtomExportOptions(Bridge.definition(id), atom, details)),
                optionsJson, 1);
    }

    /**
     * Exports a native item card with its title and artwork.
     *
     * @param item precise nonempty stack, preserving metadata and NBT
     * @param scale GUI pixel scale from 1 through 8
     * @param optionsJson export flags with an opaque background and dimensions divisible by scale
     * @return retained job handle
     */
    @ZenMethod
    public static Job exportItem(IItemStack item, int scale, String optionsJson) {
        client();
        return Bridge.item((ItemStack) item.getInternal(), scale, optionsJson);
    }

    /**
     * Builds and exports one exact network realization, saving the shared reproduction metadata alongside successful
     * media.
     *
     * @param id registered network molecule ID
     * @param parametersJson object with optional counts, probabilities and seed; seed must be a decimal string
     * @param optionsJson media flags, such as filename, width, height, fps and speed
     * @return retained job handle; counts/probabilities follow the registered network's limits
     */
    @ZenMethod
    public static Job exportNetwork(String id, String parametersJson, String optionsJson) {
        client();
        return Bridge.network(id, parametersJson, optionsJson);
    }

    /** Receives the result of reloading the client palette. */
    @ZenRegister
    @ZenClass("mods.avogadro.PaletteCompletion")
    @FunctionalInterface
    public interface PaletteCompletion {
        /** Receives the revision and an empty error on success. */
        @ZenMethod
        void complete(long revision, String error);
    }

    /** Reloads element color files and reports the result to the callback. */
    @ZenMethod
    public static void reloadElementColors(PaletteCompletion listener) {
        client();
        Bridge.reloadElementColors(listener);
    }

    /** Reads a compiled color from a theme installed on this client. */
    @ZenMethod
    public static int themeColor(String themeId, String role, String screen, String element, int fallback) {
        client();
        return Bridge.themeColor(themeId, role, screen, element, fallback);
    }

    /**
     * Rejects server-side invocation before the client bridge can resolve Minecraft rendering classes.
     */
    private static void client() {
        if (!FMLCommonHandler.instance().getSide().isClient()) {
            throw new IllegalStateException("Avogadro presentation is client-only; use this API from client events.");
        }
    }

    /**
     * Parses rendering options without inventing another rendering model. Supported keys are yaw, pitch, roll, panX,
     * panY, zoom, atomScale, bondScale, rotationSpeed, cubic, background and palette. Colors are #RRGGBB or #AARRGGBB;
     * palette entries require #RRGGBB. Unknown keys fail immediately.
     */
    private static MoleculeRenderOptions style(String json) {
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        var builder = MoleculeRenderOptions.builder();
        builder.orientation(number(object, "yaw", 0), number(object, "pitch", 15), number(object, "roll", 0));
        builder.pan(number(object, "panX", 0), number(object, "panY", 0));
        for (var entry : object.entrySet()) {
            var value = entry.getValue();
            switch (entry.getKey()) {
                case "yaw", "pitch", "roll", "panX", "panY" -> {
                }
                case "zoom" -> builder.zoom(value.getAsFloat());
                case "atomScale" -> builder.atomScale(value.getAsFloat());
                case "bondScale" -> builder.bondScale(value.getAsFloat());
                case "rotationSpeed" -> builder.rotationSpeed(value.getAsDouble());
                case "cubic" -> builder.cubic(value.getAsBoolean());
                case "background" -> builder.background(value.isJsonNull() ? null : color(value.getAsString()));
                case "palette" -> {
                    Map<String, Integer> colors = new LinkedHashMap<>();
                    value.getAsJsonObject().entrySet().forEach(e -> {
                        String hex = e.getValue().getAsString();
                        if (!hex.matches("#[0-9a-fA-F]{6}"))
                            throw new IllegalArgumentException("Palette colors require #RRGGBB");
                        colors.put(e.getKey(), color(hex) & 0xFFFFFF);
                    });
                    builder.palette(colors);
                }
                default -> throw new IllegalArgumentException("Unknown render option: " + entry.getKey());
            }
        }
        return builder.build();
    }

    /**
     * Reads an optional float; the shared style builder performs finiteness validation.
     */
    private static float number(JsonObject json, String key, float fallback) {
        return json.has(key) ? json.get(key).getAsFloat() : fallback;
    }

    /**
     * Parses explicit hex colors; six-digit backgrounds are opaque.
     */
    private static int color(String value) {
        if (!value.matches("#(?:[0-9a-fA-F]{6}|[0-9a-fA-F]{8})"))
            throw new IllegalArgumentException("Expected #RRGGBB or #AARRGGBB");
        return (int) Long.parseLong(value.substring(1), 16) | (value.length() == 7 ? 0xFF000000 : 0);
    }

    /**
     * Loaded only after the physical-side guard; the common registration facade never references this bridge.
     */
    private static final class Bridge {

        static void reloadElementColors(PaletteCompletion listener) {
            AvogadroClientApi.reloadElementColors().whenComplete((palette, failure) -> {
                if (failure == null) {
                    listener.complete(palette.revision(), "");
                } else {
                    listener.complete(-1, failure.toString());
                }
            });
        }

        static int themeColor(String themeId, String role, String screen, String element, int fallback) {
            var theme = UiThemes.available().get(themeId);
            return theme == null ? fallback : theme.compiled().color(role, screen, element, fallback);
        }

        /** @return client-only query snapshot after the physical-side guard */
        private static CraftTweakerQuery snapshot() {
            return new CraftTweakerQuery(AvogadroClientApi.snapshot());
        }

        private static MoleculeDef definition(String id) {
            var definition = AvogadroClientApi.view().get(new ResourceLocation(id));
            if (definition == null)
                throw new IllegalArgumentException("Unknown client molecule: " + id);
            return definition;
        }

        private static void withFluidTooltip(ILiquidStack fluid, ClientAction draw) {
            var stack = (FluidStack) fluid.getInternal();
            AvogadroClientApi.withFluidTooltip(stack, draw::run);
        }

        private static void onClientThread(ClientAction action) {
            net.minecraft.client.Minecraft.getMinecraft().addScheduledTask((Runnable) action::run);
        }

        private static void render(String id, int x, int y, int width, int height, RenderSettings settings,
                double seconds) {
            AvogadroClientApi.render(definition(id).structure(), x, y, width, height, settings.build(), seconds);
        }

        private static void render(String id, int x, int y, int width, int height, String json, double seconds) {
            AvogadroClientApi.render(definition(id).structure(), x, y, width, height, style(json), seconds);
        }

        private static void renderZoomed(String id, int x, int y, int width, int height, double zoom, double seconds) {
            var options = MoleculeRenderOptions.builder().zoom((float) zoom).build();
            AvogadroClientApi.render(definition(id).structure(), x, y, width, height, options, seconds);
        }

        private static CraftTweakerAssembly.Request networkRequest(String id) {
            var network = PolymerNetworkDefinition.of(definition(id));
            if (network == null)
                throw new IllegalArgumentException("Not a polymer network: " + id);
            return new CraftTweakerAssembly.Request(network);
        }

        private static Job exportGeometry(CraftTweakerMolecules.Geometry geometry, String name, ExportOptions options) {
            var structure = geometry.value.toStructure("avogadro:export_geometry");
            var formula = io.github.wurtzitane.avogadro.molecule.MoleculeLoader.formula(structure);
            return submit(MediaExportRequest.structure(structure, name, formula, null).options(options));
        }

        private static void openNetwork(String id) {
            io.github.wurtzitane.avogadro.client.PolymerNetworkExaminer.open(definition(id));
        }

        private static Job exportSizedGif(String id, String filename, int width, int height) {
            var options = ExportOptions.builder(1).format(ExportOptions.Format.GIF).filename(filename)
                    .size(width, height).build();
            return submit(MediaExportRequest.molecule(definition(id)).options(options));
        }

        private static ExportOptions options(String json, int count) {
            List<String> flags = new ArrayList<>();
            JsonParser.parseString(json).getAsJsonObject().entrySet().forEach(e -> {
                if (!e.getKey().equals("render")) {
                    // The JSON property matches ExportOptions.filename(); commands call it --output.
                    flags.add("--" + (e.getKey().equals("filename") ? "output" : e.getKey()));
                    flags.add(e.getValue().getAsString());
                }
            });
            return ExportOptions.parse(flags.toArray(String[]::new), count);
        }

        private static Job submit(MediaExportRequest.Builder request, String json, int count) {
            var settings = JsonParser.parseString(json).getAsJsonObject();
            if (settings.has("render"))
                request.renderOptions(style(settings.get("render").toString()));
            return submit(request.options(options(json, count)));
        }

        private static Job submit(MediaExportRequest.Builder request) {
            try {
                return new Job(AvogadroClientApi.exports().submit(request.build()));
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException("Cannot start Avogadro export", failure);
            }
        }

        private static Job item(ItemStack stack, int scale, ExportOptions options) {
            var selection = ItemExportSelection.select("held", null, stack.copy());
            return submit(MediaExportRequest.item(ItemExportOptions.of(selection, options, scale)));
        }

        private static Job item(ItemStack stack, int scale, String json) {
            var selection = ItemExportSelection.select("held", null, stack.copy());
            return submit(MediaExportRequest.item(ItemExportOptions.of(selection, options(json, 1), scale)), json, 1);
        }

        private static Job network(String id, String json, String options) {
            var definition = definition(id);
            var network = PolymerNetworkDefinition.of(definition);
            var request = network.defaults();
            var values = JsonParser.parseString(json).getAsJsonObject();
            Map<String, Integer> counts = new LinkedHashMap<>(request.counts());
            Map<String, Double> probabilities = new LinkedHashMap<>(request.probabilities());
            for (String key : values.keySet()) {
                if (!java.util.Set.of("counts", "probabilities", "seed").contains(key))
                    throw new IllegalArgumentException("Unknown network parameter field: " + key);
            }
            if (values.has("counts"))
                values.getAsJsonObject("counts").entrySet().forEach(e -> {
                    double count = e.getValue().getAsDouble();
                    if (count != Math.rint(count) || count < 1 || count > 64)
                        throw new IllegalArgumentException("Repeat count must be an integer from 1–64");
                    counts.put(e.getKey(), (int) count);
                });
            if (values.has("probabilities"))
                values.getAsJsonObject("probabilities").entrySet()
                        .forEach(e -> probabilities.put(e.getKey(), e.getValue().getAsDouble()));
            long seed = request.seed();
            if (values.has("seed")) {
                if (!values.getAsJsonPrimitive("seed").isString())
                    throw new IllegalArgumentException("Seed must be a decimal string");
                seed = Long.parseLong(values.get("seed").getAsString());
            }
            return submit(
                    MediaExportRequest.polymer(network.preview(new NetworkPreviewRequest(counts, probabilities, seed)),
                            definition.name()),
                    options, 1);
        }
    }

    /**
     * ZenScript completion listener. Callbacks run once on the client thread after encoder/capture cleanup. Use
     * {@code job.onComplete(function(job) { print(job.state); });}. Late listeners receive the retained job.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.ExportCompletion")
    @FunctionalInterface
    public interface Completion {
        /**
         * @param job completed handle, retaining the result even after another job starts
         */
        @ZenMethod
        void complete(Job job);
    }

    /**
     * Immutable association with one export; reading progress and requesting cancellation are thread-safe.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.ExportJob")
    public static final class Job {
        private final ExportJob delegate;
        private Job(ExportJob delegate) {
            this.delegate = delegate;
        }

        /**
         * @return PREPARING, RUNNING, CANCELLING, SUCCEEDED, CANCELLED or FAILED
         */
        @ZenGetter("state")
        public String state() {
            return delegate.progress().state().name();
        }

        /**
         * @return frames captured so far
         */
        @ZenGetter("capturedFrames")
        public int capturedFrames() {
            return delegate.progress().capturedFrames();
        }

        /**
         * @return frames encoded so far
         */
        @ZenGetter("encodedFrames")
        public int encodedFrames() {
            return delegate.progress().encodedFrames();
        }

        /**
         * @return total planned frames
         */
        @ZenGetter("totalFrames")
        public int totalFrames() {
            return delegate.progress().totalFrames();
        }

        /**
         * @return output path after success, otherwise empty
         */
        @ZenGetter("output")
        public String output() {
            var result = delegate.result();
            return result == null ? "" : result.outputPath();
        }

        /**
         * @return successful realization metadata path, otherwise empty
         */
        @ZenGetter("reproduction")
        public String reproduction() {
            var result = delegate.result();
            return result == null || result.reproduction() == null ? "" : result.reproduction().toString();
        }

        /**
         * @return failure text, otherwise empty
         */
        @ZenGetter("failure")
        public String failure() {
            var result = delegate.result();
            return result == null || result.failure() == null ? "" : result.failure();
        }

        /**
         * @return whether cancellation was accepted for this job; finished handles never affect later exports
         */
        @ZenMethod
        public boolean cancel() {
            return delegate.cancel();
        }

        /**
         * @param listener invoked once on the client thread, even if registered after completion
         */
        @ZenMethod
        public void onComplete(Completion listener) {
            delegate.onComplete(result -> listener.complete(this));
        }
    }
}
