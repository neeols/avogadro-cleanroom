package io.github.wurtzitane.avogadro.api;

import java.util.*;

import io.github.wurtzitane.avogadro.molecule.MoleculeDef;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

/**
 * Reads molecule data as it existed when you requested it, together with the source and revision number.
 *
 * <p>
 * Choose startup registrations, the active server's definitions, or the client's displayed models explicitly. The
 * client may include local resource-pack overrides, so use the server source for server decisions. A world load or
 * later reload does not change which source this object represents; request a new snapshot for newer data. Item/fluid
 * matching uses this retained view and preserves metadata, NBT and container matching rules.
 */
public final class MoleculeSnapshot {
    /**
     * Meaning of the retained immutable view, independent of the physical side of the JVM.
     */
    public enum Boundary {
        /**
         * Common startup registrations, excluding world and client overrides.
         */
        REGISTERED,
        /**
         * Authoritative definitions for the active server.
         */
        SERVER,
        /**
         * Client presentation after applying the active server and client override rules.
         */
        CLIENT_PRESENTATION
    }

    /**
     * Atom values copied from the selected model. Coordinates keep the model's units; the optional nuclear and electron
     * configuration uses the same default/override rules as the atom viewer.
     *
     * @param element element symbol
     * @param color element display RGB
     * @param radius element display radius in model units
     * @param x x coordinate in model units
     * @param y y coordinate in model units
     * @param z depth coordinate in model units
     * @param label authored label, or null when absent
     * @param radicals unpaired electron annotation
     * @param configuration effective atomic configuration, or null
     */
    public record Atom(String element, int color, float radius, float x, float y, float z, String label, int radicals,
            AtomicConfiguration configuration) {
    }

    /**
     * Explicit authored connectivity; endpoints are zero-based atom indices.
     *
     * @param from source atom or attachment
     * @param to target atom or attachment
     * @param type required scalar or bond type
     */
    public record Bond(int from, int to, String type) {
    }

    /**
     * Complete immutable molecule query result, separate from any mutable authoring builder.
     *
     * @param id stable identifier
     * @param name display name, or empty when none is authored
     * @param formula finite-model formula
     * @param atoms detached atom geometry and inspection
     * @param bonds authored bond endpoints and types
     * @param inspection immutable atom overrides and supporting metadata
     * @param items immutable item selectors
     * @param fluids immutable fluid selectors
     * @param itemTags item tag references
     * @param fluidTags fluid tag references
     */
    public record Molecule(String id, String name, String formula, List<Atom> atoms, List<Bond> bonds,
            MoleculeInspection inspection, List<String> items, List<String> fluids, List<String> itemTags,
            List<String> fluidTags) {
        /**
         * Defensively copies every collection before sharing the result.
         *
         * @param id stable identifier
         * @param name display name, or empty when none is authored
         * @param formula finite-model formula
         * @param atoms detached atom geometry and inspection
         * @param bonds authored bond endpoints and types
         * @param inspection immutable atom overrides and supporting metadata
         * @param items immutable item selectors
         * @param fluids immutable fluid selectors
         * @param itemTags item tag references
         * @param fluidTags fluid tag references
         */
        public Molecule {
            atoms = List.copyOf(atoms);
            bonds = List.copyOf(bonds);
            items = List.copyOf(items);
            fluids = List.copyOf(fluids);
            itemTags = List.copyOf(itemTags);
            fluidTags = List.copyOf(fluidTags);
        }
    }
    /**
     * Explicit common, server or client provenance.
     */
    private final Boundary boundary;
    /**
     * Immutable successful publication view.
     */
    private final MoleculeView view;
    /**
     * Retains an immutable view and its explicit source label.
     *
     * @param boundary explicit provenance
     * @param view retained immutable view
     */
    public MoleculeSnapshot(Boundary boundary, MoleculeView view) {
        this.boundary = Objects.requireNonNull(boundary);
        this.view = Objects.requireNonNull(view);
    }

    /**
     * Captures common startup registrations without selecting a client or world override.
     *
     * @return common startup registrations, excluding world and client overrides
     */
    public static MoleculeSnapshot registered() {
        return new MoleculeSnapshot(Boundary.REGISTERED, AvogadroApi.registeredView());
    }

    /**
     * Captures the active authoritative server view.
     *
     * @return authoritative server view, empty when no server is active
     */
    public static MoleculeSnapshot server() {
        return new MoleculeSnapshot(Boundary.SERVER, AvogadroApi.serverView());
    }

    /**
     * Reports the definition source represented by this exact snapshot.
     *
     * @return the explicit source boundary
     */
    public Boundary boundary() {
        return boundary;
    }

    /**
     * Reads revision associated with this snapshot.
     *
     * @return revision belonging to this exact retained view
     */
    public long revision() {
        return view.revision();
    }

    /**
     * Lists the sorted molecule IDs contained in this retained view.
     *
     * @return immutable sorted molecule IDs
     */
    public List<String> ids() {
        return view.sortedDefinitions().stream().map(definition -> definition.id().toString()).toList();
    }

    /**
     * Looks up one molecule in this snapshot without consulting a newer registry revision.
     *
     * @param id namespaced molecule ID
     * @return detached result, or null when absent
     */
    public Molecule get(String id) {
        return copy(view.get(id));
    }

    /**
     * Matches a complete stack against this snapshot, retaining metadata and NBT rules.
     *
     * @param stack full item stack including metadata/NBT
     * @return matching result, or null
     */
    public Molecule find(ItemStack stack) {
        return copy(view.find(stack));
    }

    /**
     * Matches a complete stack against this snapshot, retaining metadata and NBT rules.
     *
     * @param stack full fluid stack including NBT
     * @return matching result, or null
     */
    public Molecule find(FluidStack stack) {
        return copy(view.find(stack));
    }

    /**
     * Copies values without retaining mutable vector objects or evaluating client rendering.
     *
     * @param definition immutable molecule or network definition
     * @return detached molecule, or null for an absent definition
     */
    private static Molecule copy(MoleculeDef definition) {
        if (definition == null)
            return null;
        var structure = definition.structure();
        var atoms = new ArrayList<Atom>();
        for (int index = 0; index < structure.atoms().size(); index++) {
            var atom = structure.atoms().get(index);
            var position = atom.position();
            var annotation = atom.annotation();
            atoms.add(new Atom(atom.element().symbol(), atom.element().color(), atom.element().radius(), position.x,
                    position.y, position.z, annotation.label(), annotation.radicalElectrons(),
                    definition.inspection().atom(structure, index)));
        }
        var bonds = structure.bonds().stream().map(bond -> new Bond(bond.from(), bond.to(), bond.type().name()))
                .toList();
        return new Molecule(definition.id().toString(), definition.name() == null ? "" : definition.name(),
                definition.formula(), atoms, bonds, definition.inspection(), definition.items(), definition.fluids(),
                definition.itemTags(), definition.fluidTags());
    }
}
