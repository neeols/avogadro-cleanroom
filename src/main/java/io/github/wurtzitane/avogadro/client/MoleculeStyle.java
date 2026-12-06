package io.github.wurtzitane.avogadro.client;

/** Model-space appearance, deliberately independent of camera and elapsed time. */
record MoleculeStyle(float atoms, float bonds, int detail) {

    /** Default molecule style configuration with unmodified atom and bond scale factors. */
    static final MoleculeStyle DEFAULT = new MoleculeStyle(1, 1);

    /**
     * Retains the original mesh when preparing geometry without a viewport.
     *
     * @param atoms atom radius multiplier
     * @param bonds bond radius multiplier
     */
    MoleculeStyle(float atoms, float bonds) {
        this(atoms, bonds, 14);
    }

    /**
     * Returns the same radii at the requested detail.
     *
     * @param segments supported radial segment count
     * @return immutable style with the new mesh detail
     */
    MoleculeStyle withDetail(int segments) {
        return new MoleculeStyle(atoms, bonds, segments);
    }

    /**
     * Compact constructor validating that atom and bond scales are finite and positive numbers.
     *
     * @param atoms scale factor for atom radii
     * @param bonds scale factor for bond radii
     * @param detail radial segment count; 14 retains the original mesh
     */
    MoleculeStyle {
        MeshQuality.slot(detail);
        if (!Float.isFinite(atoms) || !Float.isFinite(bonds) || atoms <= 0 || bonds <= 0)
            throw new IllegalArgumentException("Atom and bond scales must be finite and positive");
    }
}
