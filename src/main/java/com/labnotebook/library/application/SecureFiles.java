package com.labnotebook.library.application;

import com.labnotebook.library.domain.StorageException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Set;

/**
 * File helpers for exports and backups: owner-only permissions, write to a
 * temporary sibling then atomic rename, and SHA-256 checksums.
 */
public final class SecureFiles {
    private static final Set<PosixFilePermission> FILE_PERMS = PosixFilePermissions.fromString("rw-------");
    private static final Set<PosixFilePermission> DIR_PERMS = PosixFilePermissions.fromString("rwx------");
    private static final SecureRandom RANDOM = new SecureRandom();

    private SecureFiles() {
    }

    static boolean posix(Path p) {
        return p.getFileSystem().supportedFileAttributeViews().contains("posix");
    }

    /** Creates missing directories owner-only (0700). */
    public static void ensureDirectory(Path dir) {
        try {
            if (!Files.exists(dir)) {
                if (posix(dir)) {
                    Files.createDirectories(dir, PosixFilePermissions.asFileAttribute(DIR_PERMS));
                } else {
                    Files.createDirectories(dir);
                }
            } else if (!Files.isDirectory(dir)) {
                throw new StorageException(dir.getFileName() + " exists and is not a directory");
            }
        } catch (IOException e) {
            throw new StorageException("cannot create directory " + dir.getFileName(), e);
        }
    }

    /** A fresh, unpredictable temporary sibling path (not yet created). */
    public static Path tempSibling(Path target) {
        byte[] b = new byte[8];
        RANDOM.nextBytes(b);
        return target.resolveSibling("." + target.getFileName() + ".tmp-" + HexFormat.of().formatHex(b));
    }

    /** Creates an empty owner-only file; fails if it exists. */
    public static void createOwnerOnly(Path file) {
        try {
            FileAttribute<?>[] attrs = posix(file)
                    ? new FileAttribute<?>[] {PosixFilePermissions.asFileAttribute(FILE_PERMS)}
                    : new FileAttribute<?>[0];
            Files.createFile(file, attrs);
        } catch (IOException e) {
            throw new StorageException("cannot create file " + file.getFileName(), e);
        }
    }

    public static void restrictToOwner(Path file) {
        if (posix(file)) {
            try {
                Files.setPosixFilePermissions(file, FILE_PERMS);
            } catch (IOException e) {
                throw new StorageException("cannot set permissions on " + file.getFileName(), e);
            }
        }
    }

    /** Moves {@code temp} onto {@code target} atomically. */
    public static void atomicMove(Path temp, Path target, boolean replace) {
        try {
            if (replace) {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } else {
                // Files.move with ATOMIC_MOVE may replace silently on POSIX; link() never does.
                boolean linked;
                try {
                    Files.createLink(target, temp);
                    linked = true;
                } catch (FileAlreadyExistsException e) {
                    throw new StorageException("target already exists: " + target.getFileName());
                } catch (UnsupportedOperationException | IOException e) {
                    linked = false;
                }
                if (linked) {
                    Files.delete(temp);
                } else {
                    if (Files.exists(target)) {
                        throw new StorageException("target already exists: " + target.getFileName());
                    }
                    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE);
                }
            }
        } catch (AtomicMoveNotSupportedException e) {
            throw new StorageException("the file system does not support atomic rename", e);
        } catch (IOException e) {
            throw new StorageException("cannot move file into place: " + target.getFileName(), e);
        }
    }

    /** Writes text to {@code target} via an owner-only temp file and atomic rename. */
    public static void writeAtomically(Path target, byte[] content, boolean replace) {
        Path temp = tempSibling(target);
        createOwnerOnly(temp);
        try {
            try (FileChannel ch = FileChannel.open(temp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ch.write(java.nio.ByteBuffer.wrap(content));
                ch.force(true);
            }
            atomicMove(temp, target, replace);
        } catch (IOException e) {
            deleteQuietly(temp);
            throw new StorageException("cannot write " + target.getFileName(), e);
        } catch (RuntimeException e) {
            deleteQuietly(temp);
            throw e;
        }
    }

    public static void writeTextAtomically(Path target, String content, boolean replace) {
        writeAtomically(target, content.getBytes(StandardCharsets.UTF_8), replace);
    }

    /** Copies {@code source} into an already created owner-only {@code target}, fsyncing the result. */
    public static void copyInto(Path source, Path target) {
        try (InputStream in = Files.newInputStream(source);
             OutputStream out = Files.newOutputStream(target, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            in.transferTo(out);
        } catch (IOException e) {
            throw new StorageException("cannot copy " + source.getFileName(), e);
        }
        try (FileChannel ch = FileChannel.open(target, StandardOpenOption.WRITE)) {
            ch.force(true);
        } catch (IOException e) {
            throw new StorageException("cannot flush " + target.getFileName(), e);
        }
    }

    public static String sha256(Path file) {
        try (InputStream in = new DigestInputStream(Files.newInputStream(file), MessageDigest.getInstance("SHA-256"))) {
            in.transferTo(OutputStream.nullOutputStream());
            return HexFormat.of().formatHex(((DigestInputStream) in).getMessageDigest().digest());
        } catch (IOException e) {
            throw new StorageException("cannot read " + file.getFileName(), e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // best effort cleanup of a temporary file; the original error is reported by the caller
        }
    }

    /** True if both paths point at the same file or the same future file. */
    static boolean sameFile(Path a, Path b) {
        Path na = a.toAbsolutePath().normalize();
        Path nb = b.toAbsolutePath().normalize();
        if (na.equals(nb)) {
            return true;
        }
        try {
            return Files.exists(na) && Files.exists(nb) && Files.isSameFile(na, nb);
        } catch (IOException e) {
            return false;
        }
    }
}
