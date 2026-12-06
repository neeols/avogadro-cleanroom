package io.github.wurtzitane.avogadro.molecule;

import java.io.IOException;
import java.nio.file.Path;

import io.github.wurtzitane.avogadro.Avogadro;
import io.github.wurtzitane.avogadro.api.MoleculeView;
import io.github.wurtzitane.avogadro.api.MoleculesChangedEvent;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;

/** Server snapshots are independent of the integrated client's visible store. */
public final class MoleculeServerEvents {

    /** Current active server snapshot containing data, payloads, and views. */
    private static volatile Snapshot current;

    /** Active Minecraft server instance. */
    private static volatile MinecraftServer activeServer;

    /** Source data layers used for server loading. */
    private static Sources sources;

    /**
     * Container record for default, instance, and world-level resource sources.
     *
     * @param defaults default resource data
     * @param instance instance resource data
     * @param world world-level resource data
     * @param instancePacks ordered instance pack contribution
     * @param worldPacks ordered world pack contribution
     * @param settings instance and world settings, applied after pack rules
     */
    static record Sources(MoleculeResources.Data defaults, MoleculeResources.Data instance,
            MoleculeResources.Data world, java.util.List<MoleculePacks.Pack> instancePacks,
            java.util.List<MoleculePacks.Pack> worldPacks, java.util.List<MoleculePackSettings.Layer> settings) {
        /** Preserves callers without instance/world settings files. */
        Sources(MoleculeResources.Data defaults, MoleculeResources.Data instance, MoleculeResources.Data world,
                java.util.List<MoleculePacks.Pack> instancePacks, java.util.List<MoleculePacks.Pack> worldPacks) {
            this(defaults, instance, world, instancePacks, worldPacks, java.util.List.of());
        }
    }

    /**
     * Container record representing a prepared server snapshot.
     *
     * @param data molecule resource data
     * @param payload encoded byte array payload
     * @param view molecule view
     */
    static record Snapshot(MoleculeResources.Data data, byte[] payload, MoleculeView view) {
    }

    public MoleculeServerEvents() {}

    /**
     * Starts server-side molecule event handling and reloads configurations.
     *
     * @param server Minecraft server
     */
    public static void start(MinecraftServer server) {
        activeServer = server;
        try {
            reload(server);
        } catch (CommandException rejected) {
            Avogadro.LOGGER.error(rejected.getMessage());
        }
    }

    /** Stops server event handling and clears active snapshot states. */
    public static void stop() {
        activeServer = null;
        MoleculeRegistrations.serverStopped();
        current = null;
        sources = null;
    }

    /**
     * Returns the active Minecraft server instance.
     *
     * @return active {@link MinecraftServer}, or {@code null}
     */
    static MinecraftServer activeServer() {
        return activeServer;
    }

    /**
     * Returns the current molecule view from the active snapshot.
     *
     * @return current {@link MoleculeView}
     */
    public static MoleculeView view() {
        Snapshot snapshot = current;
        return snapshot == null ? MoleculeView.empty() : snapshot.view;
    }

    /**
     * Returns the current resource data from the active snapshot.
     *
     * @return current {@link MoleculeResources.Data}
     */
    public static MoleculeResources.Data data() {
        Snapshot snapshot = current;
        return snapshot == null ? MoleculeResources.Data.empty() : snapshot.data;
    }

    /**
     * Reloads server molecule resources from configuration and world directories.
     *
     * @param server Minecraft server
     * @return loaded molecule definition count
     * @throws CommandException if reloading fails
     */
    public static int reload(MinecraftServer server) throws CommandException {
        try {
            Sources nextSources = readSources(server);
            var combined = candidate(nextSources);
            Snapshot prepared = prepareSnapshot(combined);
            sources = nextSources;
            publish(prepared);
            int count = prepared.view.all().size();
            Avogadro.LOGGER.info("Loaded {} server molecule definitions", count);
            return count;
        } catch (IOException | RuntimeException invalid) {
            throw new CommandException(
                    "Avogadro pack reload rejected: " + invalid.getMessage() + ". Previous snapshot retained.");
        }
    }

    /** Reads the same disk inputs for checks and reloads without replacing installed state. */
    private static Sources readSources(MinecraftServer server) throws IOException {
        Path world = server.getWorld(0).getSaveHandler().getWorldDirectory().toPath().resolve("avogadro");
        var settings = new java.util.ArrayList<MoleculePackSettings.Layer>();
        var instanceSettings = MoleculePackSettings.read(Avogadro.configDirectory.resolve("pack-settings.json"),
                "instance pack-settings.json");
        var worldSettings = MoleculePackSettings.read(world.resolve("pack-settings.json"), "world pack-settings.json");
        if (instanceSettings != null)
            settings.add(instanceSettings);
        if (worldSettings != null)
            settings.add(worldSettings);
        return new Sources(MoleculeResources.readCommonDefaults(),
                MoleculeResources.readSource(Avogadro.configDirectory.resolve("server"), "data"),
                MoleculeResources.readSource(world, "data"),
                MoleculePacks.read(Avogadro.configDirectory.resolve("packs")),
                MoleculePacks.read(world.resolve("packs")), settings);
    }

    /** Combines installed API contributions with candidate disk files and validates all enabled packs. */
    private static MoleculeResources.Data candidate(Sources selected) throws IOException {
        var layers = MoleculeRegistrations.layers();
        var combined = compose(selected, layers.mods(), layers.scripts());
        MoleculePacks.validate(selected.instancePacks, combined);
        MoleculePacks.validate(selected.worldPacks, combined);
        return selectedData(combined);
    }

    /** Uses exactly the selected definitions and tag dictionaries sent by prepareSnapshot. */
    private static MoleculeResources.Data selectedData(MoleculeResources.Data data) {
        var loaded = MoleculeLoader.load(data.molecules(), data.moleculeFallbacks());
        MoleculeResources.parseTags(data.itemTags());
        MoleculeResources.parseTags(data.fluidTags());
        return new MoleculeResources.Data(loaded.raw(), data.itemTags(), data.fluidTags());
    }

    /**
     * Checks current disk files and registrations without changing the installed snapshot or sending packets.
     *
     * @param server server whose world and instance settings should be checked
     * @return measured combined synchronization budget, including effective display settings
     * @throws IOException if an enabled pack or settings file is invalid
     */
    public static MoleculeSync.Budget check(MinecraftServer server) throws IOException {
        return MoleculeSync.measure(candidate(readSources(server)));
    }

    /**
     * Validates and compresses once, then publishes data and payload together.
     *
     * @param next molecule resource data to install
     * @return installed molecule definition count
     * @throws CommandException if installation fails
     */
    static int installSnapshot(MoleculeResources.Data next) throws CommandException {
        current = prepareSnapshot(next);
        return current.view.all().size();
    }

    /**
     * Computes registration sources combining current sources with mod and script layers.
     *
     * @param mods mod molecule resource data
     * @param scripts script molecule resource data
     * @return composed {@link MoleculeResources.Data}
     */
    static MoleculeResources.Data registrationSources(MoleculeResources.Data mods, MoleculeResources.Data scripts) {
        Sources selected = sources;
        if (selected == null)
            selected = new Sources(MoleculeRegistrations.defaults(), MoleculeResources.Data.empty(),
                    MoleculeResources.Data.empty(), java.util.List.of(), java.util.List.of());
        return compose(selected, mods, scripts);
    }

    /**
     * Merges multiple source data layers and mod/script layers into a unified data structure.
     *
     * @param sources sources container
     * @param mods mod resource data
     * @param scripts script resource data
     * @return merged {@link MoleculeResources.Data}
     */
    static MoleculeResources.Data compose(Sources sources, MoleculeResources.Data mods,
            MoleculeResources.Data scripts) {
        var result = new MoleculeResources.Accumulator(sources.defaults);
        result.add(mods);
        // Add each pack directly: pre-merging a group could lose an earlier tag's replace=true boundary.
        sources.instancePacks.forEach(pack -> result.add(pack.data()));
        result.add(sources.instance);
        sources.worldPacks.forEach(pack -> result.add(pack.data()));
        result.add(sources.world);
        result.add(scripts);
        return MoleculePackSettings.apply(result.toData(), settingsLayers(sources));
    }

    /** Orders pack defaults before instance and world overrides, also used by installed-rule explanations. */
    private static java.util.List<MoleculePackSettings.Layer> settingsLayers(Sources sources) {
        var settings = new java.util.ArrayList<MoleculePackSettings.Layer>();
        if (sources == null)
            return settings;
        for (var pack : sources.instancePacks)
            if (pack.settings() != null) {
                var layer = pack.settings();
                settings.add(new MoleculePackSettings.Layer("instance pack " + layer.source(), layer.defaults(),
                        layer.rules()));
            }
        for (var pack : sources.worldPacks)
            if (pack.settings() != null) {
                var layer = pack.settings();
                settings.add(new MoleculePackSettings.Layer("world pack " + layer.source(), layer.defaults(),
                        layer.rules()));
            }
        settings.addAll(sources.settings);
        return settings;
    }

    /**
     * Prepares a server snapshot by loading definitions, encoding payloads, and building views.
     *
     * @param next target resource data
     * @return prepared {@link Snapshot}
     * @throws CommandException if encoding fails
     */
    static Snapshot prepareSnapshot(MoleculeResources.Data next) throws CommandException {
        MoleculeLoader.Loaded loaded = MoleculeLoader.load(next.molecules(), next.moleculeFallbacks());
        // Keep selected copy references raw so client overrides can still change their geometry.
        MoleculeResources.Data selected = new MoleculeResources.Data(loaded.raw(), next.itemTags(), next.fluidTags());
        byte[] payload;
        try {
            payload = MoleculeSync.encode(selected);
        } catch (IOException invalid) {
            throw new CommandException(
                    "Avogadro reload rejected: " + invalid.getMessage() + ". Previous snapshot retained.");
        }
        var itemTags = MoleculeResources.parseTags(next.itemTags());
        var fluidTags = MoleculeResources.parseTags(next.fluidTags());
        long revision = current == null ? 1 : current.view.revision() + 1;
        MoleculeView view = new MoleculeView(loaded.definitions(), itemTags, fluidTags, revision);
        return new Snapshot(selected, payload, view);
    }

    /**
     * Publishes a prepared snapshot to connected clients and notifies change listeners.
     *
     * @param snapshot snapshot to publish
     */
    static void publish(Snapshot snapshot) {
        current = snapshot;
        MinecraftServer server = activeServer;
        if (server != null) {
            for (EntityPlayerMP player : server.getPlayerList().getPlayers()) {
                try {
                    MoleculeNetwork.sendTo(player, snapshot.payload);
                } catch (RuntimeException failure) {
                    Avogadro.LOGGER.warn("Cannot send molecule snapshot to {}", player.getName(), failure);
                    player.connection
                            .disconnect(new TextComponentString("Molecule synchronization failed; please reconnect."));
                }
            }
        }
        MoleculeRegistrations
                .notifyChanged(new MoleculesChangedEvent(MoleculesChangedEvent.Scope.SERVER, snapshot.view, ""));
    }

    /**
     * Event subscriber handling player login events to synchronize molecule snapshots.
     *
     * @param event player logged in event
     */
    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) {
        Snapshot snapshot = current;
        if (snapshot != null && event.player instanceof EntityPlayerMP player) {
            MoleculeNetwork.sendTo(player, snapshot.payload);
        }
    }

    /** Command handler for reloading Avogadro server configurations. */
    public static final class ReloadCommand extends CommandBase {

        /**
         * Returns the command name.
         *
         * @return command name string
         */
        @Override
        public String getName() {
            return "avogadro";
        }

        /**
         * Returns the command usage string.
         *
         * @param sender command sender
         * @return usage string
         */
        @Override
        public String getUsage(ICommandSender sender) {
            return "/avogadro reload | check | explain <molecule-id>";
        }

        /**
         * Returns the required permission level for executing the command.
         *
         * @return permission level integer
         */
        @Override
        public int getRequiredPermissionLevel() {
            return 2;
        }

        /**
         * Executes the reload command logic.
         *
         * @param server server
         * @param sender command sender
         * @param args command arguments array
         * @throws CommandException if execution fails
         */
        @Override
        public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
            if (args.length == 1 && args[0].equalsIgnoreCase("check")) {
                try {
                    var budget = check(server);
                    sender.sendMessage(
                            new TextComponentString("Avogadro check (nothing changed): " + budget.summary()));
                    if (!budget.fits())
                        throw new CommandException(
                                "Combined collection cannot be synchronized; reduce it before reloading.");
                } catch (IOException | RuntimeException invalid) {
                    throw new CommandException("Avogadro check failed: " + invalid.getMessage());
                }
                return;
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("explain")) {
                MoleculeDef definition;
                try {
                    definition = view().get(MoleculeLoader.identifier(args[1]));
                } catch (RuntimeException invalid) {
                    throw new CommandException("Invalid molecule ID: " + args[1]);
                }
                if (definition == null)
                    throw new CommandException("No installed molecule: " + args[1]);
                var settings = definition.presentation();
                var explanations = MoleculePackSettings.explain(definition, settingsLayers(sources));
                sender.sendMessage(new TextComponentString("Installed settings for " + definition.id() + ":"));
                for (String key : io.github.wurtzitane.avogadro.api.MoleculePresentation.KEYS)
                    sender.sendMessage(new TextComponentString(key + " = "
                            + (settings.values().has(key) ? settings.values().get(key) : "player preference") + " — "
                            + explanations.get(key)));
                return;
            }
            if (args.length != 1 || !args[0].equalsIgnoreCase("reload")) {
                throw new WrongUsageException(getUsage(sender));
            }
            int count = reload(server);
            sender.sendMessage(new TextComponentString(
                    "Avogadro: reloaded " + count + " molecules and sent the snapshot to connected Avogadro clients."));
        }
    }
}
