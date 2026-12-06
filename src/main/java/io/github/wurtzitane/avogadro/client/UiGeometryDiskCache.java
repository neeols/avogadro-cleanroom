package io.github.wurtzitane.avogadro.client;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.security.DigestInputStream;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

import io.github.wurtzitane.avogadro.Avogadro;
import io.github.wurtzitane.avogadro.Config;
import io.github.wurtzitane.avogadro.molecule.MoleculeStructure;

import org.lwjgl.BufferUtils;

/**
 * Disposable model-space vertex/instance data. Only workers read or write files, and clearing never blocks the client
 * thread. Content hashes include every geometric input and the actual palette colors, so server changes, styles, and
 * restarts cannot reuse an unrelated model. GPU handles and camera state are never serialized.
 */
final class UiGeometryDiskCache {

    private static final int MAGIC = 0x41564743;
    /** Bump when atom meshes, bond meshes, instance layouts, or their construction rules change. */
    private static final int FORMAT = 1;
    private static final int MAX_PAYLOAD = 128 * 1024 * 1024;
    private static final String FILE_PATTERN = "[0-9a-f]{64}\\.geometry";

    private final Path directory;
    private final ReentrantLock files = new ReentrantLock();
    private final AtomicLong generation = new AtomicLong();
    private volatile long cleared;
    private volatile boolean reported;
    private final ExecutorService cleanup = Executors.newSingleThreadExecutor(action -> {
        Thread thread = new Thread(action, "Avogadro UI cache cleanup");
        thread.setDaemon(true);
        return thread;
    });

    UiGeometryDiskCache(Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
    }

    /** Stable across restarts; palette revision counters deliberately do not enter this fingerprint. */
    static String key(MoleculeStructure molecule, boolean cubic, ElementPalette.Snapshot palette, boolean instanced,
            MoleculeStyle style) {
        MessageDigest digest = digest();
        try (var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), digest))) {
            out.writeInt(FORMAT);
            out.writeUTF(ByteOrder.nativeOrder().toString());
            out.writeBoolean(instanced);
            out.writeBoolean(!instanced && cubic);
            out.writeFloat(style.atoms());
            out.writeFloat(style.bonds());
            out.writeInt(style.detail());
            out.writeInt(molecule.atoms().size());
            for (var atom : molecule.atoms()) {
                GeometryPreparation.checkCancelled();
                out.writeUTF(atom.element().symbol());
                out.writeFloat(atom.element().radius());
                out.writeInt(palette.color(atom.element().symbol(), atom.element().color()));
                out.writeFloat(atom.x());
                out.writeFloat(atom.y());
                out.writeFloat(atom.z());
            }
            out.writeInt(molecule.bonds().size());
            for (var bond : molecule.bonds()) {
                out.writeInt(bond.from());
                out.writeInt(bond.to());
                out.writeUTF(bond.type().name());
            }
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    /** Reads validated buffers on a preparation worker. Every failure is a cache miss, never a load failure. */
    PreparedMoleculeGeometry.Data read(String key, boolean instanced) {
        if (!enabled() || cleared != generation.get()) {
            return null;
        }
        long requested = generation.get();
        files.lock();
        try {
            if (requested != generation.get() || cleared != requested) {
                return null;
            }
            Path path = path(key);
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                return null;
            }
            long size = Files.size(path);
            if (size < 64 || size > MAX_PAYLOAD + 256L) {
                Files.deleteIfExists(path);
                return null;
            }
            MessageDigest checksum = digest();
            try (var stream = new DigestInputStream(new BufferedInputStream(Files.newInputStream(path)), checksum);
                    var in = new DataInputStream(stream)) {
                if (in.readInt() != MAGIC || in.readInt() != FORMAT || !in.readUTF().equals(key)
                        || in.readBoolean() != instanced) {
                    throw new IOException("Obsolete UI geometry cache header");
                }
                int atoms = in.readInt(), bonds = in.readInt();
                int atomBytes = in.readInt(), bondBytes = in.readInt();
                validate(atoms, bonds, atomBytes, bondBytes, instanced);
                ByteBuffer a = readBuffer(in, atomBytes), b = readBuffer(in, bondBytes);
                stream.on(false);
                if (!MessageDigest.isEqual(checksum.digest(), in.readNBytes(32)) || in.read() != -1) {
                    throw new IOException("Damaged UI geometry cache payload");
                }
                if (requested != generation.get()) {
                    return null;
                }
                Files.setLastModifiedTime(path, FileTime.fromMillis(System.currentTimeMillis()));
                return new PreparedMoleculeGeometry.Data(a, b, atoms, bonds, instanced);
            } catch (IOException | IllegalArgumentException damaged) {
                Files.deleteIfExists(path);
                return null;
            }
        } catch (IOException unavailable) {
            report(unavailable);
            return null;
        } finally {
            files.unlock();
        }
    }

    /**
     * Writes on the preparation worker. The generation belongs to the entire lookup/build/write operation, so a world
     * clear cannot be undone by a model that finished preparing afterward.
     */
    void write(String key, PreparedMoleculeGeometry.Data data, long requested) {
        if (!enabled() || requested != generation.get() || data.bytes() > MAX_PAYLOAD
                || data.bytes() > Config.UI_CACHE_DISK_MIB.get() * 1024L * 1024L) {
            return;
        }
        files.lock();
        Path temporary = null;
        try {
            if (requested != generation.get() || cleared != requested) {
                return;
            }
            Files.createDirectories(directory);
            temporary = Files.createTempFile(directory, "write-", ".tmp");
            MessageDigest checksum = digest();
            try (var stream = new DigestOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary)),
                    checksum); var out = new DataOutputStream(stream)) {
                out.writeInt(MAGIC);
                out.writeInt(FORMAT);
                out.writeUTF(key);
                out.writeBoolean(data.instanced());
                out.writeInt(data.atomCount());
                out.writeInt(data.bondCount());
                out.writeInt(data.atoms().remaining());
                out.writeInt(data.bonds().remaining());
                writeBuffer(out, data.atoms());
                writeBuffer(out, data.bonds());
                out.flush();
                stream.on(false);
                out.write(checksum.digest());
            }
            GeometryPreparation.checkCancelled();
            if (requested != generation.get()) {
                return;
            }
            try {
                Files.move(temporary, path(key), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, path(key), StandardCopyOption.REPLACE_EXISTING);
            }
            prune();
        } catch (IOException unavailable) {
            report(unavailable);
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // An incomplete temporary file is never considered a readable cache entry.
                }
            }
            files.unlock();
        }
    }

    long generation() {
        return generation.get();
    }

    /** Invalidates lookups immediately, then deletes only this cache's own files on a background thread. */
    void clear() {
        long requested = generation.incrementAndGet();
        cleanup.execute(() -> {
            files.lock();
            boolean success = false;
            try {
                for (Path file : entries()) {
                    Files.deleteIfExists(file);
                }
                success = true;
            } catch (IOException unavailable) {
                report(unavailable);
            } finally {
                // A failed clear must not turn leftover files back into valid cache hits.
                cleared = success ? requested : Long.MIN_VALUE;
                files.unlock();
            }
        });
    }

    /** Changes to size/entry settings also prune dormant disk entries without waiting for a new model. */
    void applyLimits() {
        cleanup.execute(() -> {
            files.lock();
            try {
                prune();
            } catch (IOException unavailable) {
                report(unavailable);
            } finally {
                files.unlock();
            }
        });
    }

    /** Runs from the shutdown hook; no OpenGL or Minecraft calls are allowed here. */
    void close(boolean clearOnExit) {
        if (clearOnExit) {
            clear();
        }
        cleanup.shutdown();
        try {
            cleanup.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean enabled() {
        return Config.UI_CACHE_ENABLED.get() && Config.UI_CACHE_PERSIST.get();
    }

    private Path path(String key) {
        if (!key.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid UI geometry cache key");
        }
        return directory.resolve(key + ".geometry");
    }

    private Path[] entries() throws IOException {
        if (!Files.isDirectory(directory)) {
            return new Path[0];
        }
        try (var listing = Files.list(directory)) {
            return listing.filter(file -> file.getFileName().toString().matches(FILE_PATTERN))
                    .filter(file -> Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)).toArray(Path[]::new);
        }
    }

    private void prune() throws IOException {
        Path[] entries = entries();
        Arrays.sort(entries, Comparator.comparingLong(file -> {
            try {
                return Files.getLastModifiedTime(file).toMillis();
            } catch (IOException missing) {
                return 0;
            }
        }));
        long total = 0;
        for (Path file : entries) {
            total += Files.size(file);
        }
        int retained = entries.length;
        for (Path file : entries) {
            if (retained <= Config.UI_CACHE_ENTRIES.get() && total <= Config.UI_CACHE_DISK_MIB.get() * 1024L * 1024L) {
                break;
            }
            total -= Files.size(file);
            Files.deleteIfExists(file);
            retained--;
        }
    }

    private static void validate(int atoms, int bonds, int atomBytes, int bondBytes, boolean instanced)
            throws IOException {
        int atomStride = instanced ? MoleculeInstances.ATOM_STRIDE * Float.BYTES : 16;
        int bondStride = MoleculeInstances.BOND_STRIDE * Float.BYTES;
        if (atoms < 0 || bonds < 0 || atomBytes < 0 || bondBytes < 0 || atomBytes + (long) bondBytes > MAX_PAYLOAD
                || atomBytes != atoms * (long) atomStride || bondBytes != bonds * (long) bondStride
                || !instanced && (bonds != 0 || bondBytes != 0)) {
            throw new IOException("Invalid UI geometry cache sizes");
        }
    }

    private static ByteBuffer readBuffer(DataInputStream input, int size) throws IOException {
        ByteBuffer result = BufferUtils.createByteBuffer(size).order(ByteOrder.nativeOrder());
        byte[] chunk = new byte[Math.min(size, 64 * 1024)];
        while (result.hasRemaining()) {
            GeometryPreparation.checkCancelled();
            int count = Math.min(result.remaining(), chunk.length);
            input.readFully(chunk, 0, count);
            result.put(chunk, 0, count);
        }
        return result.flip();
    }

    private static void writeBuffer(DataOutputStream output, ByteBuffer buffer) throws IOException {
        byte[] chunk = new byte[Math.min(buffer.remaining(), 64 * 1024)];
        while (buffer.hasRemaining()) {
            GeometryPreparation.checkCancelled();
            int count = Math.min(buffer.remaining(), chunk.length);
            buffer.get(chunk, 0, count);
            output.write(chunk, 0, count);
        }
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private void report(IOException failure) {
        if (!reported) {
            reported = true;
            Avogadro.LOGGER.warn("UI geometry cache unavailable; preparing models normally: {}", failure.toString());
        }
    }
}
