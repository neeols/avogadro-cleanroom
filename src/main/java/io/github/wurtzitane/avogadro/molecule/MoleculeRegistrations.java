package io.github.wurtzitane.avogadro.molecule;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import com.google.gson.JsonParser;

import io.github.wurtzitane.avogadro.Avogadro;
import io.github.wurtzitane.avogadro.api.MoleculeBatch;
import io.github.wurtzitane.avogadro.api.MoleculeRegistration;
import io.github.wurtzitane.avogadro.api.MoleculeView;
import io.github.wurtzitane.avogadro.api.MoleculesChangedEvent;
import io.github.wurtzitane.avogadro.api.RegistrationJob;

import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;

/**
 * Manages retained molecule source layers, owner registrations, and authoritative server snapshot publications.
 */
public final class MoleculeRegistrations {

    /**
     * Represents a registration owner with a name and script execution flag.
     *
     * @param name stable declaration name
     * @param script whether this owner belongs to a script layer
     */
    private record Owner(String name, boolean script) {
    }

    /**
     * Map tracking active molecule resources owned by various entities.
     */
    private static final Map<Owner, MoleculeResources.Data> OWNERS = new LinkedHashMap<>();

    /**
     * Current lifetime token per owner, changed only inside a successful serialized publication.
     */
    private static final Map<Owner, OwnedCommit> OWNER_TOKENS = new LinkedHashMap<>();

    /**
     * Flag indicating whether registration updates are currently being batched.
     */
    private static boolean editing;

    /**
     * Default background molecule resource data.
     */
    private static MoleculeResources.Data defaults = MoleculeResources.Data.empty();

    /**
     * Represents combined mod and script molecule resource data layers.
     *
     * @param mods mods
     * @param scripts scripts
     */
    public record Layers(MoleculeResources.Data mods, MoleculeResources.Data scripts) {
    }

    /**
     * Volatile container holding current mod and script data layers.
     */
    private static volatile Layers layers = new Layers(MoleculeResources.Data.empty(), MoleculeResources.Data.empty());

    /**
     * Volatile molecule view instance representing current registered states.
     */
    private static volatile MoleculeView view = MoleculeView.empty();

    private MoleculeRegistrations() {}

    /**
     * Initializes molecule registrations with default data sources and updates views.
     *
     *
     * @param sources default molecule resource data
     */
    public static synchronized void initialize(MoleculeResources.Data sources) {
        defaults = sources;
        Layers current = layers;
        view = makeView(MoleculeResources.mergeAll(defaults, current.mods, current.scripts), view.revision() + 1);
    }

    /**
     * Creates or returns a registration owner instance with validation.
     *
     *
     * @param name owner name identifier string
     * @param script {@code true} if script-owned, {@code false} otherwise
     * @return constructed {@link MoleculeRegistration}
     * @throws IllegalArgumentException if name format is invalid
     */
    public static MoleculeRegistration owner(String name, boolean script) {
        if (name == null || !name.matches("[a-z0-9_.-]+")) {
            throw new IllegalArgumentException("A registration owner must be a lowercase mod identifier");
        }
        return new MoleculeRegistration(name, script);
    }

    /**
     * Returns the current data layers.
     *
     *
     * @return current {@link Layers}
     */
    public static Layers layers() {
        return layers;
    }

    /**
     * Computes local combined molecule data incorporating defaults, mods, and scripts.
     *
     *
     * @param defaults default molecule resource data
     * @return merged {@link MoleculeResources.Data}
     */
    public static MoleculeResources.Data localData(MoleculeResources.Data defaults) {
        Layers current = layers;
        return MoleculeResources.mergeAll(defaults, current.mods, current.scripts);
    }

    /**
     * Returns default molecule resource data.
     *
     *
     * @return default {@link MoleculeResources.Data}
     */
    static MoleculeResources.Data defaults() {
        return defaults;
    }

    /**
     * Returns the current molecule view instance.
     *
     *
     * @return current {@link MoleculeView}
     */
    public static MoleculeView view() {
        return view;
    }

    /**
     * Generates a preview molecule view incorporating temporary owner contents.
     *
     *
     * @param owner owner name string
     * @param script {@code true} if script-owned, {@code false} otherwise
     * @param contents molecule resource data contents
     * @return preview {@link MoleculeView}
     */
    public static synchronized MoleculeView preview(String owner, boolean script, MoleculeResources.Data contents) {
        Map<Owner, MoleculeResources.Data> next = new LinkedHashMap<>(OWNERS);
        next.put(new Owner(owner, script), contents);
        return makeView(MoleculeServerEvents.registrationSources(combine(next, false), combine(next, true)),
                view.revision());
    }

    /**
     * Asynchronously commits changes to molecule registrations via a batch consumer.
     *
     *
     * @param owner owner name string
     * @param script {@code true} if script-owned, {@code false} otherwise
     * @param replace {@code true} to replace existing data, {@code false} to merge
     * @param changes batch consumer operation
     * @return completable future resolving to the updated {@link MoleculeView}
     */
    public static CompletableFuture<MoleculeView> commit(String owner, boolean script, boolean replace,
            Consumer<MoleculeBatch> changes) {
        Objects.requireNonNull(changes, "changes");
        return dispatch(
                () -> install(new Owner(owner, script), replace ? MoleculeResources.Data.empty() : null, changes));
    }

    /**
     * Asynchronously replaces molecule registrations with specified contents.
     *
     *
     * @param owner owner name string
     * @param script {@code true} if script-owned, {@code false} otherwise
     * @param contents new molecule resource data contents
     * @return completable future resolving to the updated {@link MoleculeView}
     */
    public static CompletableFuture<MoleculeView> replace(String owner, boolean script,
            MoleculeResources.Data contents) {
        return dispatch(
                () -> install(new Owner(owner, script), Objects.requireNonNull(contents, "contents"), batch -> {}));
    }

    /**
     * Submits an observable update owning the resulting complete layer, not only its changed entries. Use a dedicated
     * owner scope when the contribution needs independent cleanup.
     *
     * @param owner validated owner name
     * @param script whether this is a script layer
     * @param replace true to start empty, false to update the current owner layer at application time
     * @param changes edits using already detached authoring data; called during serialized application
     * @return pending or completed publication receipt
     */
    public static RegistrationJob submitOwned(String owner, boolean script, boolean replace,
            Consumer<MoleculeBatch> changes) {
        owner(owner, script);
        OwnedCommit job = new OwnedCommit(new Owner(owner, script), replace, Objects.requireNonNull(changes));
        dispatch(() -> {
            job.apply();
            return null;
        }).whenComplete((ignored, rejected) -> {
            if (rejected != null)
                job.failPending(rejected);
        });
        return job;
    }

    /**
     * Separates dispatch from publication so queued cancellation has one well-defined linearization point.
     *
     * @param owner registration name
     * @param script script layer flag
     * @param replace replacement mode
     * @param changes immutable draft operations
     * @param dispatch serialized caller/server dispatcher
     * @return retained job
     */
    private static RegistrationJob submitOwned(String owner, boolean script, boolean replace,
            Consumer<MoleculeBatch> changes, Consumer<Runnable> dispatch) {
        owner(owner, script);
        OwnedCommit job = new OwnedCommit(new Owner(owner, script), replace, Objects.requireNonNull(changes));
        try {
            dispatch.accept(job::apply);
        } catch (Throwable failure) {
            job.failPending(failure);
        }
        return job;
    }

    /**
     * Performs the ownership comparison and cleanup under the same lock as every ordinary install.
     *
     * @param token exact submitting job
     * @return current view after cleanup or an identity-safe no-op
     * @throws Exception if clearing this layer would invalidate dependent definitions
     */
    private static synchronized MoleculeView releaseOwned(OwnedCommit token) throws Exception {
        if (OWNER_TOKENS.get(token.owner) != token)
            return currentResult();
        return install(token.owner, MoleculeResources.Data.empty(), batch -> {}, null);
    }

    /**
     * Returns the active authoritative view, or the common view outside a server.
     *
     * @return authoritative view while a server is active, otherwise the registered view
     */
    private static MoleculeView currentResult() {
        return MoleculeServerEvents.activeServer() == null ? view : MoleculeServerEvents.view();
    }

    /**
     * One queued/applied owner generation. No job monitor is held while invoking user code or the registry.
     */
    private static final class OwnedCommit implements RegistrationJob {
        /**
         * Exact owner of this contribution.
         */
        private final Owner owner;
        /**
         * Whether this publication replaces the complete owner layer.
         */
        private final boolean replace;
        /**
         * Immutable-capture operations applied to a private draft.
         */
        private final Consumer<MoleculeBatch> changes;
        /**
         * Atomic publication state; only PENDING can be cancelled.
         */
        private final java.util.concurrent.atomic.AtomicReference<State> state = new java.util.concurrent.atomic.AtomicReference<>(
                State.PENDING);
        /**
         * Observation-only completion of this operation.
         */
        private final CompletableFuture<MoleculeView> result = new CompletableFuture<>();
        /**
         * One conditional cleanup operation, shared by repeated release requests.
         */
        private final java.util.concurrent.atomic.AtomicReference<CompletableFuture<MoleculeView>> cleanup = new java.util.concurrent.atomic.AtomicReference<>();
        /**
         * Published.
         */
        private volatile MoleculeView published;
        /**
         * First retained failure.
         */
        private volatile Throwable failure;
        /**
         * Released.
         */
        private volatile boolean released;
        /**
         * Captures this owner’s unpublished edits and replacement mode.
         *
         * @param owner exact scope
         * @param replace empty/update mode
         * @param changes detached edits
         */
        private OwnedCommit(Owner owner, boolean replace, Consumer<MoleculeBatch> changes) {
            this.owner = owner;
            this.replace = replace;
            this.changes = changes;
        }

        /**
         * Applies once; cancellation cannot win after this method enters APPLYING.
         */
        private void apply() {
            if (!state.compareAndSet(State.PENDING, State.APPLYING))
                return;
            try {
                published = install(owner, replace ? MoleculeResources.Data.empty() : null, changes, this);
                state.set(State.SUCCEEDED);
                result.complete(published);
            } catch (Throwable rejected) {
                failure = rejected;
                state.set(State.FAILED);
                result.completeExceptionally(rejected);
            }
        }

        /**
         * Retains a dispatch failure only while publication is still pending.
         *
         * @param rejected failure to dispatch before application
         */
        private void failPending(Throwable rejected) {
            if (state.compareAndSet(State.PENDING, State.FAILED)) {
                failure = rejected;
                result.completeExceptionally(rejected);
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public State state() {
            return state.get();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public MoleculeView view() {
            return published;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Throwable failure() {
            return failure;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public java.util.concurrent.CompletionStage<MoleculeView> completion() {
            return result.minimalCompletionStage();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean cancel() {
            if (!state.compareAndSet(State.PENDING, State.CANCELLED))
                return false;
            result.completeExceptionally(
                    new java.util.concurrent.CancellationException("Registration cancelled before application"));
            return true;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void onComplete(Consumer<RegistrationJob> listener) {
            Objects.requireNonNull(listener);
            result.whenComplete((value, error) -> {
                try {
                    listener.accept(this);
                } catch (Throwable observerFailure) {
                    Avogadro.LOGGER.warn("Registration outcome listener failed", observerFailure);
                }
            });
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public java.util.concurrent.CompletionStage<MoleculeView> release() {
            CompletableFuture<MoleculeView> promise = new CompletableFuture<>(),
                    previous = cleanup.compareAndExchange(null, promise);
            if (previous != null)
                return previous.minimalCompletionStage();
            cancel();
            result.whenComplete(
                    (value, error) -> dispatch(() -> releaseOwned(this)).whenComplete((current, rejected) -> {
                        if (rejected == null) {
                            released = true;
                            promise.complete(current);
                        } else {
                            cleanup.compareAndSet(promise, null);
                            promise.completeExceptionally(rejected);
                        }
                    }));
            return promise.minimalCompletionStage();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean released() {
            return released;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() {
            release().exceptionally(rejected -> {
                Avogadro.LOGGER.warn("Could not release registration owner " + owner.name, rejected);
                return null;
            });
        }
    }

    /**
     * Dispatches commit actions onto the main Minecraft server thread if necessary.
     *
     *
     * @param commit callable task returning a molecule view
     * @return completable future for the task result
     */
    /** Pending authority-thread receipts must terminate when their server stops. */
    private static final java.util.Set<CompletableFuture<MoleculeView>> DISPATCHES = java.util.concurrent.ConcurrentHashMap
            .newKeySet();

    /** Cancels receipts whose scheduled authority action can no longer run. */
    static void serverStopped() {
        for (var receipt : DISPATCHES)
            receipt.cancel(false);
    }

    private static CompletableFuture<MoleculeView> dispatch(java.util.concurrent.Callable<MoleculeView> commit) {
        CompletableFuture<MoleculeView> result = new CompletableFuture<>();
        var server = MoleculeServerEvents.activeServer();
        if (server != null) {
            DISPATCHES.add(result);
            result.whenComplete((value, failure) -> DISPATCHES.remove(result));
            if (MoleculeServerEvents.activeServer() != server)
                result.cancel(false);
        }
        Runnable action = () -> {
            if (result.isDone())
                return;
            try {
                if (server != null && MoleculeServerEvents.activeServer() != server)
                    throw new java.util.concurrent.CancellationException(
                            "Registration belongs to an ended server session");
                result.complete(commit.call());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        };
        try {
            if (server != null && !server.isCallingFromMinecraftThread())
                server.addScheduledTask(action);
            else
                action.run();
        } catch (Throwable rejected) {
            result.completeExceptionally(rejected);
        }
        return result;
    }

    /**
     * Installs new registration changes, validates definitions, updates snapshots, and publishes events.
     *
     *
     * @param owner owner
     * @param replacement replacement data, or {@code null}
     * @param changes batch changes consumer
     * @return updated {@link MoleculeView}
     * @throws Exception if validation or installation fails
     */
    private static synchronized MoleculeView install(Owner owner, MoleculeResources.Data replacement,
            Consumer<MoleculeBatch> changes) throws Exception {
        return install(owner, replacement, changes, null);
    }

    /**
     * Validates and installs data and its lifetime token in the same registry operation.
     *
     * @param owner registration owner
     * @param replacement new layer or null for update
     * @param changes draft edits
     * @param token exact receipt, null for legacy publication
     * @return published authoritative/common snapshot
     * @throws Exception if validation or preparation fails
     */
    private static synchronized MoleculeView install(Owner owner, MoleculeResources.Data replacement,
            Consumer<MoleculeBatch> changes, OwnedCommit token) throws Exception {
        // Validate even callers constructing handles directly; ownership never identifies an arbitrary path.
        owner(owner.name, owner.script);
        if (editing)
            throw new IllegalStateException("Registration updates cannot be nested inside a batch callback");
        Map<Owner, MoleculeResources.Data> next = new LinkedHashMap<>(OWNERS);
        MoleculeBatch batch = new MoleculeBatch(
                replacement == null ? next.getOrDefault(owner, MoleculeResources.Data.empty()) : replacement);
        editing = true;
        try {
            changes.accept(batch);
        } finally {
            editing = false;
        }
        next.put(owner, batch.data());
        MoleculeResources.Data nextMods = combine(next, false);
        MoleculeResources.Data nextScripts = combine(next, true);
        MoleculeResources.Data context = MoleculeServerEvents.registrationSources(nextMods, nextScripts);
        List<String> contextErrors = new ArrayList<>();
        var contextDefinitions = MoleculeLoader.parseAll(context.molecules(), contextErrors::add);
        for (MoleculeResources.Data owned : next.values())
            validate(owned, context, contextDefinitions, contextErrors);
        var prepared = MoleculeServerEvents.prepareSnapshot(context);
        MoleculeView registered = makeView(MoleculeResources.mergeAll(defaults, nextMods, nextScripts),
                view.revision() + 1);
        OWNERS.clear();
        OWNERS.putAll(next);
        if (token == null)
            OWNER_TOKENS.remove(owner);
        else
            OWNER_TOKENS.put(owner, token);
        layers = new Layers(nextMods, nextScripts);
        view = registered;
        boolean authoritative = MoleculeServerEvents.activeServer() != null;
        MoleculeView published = authoritative ? prepared.view() : registered;
        Notifications notifications = NOTIFICATIONS.get();
        notifications.depth++;
        try {
            if (authoritative)
                MoleculeServerEvents.publish(prepared);
            notifyChanged(new MoleculesChangedEvent(MoleculesChangedEvent.Scope.REGISTRATIONS, registered, owner.name));
        } finally {
            notifications.depth--;
            drainNotifications(notifications);
        }
        return published;
    }

    /**
     * Combines owner resources filtered by script status.
     *
     *
     * @param owners map of owners to their resource data
     * @param script script filtering flag
     * @return combined {@link MoleculeResources.Data}
     */
    private static MoleculeResources.Data combine(Map<Owner, MoleculeResources.Data> owners, boolean script) {
        var result = new MoleculeResources.Accumulator(MoleculeResources.Data.empty());
        for (var entry : owners.entrySet())
            if (entry.getKey().script == script)
                result.add(entry.getValue());
        return result.toData();
    }

    /**
     * Validates owned molecule definitions and tags against current context rules and error lists.
     *
     *
     * @param owned owned molecule resource data
     * @param context full context molecule resource data
     * @param contextDefinitions map of pre-parsed context definitions
     * @param contextErrors list of context error strings
     * @throws IllegalArgumentException if validation checks fail
     */
    private static void validate(MoleculeResources.Data owned, MoleculeResources.Data context,
            Map<ResourceLocation, MoleculeDef> contextDefinitions, List<String> contextErrors) {
        Map<ResourceLocation, MoleculeDef> definitions = contextDefinitions;
        List<String> errors = contextErrors;
        if (!owned.molecules().entrySet().stream()
                .allMatch(entry -> entry.getValue().equals(context.molecules().get(entry.getKey())))) {
            Map<ResourceLocation, String> raw = new LinkedHashMap<>(context.molecules());
            raw.putAll(owned.molecules());
            errors = new ArrayList<>();
            definitions = MoleculeLoader.parseAll(raw, errors::add);
        }
        for (ResourceLocation id : owned.molecules().keySet()) {
            if (!definitions.containsKey(id))
                throw new IllegalArgumentException("Invalid registration " + id + ": " + String.join("; ", errors));
        }
        owned.itemTags().forEach(MoleculeRegistrations::validateTag);
        owned.fluidTags().forEach(MoleculeRegistrations::validateTag);
    }

    /**
     * Validates tag JSON syntax, allowed fields, and value identifiers.
     *
     *
     * @param id tag resource location identifier
     * @param json tag JSON string
     * @throws IllegalArgumentException if tag syntax or fields are invalid
     */
    private static void validateTag(ResourceLocation id, String json) {
        var object = JsonParser.parseString(json).getAsJsonObject();
        for (String field : object.keySet()) {
            if (!Set.of("values", "replace").contains(field))
                throw new IllegalArgumentException("Unsupported tag field " + field + " in " + id);
        }
        if (object.has("replace") && (!object.get("replace").isJsonPrimitive()
                || !object.get("replace").getAsJsonPrimitive().isBoolean()))
            throw new IllegalArgumentException("Tag replace must be boolean: " + id);
        if (!object.has("values") || !object.get("values").isJsonArray())
            throw new IllegalArgumentException("Tag values must be an array: " + id);
        for (var value : object.getAsJsonArray("values")) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString())
                throw new IllegalArgumentException("Tag values must be strings: " + id);
            String text = value.getAsString();
            MoleculeLoader.identifier(text.startsWith("#") ? text.substring(1) : text);
        }
    }

    /**
     * Constructs a molecule view from resource data and revision numbers.
     *
     *
     * @param data molecule resource data
     * @param revision revision tracking long
     * @return constructed {@link MoleculeView}
     */
    static MoleculeView makeView(MoleculeResources.Data data, long revision) {
        return new MoleculeView(MoleculeLoader.load(data.molecules(), data.moleculeFallbacks()).definitions(),
                MoleculeResources.parseTags(data.itemTags()), MoleculeResources.parseTags(data.fluidTags()), revision);
    }

    /**
     * Posts a molecules changed event to the Forge event bus, logging errors if listeners fail.
     *
     *
     * @param event molecules changed event
     */
    public static void notifyChanged(MoleculesChangedEvent event) {
        Notifications notifications = NOTIFICATIONS.get();
        notifications.events.addLast(event);
        drainNotifications(notifications);
    }

    /**
     * Caller-thread event queue keeps reentrant publications in commit order without moving callbacks to another
     * thread.
     */
    private static final ThreadLocal<Notifications> NOTIFICATIONS = ThreadLocal.withInitial(Notifications::new);

    /** One caller's nested publication transaction and pending event deliveries. */
    private static final class Notifications {
        /** Complete snapshot events awaiting delivery. */
        final java.util.ArrayDeque<MoleculesChangedEvent> events = new java.util.ArrayDeque<>();
        /** Nested transaction count; server and registration events are queued as one operation. */
        int depth;
        /** Reentrant subscribers append instead of recursively delivering out of order. */
        boolean dispatching;
    }

    /** Drains complete operation notifications; Forge retains its normal per-event subscriber exception semantics. */
    private static void drainNotifications(Notifications notifications) {
        if (notifications.depth != 0 || notifications.dispatching)
            return;
        notifications.dispatching = true;
        try {
            while (!notifications.events.isEmpty()) {
                try {
                    MinecraftForge.EVENT_BUS.post(notifications.events.removeFirst());
                } catch (Throwable failure) {
                    Avogadro.LOGGER.error("Molecule change listener failed after snapshot publication", failure);
                }
            }
        } finally {
            notifications.dispatching = false;
            NOTIFICATIONS.remove();
        }
    }
}
