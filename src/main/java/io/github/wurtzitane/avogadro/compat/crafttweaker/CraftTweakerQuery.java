package io.github.wurtzitane.avogadro.compat.crafttweaker;

import io.github.wurtzitane.avogadro.api.*;

import crafttweaker.annotations.ZenRegister;
import stanhebben.zenscript.annotations.*;

/**
 * Lets ZenScript read a fixed view of molecule definitions from an explicitly chosen source.
 *
 * <p>
 * Select startup, server, or client-display data before querying it. Later reloads do not change the saved view. Use
 * server data for decisions affecting the game; the client view may contain a player's visual overrides.
 */
@ZenRegister
@ZenClass("mods.avogadro.Query")
public final class CraftTweakerQuery {
    /**
     * Retained immutable query view.
     */
    private final MoleculeSnapshot snapshot;
    /**
     * Retains the explicitly sourced immutable query snapshot.
     *
     * @param snapshot retained immutable query view
     */
    CraftTweakerQuery(MoleculeSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    /**
     * Reads revision associated with this snapshot.
     *
     * @return retained view revision
     */
    @ZenGetter
    public long revision() {
        return snapshot.revision();
    }

    /**
     * Reports whether this view represents common registrations, server authority or client presentation.
     *
     * @return REGISTERED, SERVER or CLIENT_PRESENTATION
     */
    @ZenGetter
    public String boundary() {
        return snapshot.boundary().name();
    }

    /**
     * Lists molecule IDs captured by this revision.
     *
     * @return sorted detached IDs
     */
    @ZenMethod
    public String[] ids() {
        return snapshot.ids().toArray(String[]::new);
    }

    /**
     * Looks up a molecule in this retained snapshot; check the result’s present flag.
     *
     * @param id molecule ID
     * @return immutable result; check present before reading its properties
     */
    @ZenMethod
    public Molecule get(String id) {
        var value = snapshot.get(id);
        return new Molecule(value);
    }

    /**
     * Matches a full item stack against the retained snapshot.
     *
     * @param item complete CT item stack
     * @return NBT-aware result with a present flag
     */
    @ZenMethod
    public Molecule findItem(crafttweaker.api.item.IItemStack item) {
        var value = snapshot.find((net.minecraft.item.ItemStack) item.getInternal());
        return new Molecule(value);
    }

    /**
     * Matches a full fluid stack against the retained snapshot.
     *
     * @param fluid complete CT liquid stack
     * @return NBT-aware result with a present flag
     */
    @ZenMethod
    public Molecule findFluid(crafttweaker.api.liquid.ILiquidStack fluid) {
        var value = snapshot.find((net.minecraftforge.fluids.FluidStack) fluid.getInternal());
        return new Molecule(value);
    }

    /**
     * Immutable molecule geometry, associations and inspection.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.MoleculeView")
    public static final class Molecule {
        /**
         * Tests an absent result without ZenScript native-class null comparisons.
         *
         * @return whether this snapshot contains a matching molecule
         */
        @ZenGetter
        public boolean present() {
            return value != null;
        }

        /**
         * Rejects property access on an absent result with a useful script error.
         *
         * @return retained immutable molecule
         */
        private MoleculeSnapshot.Molecule require() {
            if (value == null)
                throw new IllegalStateException("No molecule matched this query; check present first");
            return value;
        }

        /**
         * Value of the declared type.
         */
        private final MoleculeSnapshot.Molecule value;
        /**
         * Retains detached molecule query data.
         *
         * @param value value of the declared type
         */
        private Molecule(MoleculeSnapshot.Molecule value) {
            this.value = value;
        }

        /**
         * Reads stable identifier.
         *
         * @return detached id data
         */
        @ZenGetter
        public String id() {
            return require().id();
        }

        /**
         * Reads stable declaration name.
         *
         * @return detached name data
         */
        @ZenGetter
        public String name() {
            return require().name();
        }

        /**
         * Reads finite-model formula.
         *
         * @return detached formula data
         */
        @ZenGetter
        public String formula() {
            return require().formula();
        }

        /**
         * Reads detached atom geometry and inspection.
         *
         * @return detached atoms data
         */
        @ZenGetter
        public int atoms() {
            return require().atoms().size();
        }

        /**
         * Reads authored bond endpoints and types.
         *
         * @return detached bonds data
         */
        @ZenGetter
        public int bonds() {
            return require().bonds().size();
        }

        /**
         * Returns the authored item selectors, including their metadata and NBT requirements.
         *
         * @return detached items data
         */
        @ZenGetter
        public String[] items() {
            return require().items().toArray(String[]::new);
        }

        /**
         * Returns the authored fluid selectors and their NBT requirements.
         *
         * @return detached fluids data
         */
        @ZenGetter
        public String[] fluids() {
            return require().fluids().toArray(String[]::new);
        }

        /**
         * Reads item tag references.
         *
         * @return detached itemTags data
         */
        @ZenGetter
        public String[] itemTags() {
            return require().itemTags().toArray(String[]::new);
        }

        /**
         * Reads fluid tag references.
         *
         * @return detached fluidTags data
         */
        @ZenGetter
        public String[] fluidTags() {
            return require().fluidTags().toArray(String[]::new);
        }

        /**
         * Returns the authored component descriptions retained by molecule inspection.
         *
         * @return detached components data
         */
        @ZenGetter
        public String[] components() {
            return require().inspection().components().stream().map(Object::toString).toArray(String[]::new);
        }

        /**
         * Reads metadata keys.
         *
         * @return detached metadataKeys data
         */
        @ZenGetter
        public String[] metadataKeys() {
            return require().inspection().metadata().keySet().toArray(String[]::new);
        }

        /**
         * Returns one atom’s detached geometry and inspection data.
         *
         * @param index atom index
         * @return typed atom snapshot
         */
        @ZenMethod
        public Atom atom(int index) {
            return new Atom(require().atoms().get(index));
        }

        /**
         * Returns one bond’s detached endpoints and type.
         *
         * @param index bond index
         * @return typed bond snapshot
         */
        @ZenMethod
        public Bond bond(int index) {
            return new Bond(require().bonds().get(index));
        }

        /**
         * Looks up molecule-level inspection metadata without exposing its backing map.
         *
         * @param key inspection key
         * @return text value, or empty text
         */
        @ZenMethod
        public String metadata(String key) {
            return require().inspection().metadata().getOrDefault(key, "");
        }

        /**
         * Reads element symbol.
         *
         * @param symbol element override key
         * @return atomic-configuration view with a present flag
         */
        @ZenMethod
        public Configuration element(String symbol) {
            var result = require().inspection().elements().get(symbol);
            return new Configuration(result);
        }
    }

    /**
     * Immutable atom with primitive coordinates and effective inspection configuration.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.AtomView")
    public static final class Atom {
        /**
         * Value of the declared type.
         */
        private final MoleculeSnapshot.Atom value;
        /**
         * Retains detached atom geometry and inspection.
         *
         * @param value value of the declared type
         */
        private Atom(MoleculeSnapshot.Atom value) {
            this.value = value;
        }

        /**
         * Reads element symbol.
         *
         * @return immutable element value
         */
        @ZenGetter
        public String element() {
            return value.element();
        }

        /**
         * Sets the RGB callback without changing opacity.
         *
         * @return immutable color value
         */
        @ZenGetter
        public int color() {
            return value.color();
        }

        /**
         * Reads rendering radius in angstroms.
         *
         * @return immutable radius value
         */
        @ZenGetter
        public float radius() {
            return value.radius();
        }

        /**
         * Returns the atom’s X coordinate in angstroms.
         *
         * @return immutable x value
         */
        @ZenGetter
        public float x() {
            return value.x();
        }

        /**
         * Returns the atom’s Y coordinate in angstroms.
         *
         * @return immutable y value
         */
        @ZenGetter
        public float y() {
            return value.y();
        }

        /**
         * Reads depth coordinate in angstroms.
         *
         * @return immutable z value
         */
        @ZenGetter
        public float z() {
            return value.z();
        }

        /**
         * Sets the visible label or hint.
         *
         * @return immutable label value
         */
        @ZenGetter
        public String label() {
            return value.label() == null ? "" : value.label();
        }

        /**
         * Reads unpaired electron annotation.
         *
         * @return immutable radicals value
         */
        @ZenGetter
        public int radicals() {
            return value.radicals();
        }

        /**
         * Reads effective atomic-configuration view with a present flag.
         *
         * @return immutable configuration value
         */
        @ZenGetter
        public Configuration configuration() {
            return new Configuration(value.configuration());
        }
    }

    /**
     * Immutable bond endpoints and authored bond type.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.BondView")
    public static final class Bond {
        /**
         * Value of the declared type.
         */
        private final MoleculeSnapshot.Bond value;
        /**
         * Retains explicit bond endpoints and type.
         *
         * @param value value of the declared type
         */
        private Bond(MoleculeSnapshot.Bond value) {
            this.value = value;
        }

        /**
         * Returns the zero-based source atom index.
         *
         * @return immutable from value
         */
        @ZenGetter
        public int from() {
            return value.from();
        }

        /**
         * Returns the zero-based target atom index.
         *
         * @return immutable to value
         */
        @ZenGetter
        public int to() {
            return value.to();
        }

        /**
         * Returns the bond type recorded in this immutable snapshot.
         *
         * @return immutable type value
         */
        @ZenGetter
        public String type() {
            return value.type();
        }
    }

    /**
     * Nucleus, charge and shell populations after inspection precedence has been resolved.
     */
    @ZenRegister
    @ZenClass("mods.avogadro.AtomicView")
    public static final class Configuration {
        /**
         * Tests whether inspection supplied an explicit configuration.
         *
         * @return whether nucleus and shell metadata is available
         */
        @ZenGetter
        public boolean present() {
            return value != null;
        }

        /**
         * Rejects missing optional data before exposing individual fields.
         *
         * @return immutable configuration
         */
        private AtomicConfiguration require() {
            if (value == null)
                throw new IllegalStateException("No atomic configuration; check present first");
            return value;
        }

        /**
         * Value of the declared type.
         */
        private final AtomicConfiguration value;
        /**
         * Retains the atom’s immutable nucleus, charge and shell data.
         *
         * @param value value of the declared type
         */
        private Configuration(AtomicConfiguration value) {
            this.value = value;
        }

        /**
         * Reads protons.
         *
         * @return immutable protons value
         */
        @ZenGetter
        public int protons() {
            return require().atomicNumber();
        }

        /**
         * Reads neutrons.
         *
         * @return immutable neutrons value
         */
        @ZenGetter
        public int neutrons() {
            return require().neutrons();
        }

        /**
         * Reads charge.
         *
         * @return immutable charge value
         */
        @ZenGetter
        public int charge() {
            return require().charge();
        }

        /**
         * Reads electrons.
         *
         * @return immutable electrons value
         */
        @ZenGetter
        public int electrons() {
            return require().electrons();
        }

        /**
         * Reads mass number.
         *
         * @return immutable massNumber value
         */
        @ZenGetter
        public int massNumber() {
            return require().massNumber();
        }

        /**
         * Reads shells.
         *
         * @return immutable shells value
         */
        @ZenGetter
        public int[] shells() {
            return require().electronShells().stream().mapToInt(Integer::intValue).toArray();
        }
    }
}
