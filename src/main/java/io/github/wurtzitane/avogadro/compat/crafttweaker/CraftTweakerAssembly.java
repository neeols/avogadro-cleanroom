package io.github.wurtzitane.avogadro.compat.crafttweaker;

import java.util.*;

import io.github.wurtzitane.avogadro.api.*;
import io.github.wurtzitane.avogadro.molecule.BondType;

import crafttweaker.annotations.ZenRegister;
import stanhebben.zenscript.annotations.*;

/**
 * Typed ZenScript authoring over StructureAssembly; paths and chemistry use the existing Java validator.
 */
@ZenRegister
@ZenClass("mods.avogadro.Assembly")
public final class CraftTweakerAssembly {
    /**
     * Unpublished authoring builder.
     */
    private final StructureAssembly.Builder builder = StructureAssembly.builder();
    /**
     * Validated snapshot, null until the draft is consumed.
     */
    private StructureAssembly frozen;
    /**
     * Creates an empty unpublished assembly draft.
     */
    public CraftTweakerAssembly() {}

    /**
     * Rejects access after this owner or builder has expired.
     */
    private void check() {
        if (frozen != null)
            throw new IllegalStateException("Assembly was already built");
    }

    /**
     * Converts the public bond order to the existing Java bond type.
     *
     * @param order order
     * @return single, double, triple or aromatic bond type
     */
    private static BondType type(int order) {
        if (order < 1 || order > 4)
            throw new IllegalArgumentException("Bond order must be 1..4");
        return BondType.values()[order - 1];
    }

    /**
     * Adds a named immutable fragment whose attachments remain addressable by path.
     *
     * @param name part name
     * @param geometry immutable fragment
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly part(String name, CraftTweakerMolecules.Geometry geometry) {
        check();
        builder.part(name, geometry.value);
        return this;
    }

    /**
     * Adds a named frozen assembly under an affine placement.
     *
     * @param name group name
     * @param body frozen assembly
     * @param matrix 3 by 4 affine transform
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly group(String name, CraftTweakerAssembly body, double[][] matrix) {
        check();
        builder.group(name, body.snapshot(), matrix);
        return this;
    }

    /**
     * Replaces the most recently added node’s affine placement.
     *
     * @param matrix 3 by 4 transform replacing the last node's placement
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly transform(double[][] matrix) {
        check();
        builder.transformLast(matrix);
        return this;
    }

    /**
     * Places the most recently added node at the requested translation.
     *
     * @param x displacement
     * @param y displacement
     * @param z displacement
     * @return this draft with last node translated
     */
    @ZenMethod
    public CraftTweakerAssembly translate(double x, double y, double z) {
        return transform(StructureAssembly.translation(x, y, z));
    }

    /**
     * Adds a repeated assembly with a fixed count and step transform.
     *
     * @param name repeat name
     * @param body frozen body
     * @param count literal count
     * @param step 3 by 4 step
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly repeat(String name, CraftTweakerAssembly body, int count, double[][] step) {
        check();
        builder.repeat(name, body.snapshot(), count, step);
        return this;
    }

    /**
     * Adds a repeated assembly whose count comes from a declared network parameter.
     *
     * @param name repeat name
     * @param body frozen body
     * @param parameter count parameter name
     * @param step 3 by 4 step
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly repeatParameter(String name, CraftTweakerAssembly body, String parameter,
            double[][] step) {
        check();
        builder.repeat(name, body.snapshot(), parameter, step);
        return this;
    }

    /**
     * Connects attachment paths in neighboring repetitions.
     *
     * @param from attachment path
     * @param to attachment path
     * @param offset repetition offset
     * @param order bond order
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly neighbor(String from, String to, int offset, int order) {
        check();
        builder.neighbor(from, to, offset, type(order));
        return this;
    }

    /**
     * Connects two explicit attachment paths with the requested bond order.
     *
     * @param from attachment path
     * @param to attachment path
     * @param order bond order
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly link(String from, String to, int order) {
        check();
        builder.link(from, to, type(order));
        return this;
    }

    /**
     * Assigns frozen head and tail assemblies to the repeated structure.
     *
     * @param head frozen head group
     * @param tail frozen tail group
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly endGroups(CraftTweakerAssembly head, CraftTweakerAssembly tail) {
        check();
        builder.endGroups(head.snapshot(), tail.snapshot());
        return this;
    }

    /**
     * Adds a seeded choice between two assemblies using a fixed probability.
     *
     * @param name node
     * @param rule stable random rule
     * @param chance literal probability
     * @param present included group
     * @param absent fallback group
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly choice(String name, String rule, double chance, CraftTweakerAssembly present,
            CraftTweakerAssembly absent) {
        check();
        builder.choice(name, rule, chance, present.snapshot(), absent.snapshot());
        return this;
    }

    /**
     * Adds a seeded assembly choice controlled by a probability parameter.
     *
     * @param name node
     * @param rule random rule
     * @param parameter probability parameter
     * @param present included group
     * @param absent fallback group
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly choiceParameter(String name, String rule, String parameter,
            CraftTweakerAssembly present, CraftTweakerAssembly absent) {
        check();
        builder.choice(name, rule, parameter, present.snapshot(), absent.snapshot());
        return this;
    }

    /**
     * Adds a seeded link rule with a fixed probability and native pairing mode.
     *
     * @param rule stable rule
     * @param from source paths
     * @param to target paths
     * @param pairing paired, broadcast or cartesian
     * @param chance literal probability
     * @param order bond order
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly randomLinks(String rule, String from, String to, String pairing, double chance,
            int order) {
        check();
        builder.randomLinks(rule, from, to, pairing, chance, type(order));
        return this;
    }

    /**
     * Adds a seeded link rule controlled by a probability parameter.
     *
     * @param rule stable rule
     * @param from source paths
     * @param to target paths
     * @param pairing pairing mode
     * @param parameter probability parameter
     * @param order bond order
     * @return this draft
     */
    @ZenMethod
    public CraftTweakerAssembly randomLinksParameter(String rule, String from, String to, String pairing,
            String parameter, int order) {
        check();
        builder.randomLinks(rule, from, to, pairing, parameter, type(order));
        return this;
    }

    /**
     * Freezes the draft; subsequent edits fail.
     *
     * @return this immutable recipe handle
     */
    @ZenMethod
    public CraftTweakerAssembly build() {
        check();
        frozen = builder.build();
        return this;
    }

    /**
     * Captures detached data without mutating the original.
     *
     * @return frozen shared Java assembly
     * @throws IllegalStateException before build
     */
    StructureAssembly snapshot() {
        if (frozen == null)
            throw new IllegalStateException("Build the assembly before using it");
        return frozen;
    }

    /**
     * Expands this frozen assembly into an immutable fragment.
     *
     * @return finite geometry; named parameters require a network request
     */
    @ZenMethod
    public CraftTweakerMolecules.Geometry geometry() {
        return new CraftTweakerMolecules.Geometry(snapshot().build());
    }

    /**
     * Serializes the frozen recipe through the existing Java JSON format.
     *
     * @return native JSON escape hatch
     */
    @ZenMethod
    public String json() {
        return snapshot().toJson().toString();
    }

    /**
     * Typed network parameter and seed declaration over the immutable assembly.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.Network")
    public static final class Network {
        /**
         * Immutable assembly recipe.
         */
        private final StructureAssembly assembly;
        /**
         * Native parameter declarations.
         */
        private final List<PolymerNetworkDefinition.Parameter> parameters = new ArrayList<>();
        /**
         * Repeatable random seed.
         */
        private long seed;
        /**
         * Validated snapshot, null until the draft is consumed.
         */
        private PolymerNetworkDefinition frozen;
        /**
         * Retains the frozen assembly used by this network draft.
         *
         * @param assembly immutable assembly recipe
         */
        Network(CraftTweakerAssembly assembly) {
            this.assembly = assembly.snapshot();
        }

        /**
         * Rejects access after this owner or builder has expired.
         */
        private void check() {
            if (frozen != null)
                throw new IllegalStateException("Network was already built");
        }

        /**
         * Declares or overrides a bounded integer count used during realization.
         *
         * @param name parameter
         * @param min lower count
         * @param max upper count
         * @param initial default count
         * @return this draft
         */
        @ZenMethod
        public Network count(String name, int min, int max, int initial) {
            check();
            parameters.add(PolymerNetworkDefinition.Parameter.count(name, min, max, initial));
            return this;
        }

        /**
         * Declares or overrides a probability used during realization.
         *
         * @param name parameter
         * @param initial default probability
         * @return this draft
         */
        @ZenMethod
        public Network probability(String name, double initial) {
            check();
            parameters.add(PolymerNetworkDefinition.Parameter.probability(name, initial));
            return this;
        }

        /**
         * Sets the seed used by deterministic choices and link rules.
         *
         * @param seed repeatable random seed
         * @return this draft
         */
        @ZenMethod
        public Network seed(long seed) {
            check();
            this.seed = seed;
            return this;
        }

        /**
         * Freezes the completed authoring draft.
         *
         * @return this validated immutable network handle
         */
        @ZenMethod
        public Network build() {
            check();
            frozen = new PolymerNetworkDefinition(parameters, assembly, seed);
            return this;
        }

        /**
         * Captures detached data without mutating the original.
         *
         * @return the validated frozen Java network recipe
         */
        PolymerNetworkDefinition snapshot() {
            if (frozen == null)
                throw new IllegalStateException("Build the network first");
            return frozen;
        }

        /**
         * Starts an independent realization request from the frozen network’s defaults.
         *
         * @return mutable realization request initialized with the network defaults
         */
        @ZenMethod
        public Request request() {
            return new Request(snapshot());
        }

        /**
         * Serializes the frozen recipe through the existing Java JSON format.
         *
         * @return native JSON escape hatch
         */
        @ZenMethod
        public String json() {
            return snapshot().toJson().toString();
        }
    }

    /**
     * One CPU-only realization request; no registration, native window or GPU allocation occurs.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.NetworkRequest")
    public static final class Request {
        /**
         * Immutable network recipe.
         */
        private final PolymerNetworkDefinition network;
        /**
         * Named repeat counts.
         */
        private final Map<String, Integer> counts = new LinkedHashMap<>();
        /**
         * Named probabilities in 0..1.
         */
        private final Map<String, Double> probabilities = new LinkedHashMap<>();
        /**
         * Repeatable random seed.
         */
        private long seed;
        /**
         * Prevents resubmission of an already consumed draft.
         */
        private boolean submitted;
        /**
         * Copies the network’s default counts, probabilities and seed.
         *
         * @param network immutable network recipe
         */
        Request(PolymerNetworkDefinition network) {
            this.network = network;
            var defaults = network.defaults();
            counts.putAll(defaults.counts());
            probabilities.putAll(defaults.probabilities());
            seed = defaults.seed();
        }

        /**
         * Rejects access after this owner or builder has expired.
         */
        private void check() {
            if (submitted)
                throw new IllegalStateException("Request was already realized");
        }

        /**
         * Declares or overrides a bounded integer count used during realization.
         *
         * @param name count parameter
         * @param count bounded count
         * @return this request
         */
        @ZenMethod
        public Request count(String name, int count) {
            check();
            counts.put(name, count);
            return this;
        }

        /**
         * Declares or overrides a probability used during realization.
         *
         * @param name chance parameter
         * @param chance probability
         * @return this request
         */
        @ZenMethod
        public Request probability(String name, double chance) {
            check();
            probabilities.put(name, chance);
            return this;
        }

        /**
         * Sets the seed used by deterministic choices and link rules.
         *
         * @param value realization seed
         * @return this request
         */
        @ZenMethod
        public Request seed(long value) {
            check();
            seed = value;
            return this;
        }

        /**
         * Consumes this request and realizes the network on the caller’s CPU thread.
         *
         * @return immutable realized fragment; validation failures do not publish any definition
         */
        @ZenMethod
        public CraftTweakerMolecules.Geometry realize() {
            return new CraftTweakerMolecules.Geometry(realizePreview().fragment());
        }

        io.github.wurtzitane.avogadro.api.PolymerPreview realizePreview() {
            check();
            submitted = true;
            return network.preview(new NetworkPreviewRequest(counts, probabilities, seed));
        }
    }
}
