package io.github.wurtzitane.avogadro.client;

import java.util.HashMap;
import java.util.Map;

import io.github.wurtzitane.avogadro.api.AtomicConfiguration;
import io.github.wurtzitane.avogadro.molecule.AtomElement;
import io.github.wurtzitane.avogadro.molecule.MoleculeDef;
import io.github.wurtzitane.avogadro.molecule.MoleculeStructure;

/**
 * Caches immutable inspection model data shared when molecule definitions are reopened.
 * <p>
 * Immutable inspection data shared when the same definition is reopened. No GPU handles.
 */
final class InspectionModelData {

    private final AtomicConfiguration[] configurations;
    private final MoleculeStructure bonds;
    private final MoleculeStructure cloudMask;

    /** Constructs inspection model data for the specified molecule definition. */
    private InspectionModelData(MoleculeDef definition) {
        var atoms = definition.structure().atoms();
        configurations = new AtomicConfiguration[atoms.size()];
        var links = MoleculeStructure.builder(definition.id() + "/inspection-bonds", "");
        var mask = MoleculeStructure.builder(definition.id() + "/inspection-cloud-mask", "");
        Map<AtomElement, AtomElement> points = new HashMap<>();
        for (int i = 0; i < atoms.size(); i++) {
            GeometryPreparation.checkCancelled();
            var atom = atoms.get(i);
            configurations[i] = definition.inspection().atom(definition.structure(), i);
            AtomElement point = points.computeIfAbsent(atom.element(),
                    element -> new AtomElement(element.symbol(), element.color(), 0));
            links.addAtom(point, atom.x(), atom.y(), atom.z());
            mask.addAtom(atom.element(), atom.x(), atom.y(), atom.z());
        }
        for (var bond : definition.structure().bonds()) {
            GeometryPreparation.checkCancelled();
            links.bond(bond.from(), bond.to(), bond.type());
        }
        bonds = links.build();
        cloudMask = mask.build();
        int missing = 0;
        for (int index = 0; index < configurations.length; index++) {
            if (configurations[index] == null && canInspect(definition.structure(), index)) {
                missing++;
            }
        }
        if (missing > 0) {
            io.github.wurtzitane.avogadro.Avogadro.LOGGER.warn(
                    "Atom examiner: {} has {} atoms without registered atomic configurations. Electron paths and electrons are unavailable for those atoms; supply element or per-atom nuclear/electron data.",
                    definition.id(), missing);
        }
    }

    /**
     * Returns or builds inspection model data for the given molecule definition.
     *
     * @param definition molecule definition
     * @return inspection model data
     */
    static InspectionModelData get(MoleculeDef definition) {
        InspectionModelData retained = MoleculeModelPreloader.inspection(definition);
        if (retained != null)
            return retained;
        return UiPreviewCache.get(key(definition), () -> new InspectionModelData(definition),
                value -> 512L + 192L * value.configurations.length + 64L * value.bonds.bonds().size());
    }

    /** Memory-only lookup lets an already prepared molecule reopen without entering the worker queue. */
    static InspectionModelData find(MoleculeDef definition) {
        InspectionModelData retained = MoleculeModelPreloader.inspection(definition);
        return retained == null ? UiPreviewCache.find(key(definition)) : retained;
    }

    private static UiPreviewCache.Key key(MoleculeDef definition) {
        return new UiPreviewCache.Key("inspection", definition, null);
    }

    /** Returns the atomic configuration at the specified atom index. */
    AtomicConfiguration configuration(int index) {
        return configurations[index];
    }

    /** Real atoms, including authored radicals, can be inspected; an R group has no nucleus. */
    static boolean canInspect(MoleculeStructure structure, int index) {
        return io.github.wurtzitane.avogadro.Config.AUTO_LOAD_ELEMENTS.get() && index >= 0
                && index < structure.atoms().size() && !structure.atoms().get(index).element().symbol().equals("*");
    }

    /** Returns the inspection bonds molecule structure. */
    MoleculeStructure bonds() {
        return bonds;
    }

    /** Returns the inspection cloud mask molecule structure. */
    MoleculeStructure cloudMask() {
        return cloudMask;
    }

}
