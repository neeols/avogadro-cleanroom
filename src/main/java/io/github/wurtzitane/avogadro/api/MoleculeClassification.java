package io.github.wurtzitane.avogadro.api;

import java.util.Locale;

import io.github.wurtzitane.avogadro.molecule.MoleculeDef;

/**
 * Presentation grouping for molecules.
 * <p>
 * Automatic grouping treats a single atom as an element sample. Multi-atom structures, including C60 and O2, appear
 * with molecules unless the author explicitly selects another category.
 */
public enum MoleculeClassification {

    /** Automatically determined classification based on structure or element composition. */
    AUTO,

    /** Element samples; authors may explicitly include multi-atom samples of one element. */
    ELEMENT,

    /** Molecular structures, including molecules made from just one element. */
    MOLECULE,

    /** Crystal lattice classification. */
    CRYSTAL,

    /** Polymer or polymer network classification. */
    POLYMER,

    /** Mixture classification. */
    MIXTURE;

    /** Metadata key used to store or retrieve molecule classification data. */
    public static final String METADATA_KEY = "classification";

    /**
     * Determines the classification of a given molecule definition based on its metadata, structure, and composition.
     *
     * @param definition the {@link MoleculeDef} to inspect
     * @return the resolved {@link MoleculeClassification}
     */
    public static MoleculeClassification of(MoleculeDef definition) {
        if (definition.inspection().metadata().containsKey(PolymerNetworkDefinition.METADATA_KEY)) {
            return POLYMER;
        }
        if (definition.inspection().metadata().containsKey(PolymerDefinition.METADATA_KEY)) {
            return POLYMER;
        }
        if (definition.inspection().metadata().containsKey(CrystalCell.METADATA_KEY)) {
            return CRYSTAL;
        }

        String authored = definition.inspection().metadata().get(METADATA_KEY);
        if (authored != null) {
            try {
                var value = valueOf(authored.toUpperCase(Locale.ROOT));
                if (value != AUTO) {
                    return value;
                }
            } catch (IllegalArgumentException ignored) {
            }
        }

        return definition.structure().atoms().size() == 1
                && !definition.structure().atoms().getFirst().element().symbol().equals("*") ? ELEMENT : MOLECULE;
    }
}
