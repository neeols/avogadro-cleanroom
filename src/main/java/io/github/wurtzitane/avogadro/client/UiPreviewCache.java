package io.github.wurtzitane.avogadro.client;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

import io.github.wurtzitane.avogadro.Config;

/**
 * Shared, bounded retention of completed CPU preparation. Entries contain immutable model data, never a viewer, camera,
 * live world, or OpenGL handle. Replacing a definition changes its key instead of reusing obsolete data. File access
 * belongs to preparation workers; looking up an already prepared result never touches disk.
 */
final class UiPreviewCache {

    /** Each caller owns a namespace so unrelated result types cannot share an entry accidentally. */
    record Key(String kind, Object source, Object options) {
    }

    private record Entry(Object value, long bytes) {
    }

    private static final LinkedHashMap<Key, Entry> READY = new LinkedHashMap<>(32, .75f, true);
    /** In-flight work is shared per generation; clearing never publishes its late result. */
    private static final java.util.Map<Key, java.util.concurrent.CompletableFuture<Object>> PENDING = new java.util.HashMap<>();
    private static long bytes, generation;
    private static UiGeometryDiskCache disk;

    private UiPreviewCache() {}

    /** Configures disposable geometry storage once, after the client configuration has loaded. */
    static void initialize(Path directory) {
        disk = new UiGeometryDiskCache(directory);
        if (Config.UI_CACHE_CLEAR_GAME_OPEN.get()) {
            disk.clear();
        } else {
            disk.applyLimits();
        }
        Runtime.getRuntime().addShutdownHook(
                new Thread(() -> disk.close(Config.UI_CACHE_CLEAR_GAME_CLOSE.get()), "Avogadro UI cache shutdown"));
    }

    /** Returns an already completed result immediately. A miss never starts work or reads a file. */
    @SuppressWarnings("unchecked")
    static synchronized <T> T find(Key key) {
        if (!Config.UI_CACHE_ENABLED.get()) {
            return null;
        }
        trim();
        Entry entry = READY.get(key);
        return entry == null ? null : (T) entry.value;
    }

    /**
     * Computes misses on the calling worker and retains only successful, uncancelled results. A lifecycle clear
     * invalidates work already running, preventing a late result from refilling the emptied cache.
     */
    static <T> T get(Key key, Supplier<T> build, ToLongFunction<T> weight) {
        GeometryPreparation.checkCancelled();
        long requestedGeneration;
        java.util.concurrent.CompletableFuture<Object> pending;
        boolean owner;
        synchronized (UiPreviewCache.class) {
            T cached = find(key);
            if (cached != null)
                return cached;
            requestedGeneration = generation;
            pending = PENDING.get(key);
            owner = pending == null;
            if (owner) {
                pending = new java.util.concurrent.CompletableFuture<>();
                PENDING.put(key, pending);
            }
        }
        if (!owner) {
            try {
                @SuppressWarnings("unchecked")
                T shared = (T) pending.get();
                return shared;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new java.util.concurrent.CancellationException("Preview wait cancelled");
            } catch (java.util.concurrent.CancellationException cancelled) {
                GeometryPreparation.checkCancelled();
                synchronized (UiPreviewCache.class) {
                    if (generation != requestedGeneration)
                        throw cancelled;
                }
                return get(key, build, weight);
            } catch (java.util.concurrent.ExecutionException failed) {
                if (failed.getCause() instanceof RuntimeException runtime)
                    throw runtime;
                if (failed.getCause() instanceof Error error)
                    throw error;
                throw new IllegalStateException(failed.getCause());
            }
        }
        try {
            GeometryPreparation.checkCancelled();
            T result = build.get();
            GeometryPreparation.checkCancelled();
            long size = Math.max(1, weight.applyAsLong(result));
            synchronized (UiPreviewCache.class) {
                if (Config.UI_CACHE_ENABLED.get() && generation == requestedGeneration && size <= memoryLimit()) {
                    READY.put(key, new Entry(result, size));
                    bytes += size;
                    trim();
                }
                PENDING.remove(key, pending);
            }
            pending.complete(result);
            return result;
        } catch (RuntimeException | Error failure) {
            synchronized (UiPreviewCache.class) {
                PENDING.remove(key, pending);
            }
            pending.completeExceptionally(failure);
            throw failure;
        }
    }

    /** Worker-side disk lookup, kept separate from the render thread's memory-only fast path. */
    static UiGeometryDiskCache disk() {
        return disk;
    }

    /** Applies a smaller budget immediately; oldest completed results leave first. */
    static synchronized void trim() {
        var oldest = READY.values().iterator();
        while ((bytes > memoryLimit() || READY.size() > Config.UI_CACHE_ENTRIES.get()) && oldest.hasNext()) {
            bytes -= oldest.next().bytes;
            oldest.remove();
        }
    }

    /** Clears CPU retention and schedules file cleanup without waiting on disk in a drawing callback. */
    static void clear() {
        synchronized (UiPreviewCache.class) {
            generation++;
            PENDING.clear();
            READY.clear();
            bytes = 0;
        }
        if (disk != null) {
            disk.clear();
        }
    }

    /** Estimated retained CPU bytes; excludes a viewer's own working arrays and renderer-owned GPU buffers. */
    static synchronized long retainedBytes() {
        return bytes;
    }

    private static long memoryLimit() {
        return Config.UI_CACHE_MEMORY_MIB.get() * 1024L * 1024L;
    }
}
