package io.github.wurtzitane.avogadro.compat.crafttweaker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import com.google.gson.JsonParser;

import io.github.wurtzitane.avogadro.api.*;
import io.github.wurtzitane.avogadro.molecule.MoleculeRegistrations;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.FluidStack;

import crafttweaker.CraftTweakerAPI;
import crafttweaker.IAction;
import crafttweaker.annotations.ZenRegister;
import crafttweaker.api.item.IItemStack;
import crafttweaker.api.liquid.ILiquidStack;
import crafttweaker.api.minecraft.CraftTweakerMC;
import stanhebben.zenscript.annotations.*;

/**
 * CraftTweaker entry point: {@code import mods.avogadro.Molecules;}.
 *
 * <p>
 * Definitions use the public Java builders and JSON schema. Nothing is installed until {@link Definition#register()} or
 * {@link #registerJson(String, String)} queues a CraftTweaker action. Scripts belong in {@code scripts/*.zs}; Minecraft
 * 1.12 requires a restart after edits. One dedicated script owner keeps these definitions separate from Java and Groovy
 * registrations. This class is discovered by CraftTweaker, never loaded from Avogadro's common entry point. Client
 * tools live separately in {@link CraftTweakerClient}.
 */
@ZenRegister
@ZenClass("mods.avogadro.Molecules")
public final class CraftTweakerMolecules {
    /**
     * O w n e r.
     */
    private static final String OWNER = "crafttweaker";

    private CraftTweakerMolecules() {}

    /** Returns the assigned R/S label at an atom index, or an empty string when unassigned. */
    @ZenMethod
    public static String stereoLabel(String id, int atom) {
        var definition = AvogadroApi.registeredView().get(id);
        var label = definition == null ? null : definition.structure().stereochemistry().get(atom);
        return label == null ? "" : label.name();
    }

    /** Replaces an owner's element colors using packed RGB values. */
    @ZenMethod
    public static void replaceColors(String owner, int priority, Map<String, Integer> colors) {
        ElementColors.replace(owner, priority, colors);
    }

    /** Updates selected colors without changing the owner's priority. */
    @ZenMethod
    public static void patchColors(String owner, Map<String, Integer> colors) {
        ElementColors.patch(owner, colors);
    }

    /** Removes the owner's palette layer. */
    @ZenMethod
    public static void removeColors(String owner) {
        ElementColors.remove(owner);
    }

    /** Creates reusable edits without changing the source molecule. */
    @ZenMethod
    public static SavedEdits edits() {
        return new SavedEdits();
    }

    /** Builds a reusable sequence of geometry edits. */
    @ZenRegister
    @ZenClass("mods.avogadro.SavedEdits")
    public static final class SavedEdits {
        private final StructureEdits.Builder builder = StructureEdits.builder();

        private SavedEdits() {}

        /** Replaces the element at an existing atom index. */
        @ZenMethod
        public SavedEdits replaceAtom(int atom, String element) {
            builder.replaceAtom(atom, element);
            return this;
        }

        /** Moves an existing atom. */
        @ZenMethod
        public SavedEdits moveAtom(int atom, double x, double y, double z) {
            builder.moveAtom(atom, x, y, z);
            return this;
        }

        /** Appends an atom at the given coordinates. */
        @ZenMethod
        public SavedEdits atom(String element, double x, double y, double z) {
            builder.atom(element, x, y, z);
            return this;
        }

        /** Adds or replaces a bond using its integer order. */
        @ZenMethod
        public SavedEdits setBond(int from, int to, int order) {
            builder.setBond(from, to, Definition.bondOrder(order));
            return this;
        }
    }

    /**
     * Suppresses the automatic molecule preview for an item while retaining its associations.
     *
     * @param itemId exact item registry identifier
     */
    @ZenMethod
    public static void excludeItemTooltip(String itemId) {
        AvogadroApi.excludeItemTooltip(new ResourceLocation(itemId));
    }

    /**
     * Creates the sample item for a registered definition that generates one.
     *
     * @param id registered molecule ID
     * @return the CraftTweaker item stack, or an empty stack when unavailable
     */
    @ZenMethod
    public static IItemStack sampleItem(String id) {
        var definition = AvogadroApi.registeredView().get(id);
        return CraftTweakerMC
                .getIItemStack(definition == null ? ItemStack.EMPTY : AvogadroApi.moleculeItem(definition));
    }

    /**
     * Calculates molar mass from a chemical formula using standard atomic weights.
     *
     * @param formula chemical formula
     * @return grams per mole
     */
    @ZenMethod
    public static double molarMass(String formula) {
        return AvogadroApi.weight(formula).molarMass();
    }

    /**
     * Returns a snapshot of startup definitions and retained registrations.
     *
     * @return explicitly labelled common startup query snapshot
     */
    @ZenMethod
    public static CraftTweakerQuery registered() {
        return new CraftTweakerQuery(io.github.wurtzitane.avogadro.api.MoleculeSnapshot.registered());
    }

    /**
     * Returns a snapshot of the active server's authoritative definitions.
     *
     * @return authoritative server query snapshot, empty outside an active server
     */
    @ZenMethod
    public static CraftTweakerQuery server() {
        return new CraftTweakerQuery(io.github.wurtzitane.avogadro.api.MoleculeSnapshot.server());
    }

    /**
     * Starts an assembly draft for placing and connecting fragments.
     *
     * @return empty typed assembly draft for common initialization
     */
    @ZenMethod
    public static CraftTweakerAssembly assembly() {
        return new CraftTweakerAssembly();
    }

    /**
     * Prepares an immutable network realization on the shared CPU workers.
     *
     * @param assembly frozen recipe
     * @return typed network draft
     */
    @ZenMethod
    public static CraftTweakerAssembly.Network network(CraftTweakerAssembly assembly) {
        return new CraftTweakerAssembly.Network(assembly);
    }

    /**
     * Starts a typed atomic definition/tag transaction in a dedicated script owner scope.
     *
     * @param owner stable lowercase name identifying this script contribution
     * @return unpublished single-use draft
     */
    @ZenMethod
    public static CraftTweakerTransaction transaction(String owner) {
        return new CraftTweakerTransaction(owner);
    }

    /**
     * Starts a fluent definition. The ID is validated at registration, and should use your pack namespace.
     *
     *
     * @param id stable identifier such as {@code mypack:water}
     * @return mutable authoring handle, not yet registered
     */
    @ZenMethod
    public static Definition molecule(String id) {
        return new Definition(id);
    }

    /**
     * Starts a reusable coordinate fragment. Atoms receive zero-based insertion indices.
     *
     *
     * @return empty fragment builder with named attachment support
     */
    @ZenMethod
    public static Fragment fragment() {
        return new Fragment();
    }

    /**
     * Queues a complete public JSON recipe, including copies, edits, constraints, assemblies and networks. Syntax is
     * checked before queuing; copy sources resolve against the real combined registry at commit.
     *
     *
     * @param id molecule ID
     * @param json complete definition object; this is the same schema as a JSON file
     */
    @ZenMethod
    public static void registerJson(String id, String json) {
        MoleculeSpec snapshot = MoleculeSpec.fromJson(id, json);
        action("Register Avogadro molecule " + id, () -> registration().register(snapshot));
    }

    /**
     * Atomically replaces all CraftTweaker definitions with a keyed JSON object. Use this for interdependent copies; no
     * intermediate registry is exposed.
     *
     *
     * @param json object mapping namespaced IDs to complete definition objects
     */
    @ZenMethod
    public static void replaceJson(String json) {
        MoleculeBatch batch = new MoleculeBatch();
        JsonParser.parseString(json).getAsJsonObject().entrySet()
                .forEach(entry -> batch.register(MoleculeSpec.fromJson(entry.getKey(), entry.getValue().toString())));
        action("Replace Avogadro CraftTweaker definitions", () -> registration().replace(batch));
    }

    /**
     * Removes this script owner's entry only; a lower-priority definition may become visible.
     *
     *
     * @param id exact namespaced molecule ID
     */
    @ZenMethod
    public static void remove(String id) {
        action("Remove Avogadro molecule " + id, () -> registration().unregister(id));
    }

    /**
     * Defines or extends an item selector tag in the CraftTweaker layer.
     *
     *
     * @param id namespaced tag ID
     * @param replace whether to replace the lower-priority tag
     * @param selectors item IDs, metadata/NBT selectors or nested tag selectors
     */
    @ZenMethod
    public static void itemTag(String id, boolean replace, String[] selectors) {
        String[] snapshot = selectors.clone();
        action("Define Avogadro item tag " + id, () -> registration().update(b -> b.itemTag(id, replace, snapshot)));
    }

    /**
     * Defines or extends a fluid selector tag without dropping NBT requirements.
     *
     *
     * @param id namespaced tag ID
     * @param replace whether to replace the lower-priority tag
     * @param selectors fluid IDs, NBT selectors or nested tag selectors
     */
    @ZenMethod
    public static void fluidTag(String id, boolean replace, String[] selectors) {
        String[] snapshot = selectors.clone();
        action("Define Avogadro fluid tag " + id, () -> registration().update(b -> b.fluidTag(id, replace, snapshot)));
    }

    /**
     * Lists the effective registered view's stable molecule IDs; this does not read client resource overrides.
     *
     *
     * @return sorted detached IDs
     */
    @ZenMethod
    public static String[] ids() {
        return AvogadroApi.registeredView().definitions().keySet().stream().map(Object::toString).sorted()
                .toArray(String[]::new);
    }

    /**
     * Queries the authoritative server view, separately from client presentation.
     *
     *
     * @return sorted authoritative IDs, empty when no server view is active
     */
    @ZenMethod
    public static String[] serverIds() {
        return AvogadroApi.serverView().definitions().keySet().stream().map(Object::toString).sorted()
                .toArray(String[]::new);
    }

    /**
     * Resolves a complete item stack with metadata, NBT and existing container matching.
     *
     *
     * @param item CraftTweaker stack
     * @return matching registered molecule ID, or empty text
     */
    @ZenMethod
    public static String findItem(IItemStack item) {
        var found = AvogadroApi.registeredView().find((ItemStack) item.getInternal());
        return found == null ? "" : found.id().toString();
    }

    /**
     * Resolves a fluid stack using the shared NBT-aware selectors.
     *
     *
     * @param fluid CraftTweaker liquid stack
     * @return matching registered molecule ID, or empty text
     */
    @ZenMethod
    public static String findFluid(ILiquidStack fluid) {
        var found = AvogadroApi.registeredView().find((FluidStack) fluid.getInternal());
        return found == null ? "" : found.id().toString();
    }

    /**
     * Takes an immutable geometry snapshot from the registered view.
     *
     *
     * @param id existing molecule ID
     * @return reusable geometry, independent of later definition replacements
     * @throws IllegalArgumentException if the ID is absent
     */
    @ZenMethod
    public static Geometry geometry(String id) {
        var definition = AvogadroApi.registeredView().get(id);
        if (definition == null)
            throw new IllegalArgumentException("Unknown molecule: " + id);
        return new Geometry(StructureFragment.from(definition));
    }

    /**
     * Authors the complete structure-recipe schema, including cells and operations, through the shared parser.
     *
     *
     * @param json structure recipe object, not a complete molecule definition
     * @return immutable validated geometry
     */
    @ZenMethod
    public static Geometry structureJson(String json) {
        return new Geometry(io.github.wurtzitane.avogadro.molecule.StructureRecipe
                .parse(JsonParser.parseString(json).getAsJsonObject()));
    }

    /**
     * Uses the shared script layer so server JSON and other script owners keep their established precedence.
     *
     * @return registration result
     */
    private static MoleculeRegistration registration() {
        return MoleculeRegistrations.owner(OWNER, true);
    }

    /**
     * Queues the immutable authoring snapshot with CraftTweaker. Completed startup failures propagate to its action
     * logger; asynchronous server-thread failures are logged without blocking either game thread.
     *
     * @param description description
     * @param commit commit
     */
    private static void action(String description, Supplier<CompletableFuture<MoleculeView>> commit) {
        CraftTweakerAPI.apply(new IAction() {
            @Override
            public String describe() {
                return description;
            }

            @Override
            public void apply() {
                var future = commit.get();
                if (future.isDone())
                    future.join();
                else
                    future.whenComplete((view, failure) -> {
                        if (failure != null)
                            CraftTweakerAPI.logError(description + ": " + failure.getMessage());
                    });
            }
        });
    }

    /**
     * Fluent ZenScript definition. Values are snapshotted when registering, so later authoring cannot mutate an action.
     * Common methods cover everyday models; {@link #field(String, String)} exposes the entire public schema.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.Definition")
    public static final class Definition {
        /**
         * Stable identifier.
         */
        private final String id;
        /**
         * Fields.
         */
        private final Map<String, Object> fields = new LinkedHashMap<>();
        /**
         * Starts a definition draft with the supplied molecule ID; registration happens separately.
         *
         * @param id stable identifier
         */
        private Definition(String id) {
            this.id = id;
        }

        /**
         * Sets the molecule's translated or literal display name.
         *
         * @param value translated or literal display name
         * @return this definition
         */
        @ZenMethod
        public Definition name(String value) {
            fields.put("name", value);
            return this;
        }

        /**
         * Overrides the player's item-slot preference for this molecule's HEI card.
         *
         * @param visible whether to show an associated item when one is available
         * @return this definition
         */
        @ZenMethod
        public Definition heiItemSlot(boolean visible) {
            var presentation = new LinkedHashMap<String, Object>();
            Object previous = fields.get("presentation");
            if (previous instanceof Map<?, ?> values)
                values.forEach((key, value) -> presentation.put(key.toString(), value));
            presentation.put("hei_item_slot", visible);
            fields.put("presentation", presentation);
            return this;
        }

        /**
         * Uses SMILES to generate the molecule's atoms and bonds.
         *
         * @param value supported SMILES; implicit hydrogens follow the shared parser
         * @return this definition
         */
        @ZenMethod
        public Definition smiles(String value) {
            fields.put("smiles", value);
            return this;
        }

        /**
         * Sets the displayed formula; the formula alone does not create geometry.
         *
         * @param value ordinary formula digits, such as H2O
         * @return this definition
         */
        @ZenMethod
        public Definition formula(String value) {
            fields.put("formula", value);
            return this;
        }

        /**
         * Copies the named molecule when this definition is resolved, leaving the source unchanged.
         *
         * @param value source molecule ID; sources resolve at commit
         * @return this definition
         */
        @ZenMethod
        public Definition copy(String value) {
            fields.put("copy", value);
            return this;
        }

        /**
         * Controls whether a sample variant of avogadro:molecule is available.
         *
         * @param value whether to expose a generated example item
         * @return this definition
         */
        @ZenMethod
        public Definition generateItem(boolean value) {
            fields.put("generate_item", value);
            return this;
        }

        /**
         * Controls whether filled containers can match this molecule.
         *
         * @param value whether filled containers can match this molecule
         * @return this definition
         */
        @ZenMethod
        public Definition matchContainers(boolean value) {
            fields.put("match_containers", value);
            return this;
        }

        /**
         * Adds a precise stack selector, preserving metadata and NBT; stack count is irrelevant.
         *
         *
         * @param stack nonempty CraftTweaker item stack, such as a bracket expression with tags
         * @return this definition
         */
        @ZenMethod
        public Definition item(IItemStack stack) {
            add("items", ((ItemStack) stack.getInternal()).copy());
            return this;
        }

        /**
         * Adds a tagged fluid selector. Amount does not affect matching except that empty stacks are invalid.
         *
         *
         * @param stack nonempty CraftTweaker liquid stack
         * @return this definition
         */
        @ZenMethod
        public Definition fluid(ILiquidStack stack) {
            add("fluids", ((FluidStack) stack.getInternal()).copy());
            return this;
        }

        /** Matches a fluid with an extra string tag without changing the caller's stack. */
        @ZenMethod
        public Definition fluidWithStringTag(ILiquidStack stack, String key, String value) {
            var tagged = ((FluidStack) stack.getInternal()).copy();
            if (tagged.tag == null) {
                tagged.tag = new NBTTagCompound();
            }
            tagged.tag.setString(key, value);
            add("fluids", tagged);
            return this;
        }

        /**
         * Adds an item, metadata/NBT or item-tag association.
         *
         * @param selector exact item/metadata/NBT selector or tag reference
         * @return this definition
         */
        @ZenMethod
        public Definition itemSelector(String selector) {
            add("items", selector);
            return this;
        }

        /**
         * Adds a fluid, NBT or fluid-tag association.
         *
         * @param selector fluid/NBT selector or tag reference
         * @return this definition
         */
        @ZenMethod
        public Definition fluidSelector(String selector) {
            add("fluids", selector);
            return this;
        }

        /**
         * Imports a snapshot of a reusable fragment; no chemical changes or coordinate inference occur.
         *
         *
         * @param fragment completed fragment authoring handle
         * @return this definition
         */
        @ZenMethod
        public Definition structure(Fragment fragment) {
            fields.put("structure", fragment.builder.build().toJson());
            return this;
        }

        /**
         * Defines nuclear/electron populations for all atoms with one symbol.
         *
         *
         * @param symbol element symbol
         * @param protons atomic number
         * @param neutrons reference isotope neutron count
         * @param shells electrons in each shell; must match the neutral population
         * @return this definition
         */
        @ZenMethod
        public Definition element(String symbol, int protons, int neutrons, int[] shells) {
            Object current = fields.get("elements");
            com.google.gson.JsonObject elements = current == null
                    ? new com.google.gson.JsonObject()
                    : new com.google.gson.Gson().toJsonTree(current).getAsJsonObject();
            elements.add(symbol,
                    new AtomicConfiguration(protons, neutrons, 0, java.util.Arrays.stream(shells).boxed().toList())
                            .toJson());
            fields.put("elements", elements);
            return this;
        }

        private Definition addSelector(String field, String value) {
            var entries = new ArrayList<Object>();
            if (fields.get(field) instanceof Iterable<?> existing)
                existing.forEach(entries::add);
            entries.add(value);
            fields.put(field, entries);
            return this;
        }

        /** Adds a link to another registered molecule. */
        @ZenMethod
        public Definition component(String id) {
            return addSelector("components", id);
        }

        /** Adds a material identifier to the definition. */
        @ZenMethod
        public Definition material(String id) {
            return addSelector("materials", id);
        }

        /** Sets the inspection category. */
        @ZenMethod
        public Definition classification(String value) {
            return inspection("classification", value);
        }

        /** Adds a text field to the inspection card. */
        @ZenMethod
        public Definition inspection(String key, String value) {
            var inspection = objectField("inspection");
            inspection.addProperty(key, value);
            return this;
        }

        /** Sets the nuclear data for one atom, including charged and bare ions. */
        @ZenMethod
        public Definition atomConfiguration(int atom, int protons, int neutrons, int charge, int[] shells) {
            objectField("atom_configurations").add(Integer.toString(atom),
                    new AtomicConfiguration(protons, neutrons, charge, java.util.Arrays.stream(shells).boxed().toList())
                            .toJson());
            return this;
        }

        /** Sets the number of unpaired electrons on one atom. */
        @ZenMethod
        public Definition radical(int atom, int electrons) {
            var annotations = objectField("atom_annotations");
            var key = Integer.toString(atom);
            if (!annotations.has(key))
                annotations.add(key, new com.google.gson.JsonObject());
            annotations.getAsJsonObject(key).addProperty("radical_electrons", electrons);
            return this;
        }

        /** Sets the dimensions, angles and origin of the crystal cell. */
        @ZenMethod
        public Definition crystalCell(double a, double b, double c, double alpha, double beta, double gamma, double x,
                double y, double z) {
            fields.put("crystal", new CrystalCell(a, b, c, alpha, beta, gamma, x, y, z).toJson());
            return this;
        }

        /** Adds a bond-length constraint to the molecule. */
        @ZenMethod
        public Definition bondLength(int from, int to, double length) {
            return addConstraint(StructureConstraints.builder().bondLength(from, to, length).build());
        }

        /** Adds a dihedral constraint to the molecule. */
        @ZenMethod
        public Definition dihedral(int a, int b, int c, int d, double degrees) {
            return addConstraint(StructureConstraints.builder().dihedral(a, b, c, d, degrees).build());
        }

        /** Sets the repeat unit, attachment indices, caps and default length of a linear polymer. */
        @ZenMethod
        public Definition polymer(Geometry unit, int head, int tail, double x, double y, double z, int order,
                Geometry headCap, int headAttachment, int headOrder, Geometry tailCap, int tailAttachment,
                int tailOrder, int units) {
            fields.put("polymer", new PolymerDefinition(unit.value, head, tail, new PolymerDefinition.Vector(x, y, z),
                    bondOrder(order), new PolymerDefinition.Cap(headCap.value, headAttachment, bondOrder(headOrder)),
                    new PolymerDefinition.Cap(tailCap.value, tailAttachment, bondOrder(tailOrder)), units).toJson());
            return this;
        }

        /** Changes an element in the copied structure. */
        @ZenMethod
        public Definition replaceAtom(int index, String element) {
            return addEdit(StructureEdits.builder().replaceAtom(index, element).build());
        }

        /** Moves an atom in the copied structure. */
        @ZenMethod
        public Definition moveAtom(int index, double x, double y, double z) {
            return addEdit(StructureEdits.builder().moveAtom(index, x, y, z).build());
        }

        /** Appends an atom to the copied structure. */
        @ZenMethod
        public Definition appendAtom(String element, double x, double y, double z) {
            return addEdit(StructureEdits.builder().atom(element, x, y, z).build());
        }

        /** Sets a bond between two atom indices in the copied structure. */
        @ZenMethod
        public Definition setBond(int from, int to, int order) {
            return addEdit(StructureEdits.builder().setBond(from, to, bondOrder(order)).build());
        }

        /** Applies a saved sequence of edits to the definition's geometry. */
        @ZenMethod
        public Definition edits(SavedEdits edits) {
            return addEdit(edits.builder.build());
        }

        private Definition addEdit(StructureEdits edit) {
            var values = (com.google.gson.JsonArray) fields.computeIfAbsent("edits",
                    unused -> new com.google.gson.JsonArray());
            values.addAll(edit.toJson());
            return this;
        }

        private static io.github.wurtzitane.avogadro.molecule.BondType bondOrder(int order) {
            var types = io.github.wurtzitane.avogadro.molecule.BondType.values();
            if (order < 1 || order > types.length) {
                throw new IllegalArgumentException("Bond order must be between 1 and " + types.length);
            }
            return types[order - 1];
        }

        private com.google.gson.JsonObject objectField(String name) {
            return (com.google.gson.JsonObject) fields.computeIfAbsent(name,
                    unused -> new com.google.gson.JsonObject());
        }

        private Definition addConstraint(StructureConstraints constraint) {
            var values = (com.google.gson.JsonArray) fields.computeIfAbsent("constraints",
                    unused -> new com.google.gson.JsonArray());
            values.addAll(constraint.toJson());
            return this;
        }

        /**
         * Sets any public definition field using one JSON value. Unknown fields fail shared validation at registration.
         * This enables atomic overrides, crystal cells, polymers, networks, constraints, edits and assembly recipes.
         *
         *
         * @param key exact public schema field
         * @param jsonValue JSON object, array, number, boolean or quoted string
         * @return this definition
         */
        @ZenMethod
        public Definition field(String key, String jsonValue) {
            var parsed = JsonParser.parseString(jsonValue);
            // Associations need Java lists so the shared builder can retain stack-aware conversion.
            if (java.util.Set.of("items", "fluids", "item_tags", "fluid_tags", "materials").contains(key)) {
                var values = new ArrayList<Object>();
                parsed.getAsJsonArray().forEach(v -> values.add(v.getAsString()));
                fields.put(key, values);
            } else
                fields.put(key, parsed);
            return this;
        }

        /**
         * Adds a typed item-tag association without embedding an array in JSON.
         *
         * @param id namespaced tag ID defined by this transaction or an existing source
         * @return this definition
         */
        @ZenMethod
        public Definition itemTag(String id) {
            add("item_tags", Objects.requireNonNull(id));
            return this;
        }

        /**
         * Adds a typed fluid-tag association without embedding an array in JSON.
         *
         * @param id namespaced fluid-tag ID
         * @return this definition
         */
        @ZenMethod
        public Definition fluidTag(String id) {
            add("fluid_tags", Objects.requireNonNull(id));
            return this;
        }

        /**
         * Uses an immutable transformed or edited geometry as this molecule's structure.
         *
         *
         * @param geometry complete shared geometry, including attachment metadata
         * @return this declaration
         */
        @ZenMethod
        public Definition geometry(Geometry geometry) {
            fields.put("structure", geometry.value.toJson());
            return this;
        }

        /**
         * Starts an assembly draft for placing and connecting fragments.
         *
         * @param recipe frozen assembly
         * @return this authoring definition
         */
        @ZenMethod
        public Definition assembly(CraftTweakerAssembly recipe) {
            fields.put("structure", Map.of("assembly", recipe.snapshot().toJson()));
            return this;
        }

        /**
         * Prepares an immutable network realization on the shared CPU workers.
         *
         * @param network frozen network
         * @return this authoring definition
         */
        @ZenMethod
        public Definition network(CraftTweakerAssembly.Network network) {
            fields.put("polymer_network", network.snapshot().toJson());
            return this;
        }

        /**
         * Copies the named molecule when this definition is resolved, leaving the source unchanged.
         *
         * @return detached definition for an atomic transaction
         */
        MoleculeSpec snapshot() {
            return MoleculeBuilder.from(id, fields).build();
        }

        /**
         * Builds and queues one immutable definition through CraftTweaker's action system.
         */
        @ZenMethod
        public void register() {
            MoleculeSpec snapshot = snapshot();
            action("Register Avogadro molecule " + id, () -> registration().register(snapshot));
        }

        /**
         * Retains Java objects until the shared builder serializes precise stack selectors.
         *
         * @param field field
         * @param value value of the declared type
         */
        @SuppressWarnings("unchecked")
        private void add(String field, Object value) {
            ((java.util.List<Object>) fields.computeIfAbsent(field, k -> new ArrayList<>())).add(value);
        }
    }

    /**
     * Reusable fragment authoring handle. The real StructureBuilder owns validation and immutable snapshots.
     * Coordinates are in angstroms. Attachments name atoms; they never move or chemically modify them.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.Fragment")
    public static final class Fragment {
        /**
         * Unpublished authoring builder.
         */
        private final StructureBuilder builder = new StructureBuilder();
        private Fragment() {}

        /** Sets the nuclear data for an atom in a reusable fragment. */
        @ZenMethod
        public Fragment atomConfiguration(int atom, int protons, int neutrons, int charge, int[] shells) {
            builder.atomConfiguration(atom, new AtomicConfiguration(protons, neutrons, charge,
                    java.util.Arrays.stream(shells).boxed().toList()));
            return this;
        }

        /**
         * Appends an atom at the supplied coordinates.
         *
         * @param symbol real or registered fictional element
         * @param x x coordinate
         * @param y y coordinate
         * @param z z coordinate
         * @return this fragment
         */
        @ZenMethod
        public Fragment atom(String symbol, double x, double y, double z) {
            builder.atom(symbol, x, y, z);
            return this;
        }

        /**
         * Reads bond.
         *
         * @param from first current atom index
         * @param to second current atom index
         * @param order 1 single, 2 double, 3 triple, 4 quadruple
         * @return this fragment
         */
        @ZenMethod
        public Fragment bond(int from, int to, int order) {
            if (order < 1 || order > 4)
                throw new IllegalArgumentException("Bond order must be 1â€“4");
            builder.bond(from, to, io.github.wurtzitane.avogadro.molecule.BondType.values()[order - 1]);
            return this;
        }

        /**
         * Reads attachment.
         *
         * @param name unique connection label
         * @param atom zero-based index
         * @return this fragment
         */
        @ZenMethod
        public Fragment attachment(String name, int atom) {
            builder.attachment(name, atom);
            return this;
        }

        /** Appends a labelled placeholder for a substituent. */
        @ZenMethod
        public Fragment rGroup(String label, double x, double y, double z) {
            builder.addRGroup(label, x, y, z);
            return this;
        }

        /** Sets the maximum number of random links an atom can receive. */
        @ZenMethod
        public Fragment randomLinkCapacity(int atom, int capacity) {
            builder.randomLinkCapacity(atom, capacity);
            return this;
        }

        /** Sets the number of unpaired electrons on an atom. */
        @ZenMethod
        public Fragment radical(int atom, int electrons) {
            builder.radical(atom, electrons);
            return this;
        }

        /**
         * Adds one lattice vector set; repeat before converting a unit cell to molecule geometry.
         *
         *
         * @param vectors one to three independent three-component vectors
         * @return this builder
         */
        @ZenMethod
        public Fragment cell(double[][] vectors) {
            builder.cell(vectors);
            return this;
        }

        /**
         * Connects atoms across cell offsets without inferring chemical bonding.
         *
         *
         * @param from basis atom
         * @param to basis atom
         * @param offset one offset per lattice vector
         * @param type shared bond type name
         * @return this builder
         */
        @ZenMethod
        public Fragment link(int from, int to, int[] offset, String type) {
            builder.link(from, to, offset, type);
            return this;
        }

        /**
         * Returns immutable snapshot for transformation and editing; the builder remains reusable.
         *
         *
         * @return immutable snapshot for transformation and editing; the builder remains reusable
         */
        @ZenMethod
        public Geometry build() {
            return new Geometry(builder.build());
        }

        /**
         * Reads json.
         *
         * @return immutable snapshot as public structure JSON, usable in assembly recipes
         */
        @ZenMethod
        public String json() {
            return builder.build().toJson().toString();
        }
    }

    /**
     * Immutable geometry exposing the shared transforms, cell expansion and edit engine to ZenScript.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.Geometry")
    public static final class Geometry {
        /**
         * Exact immutable Java fragment, including atomic overrides and attachment metadata.
         */
        final StructureFragment value;
        /**
         * Retains immutable geometry.
         *
         *
         * @param value shared fragment
         */
        Geometry(StructureFragment value) {
            this.value = value;
        }

        /**
         * Returns atom count.
         *
         *
         * @return atom count
         */
        @ZenMethod
        public int atoms() {
            return value.atoms().size();
        }

        /**
         * Returns bond count.
         *
         *
         * @return bond count
         */
        @ZenMethod
        public int bonds() {
            return value.bonds().size();
        }

        /**
         * Returns public structure JSON including metadata.
         *
         *
         * @return public structure JSON including metadata
         */
        @ZenMethod
        public String json() {
            return value.toJson().toString();
        }

        /**
         * Returns an independent editor; source geometry stays unchanged.
         *
         *
         * @return an independent editor; source geometry stays unchanged
         */
        @ZenMethod
        public Edit edit() {
            return new Edit(value.edit());
        }

        /**
         * Moves every atom without changing connectivity.
         *
         *
         * @param x x coordinate or axis component
         * @param y y coordinate or axis component
         * @param z z coordinate or axis component
         * @return new geometry; the source is unchanged
         */
        @ZenMethod
        public Geometry translate(double x, double y, double z) {
            return new Geometry(value.translate(x, y, z));
        }

        /**
         * Uniformly scales coordinates.
         *
         *
         * @param factor finite scale factor
         * @return new geometry; the source is unchanged
         */
        @ZenMethod
        public Geometry scale(double factor) {
            return new Geometry(value.scale(factor));
        }

        /**
         * Rotates about a nonzero axis through the origin.
         *
         *
         * @param x x coordinate or axis component
         * @param y y coordinate or axis component
         * @param z z coordinate or axis component
         * @param degrees angle in degrees
         * @return new geometry; the source is unchanged
         */
        @ZenMethod
        public Geometry rotate(double x, double y, double z, double degrees) {
            return new Geometry(value.rotate(x, y, z, degrees));
        }

        /**
         * Applies a validated three-row affine transform.
         *
         *
         * @param matrix three-row affine matrix
         * @return new geometry; the source is unchanged
         */
        @ZenMethod
        public Geometry affine(double[][] matrix) {
            return new Geometry(value.affine(matrix));
        }

        /**
         * Appends immutable geometry with shared validation.
         *
         *
         * @param other fragment to append
         * @return new geometry; the source is unchanged
         */
        @ZenMethod
        public Geometry append(Geometry other) {
            return new Geometry(value.append(other.value));
        }

        /**
         * Qualifies attachment names for reusable parts.
         *
         *
         * @param prefix attachment qualifier
         * @return new geometry; the source is unchanged
         */
        @ZenMethod
        public Geometry qualified(String prefix) {
            return new Geometry(value.qualified(prefix));
        }

        /**
         * Expands a unit cell with explicit counts and periodic boundary flags.
         *
         *
         * @param counts positive repeat counts, one per lattice vector
         * @param wrap periodic flags, one per lattice vector
         * @return new geometry; the source is unchanged
         */
        @ZenMethod
        public Geometry repeat(int[] counts, boolean[] wrap) {
            return new Geometry(value.repeat(counts, wrap));
        }

        /** Repeats a conventional crystal cell equally on the three axes. */
        @ZenMethod
        public Geometry repeatCrystal(int count, double a, double b, double c, double alpha, double beta, double gamma,
                boolean bonds) {
            var cell = new CrystalCell(a, b, c, alpha, beta, gamma);
            return new Geometry(StructureFragment
                    .from(CrystalGeometry.repeat(value.toStructure("avogadro:crystal_basis"), cell, count, bonds)));
        }

        /**
         * Rolls finite geometry onto a cylinder without inferring seam bonds.
         *
         *
         * @param origin three-component cylinder origin
         * @param around circumference direction
         * @param along perpendicular axial direction
         * @param circumference positive cylinder circumference
         * @return new geometry; the source is unchanged
         */
        @ZenMethod
        public Geometry wrapCylinder(double[] origin, double[] around, double[] along, double circumference) {
            return new Geometry(value.wrapCylinder(origin, around, along, circumference));
        }
    }

    /**
     * Mutable edit session over a private copy of immutable geometry.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.GeometryEdit")
    public static final class Edit {
        /**
         * Shared editor with current-index semantics.
         */
        private final StructureEditor value;
        /**
         * Retains a fresh edit session.
         *
         *
         * @param value shared editor
         */
        private Edit(StructureEditor value) {
            this.value = value;
        }

        /**
         * Returns validated fragment plus original-to-final index map.
         *
         *
         * @return validated fragment plus original-to-final index map
         */
        @ZenMethod
        public Edited build() {
            return new Edited(value.build());
        }

        /**
         * Moves one current atom.
         *
         *
         * @param index current zero-based atom index
         * @param x x coordinate or axis component
         * @param y y coordinate or axis component
         * @param z z coordinate or axis component
         * @return this edit session
         */
        @ZenMethod
        public Edit moveAtom(int index, double x, double y, double z) {
            value.moveAtom(index, x, y, z);
            return this;
        }

        /**
         * Replaces an element and clears incompatible atomic overrides.
         *
         *
         * @param index current zero-based atom index
         * @param element element symbol
         * @return this edit session
         */
        @ZenMethod
        public Edit replaceAtom(int index, String element) {
            value.replaceAtom(index, element);
            return this;
        }

        /**
         * Removes a whole selection and remaps bonds and attachments.
         *
         *
         * @param indices current indices, resolved together before removal
         * @return this edit session
         */
        @ZenMethod
        public Edit removeAtoms(int[] indices) {
            value.removeAtoms(indices);
            return this;
        }

        /**
         * Appends one explicitly authored atom.
         *
         *
         * @param element element symbol
         * @param x x coordinate or axis component
         * @param y y coordinate or axis component
         * @param z z coordinate or axis component
         * @return this edit session
         */
        @ZenMethod
        public Edit atom(String element, double x, double y, double z) {
            value.atom(element, x, y, z);
            return this;
        }

        /**
         * Sets or replaces an explicit bond.
         *
         *
         * @param from first current atom index
         * @param to second current atom index
         * @param type shared bond type name such as SINGLE or DOUBLE
         * @return this edit session
         */
        @ZenMethod
        public Edit setBond(int from, int to, String type) {
            value.setBond(from, to,
                    io.github.wurtzitane.avogadro.molecule.BondType.valueOf(type.toUpperCase(java.util.Locale.ROOT)));
            return this;
        }

        /**
         * Removes the specified bond.
         *
         *
         * @param from first current atom index
         * @param to second current atom index
         * @return this edit session
         */
        @ZenMethod
        public Edit removeBond(int from, int to) {
            value.removeBond(from, to);
            return this;
        }

        /**
         * Appends another immutable fragment.
         *
         *
         * @param other fragment to append
         * @return this edit session
         */
        @ZenMethod
        public Edit append(Geometry other) {
            value.append(other.value);
            return this;
        }
    }

    /**
     * Immutable edit result with original-to-final atom index mapping.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.EditedGeometry")
    public static final class Edited {
        /**
         * Shared validated result.
         */
        private final StructureEditResult value;
        /**
         * Retains the immutable result.
         *
         *
         * @param value shared edit result
         */
        private Edited(StructureEditResult value) {
            this.value = value;
        }

        /**
         * Returns edited geometry, preserving metadata.
         *
         *
         * @return edited geometry, preserving metadata
         */
        @ZenGetter("geometry")
        public Geometry geometry() {
            return new Geometry(value.fragment());
        }

        /**
         * Maps an original atom to its final position.
         *
         *
         * @param originalIndex original zero-based index
         * @return new index, or -1 if removed
         */
        @ZenMethod
        public int remap(int originalIndex) {
            return value.remap(originalIndex);
        }
    }
}
