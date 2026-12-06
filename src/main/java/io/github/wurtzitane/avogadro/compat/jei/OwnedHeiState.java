package io.github.wurtzitane.avogadro.compat.jei;

/** Internal optional-integration operations for removing obsolete Avogadro-owned data. */
public interface OwnedHeiState {
    /** Detaches an obsolete molecule wrapper from every HEI index. @param entry owned wrapper */
    default void removeMolecule(MoleculeCategory.Entry entry) {
        throw new UnsupportedOperationException();
    }

    /**
     * Purges outdated molecule search elements before their replacement is indexed.
     *
     * @param ids saved molecule identifiers being removed or renamed
     */
    default void purgeMolecules(java.util.Set<net.minecraft.util.ResourceLocation> ids) {
        throw new UnsupportedOperationException();
    }
}
