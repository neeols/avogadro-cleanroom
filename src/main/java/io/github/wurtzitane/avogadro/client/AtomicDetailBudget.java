package io.github.wurtzitane.avogadro.client;

import io.github.wurtzitane.avogadro.api.AtomicConfiguration;

/** Preflights aggregate nuclear detail before any renderer buffer grows. */
final class AtomicDetailBudget {
    /** One million records occupy 32 MiB before bounded buffer growth. */
    static final long MAX_RECORDS = 1_000_000L;
    private AtomicDetailBudget() {}

    /** Counts one visible atom at its requested level without allocating particle records. */
    static long records(int detail, AtomicConfiguration configuration) {
        if (detail < 0) {
            return 0;
        }
        if (detail >= 2 && configuration != null) {
            return configuration.massNumber();
        }
        return 1;
    }

    /** Rejects an unaffordable request explicitly; the authored molecule stays intact. */
    static void require(long records) {
        if (records > MAX_RECORDS)
            throw new IllegalArgumentException(
                    "Atomic detail exceeds the per-view particle budget; focus an individual atom");
    }
}
