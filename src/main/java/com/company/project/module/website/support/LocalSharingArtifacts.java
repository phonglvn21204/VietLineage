package com.company.project.module.website.support;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryFlag;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** Flat owned artifacts only. Never accepts an existing directory or recursively deletes a tree. */
public final class LocalSharingArtifacts {
    private final Path root;
    private final Object rootKey;
    private final byte[] marker;
    private final Map<Path, Object> files = new LinkedHashMap<>();
    private final Instant deadline;

    private LocalSharingArtifacts(Path root, Instant startedAt) throws IOException {
        this.root = root.toRealPath();
        deadline = startedAt.plusSeconds(7 * 86400);
        var acl = Files.getFileAttributeView(root, AclFileAttributeView.class);
        if (acl != null) {
            acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(acl.getOwner())
                    .setPermissions(EnumSet.allOf(AclEntryPermission.class))
                    .setFlags(AclEntryFlag.FILE_INHERIT, AclEntryFlag.DIRECTORY_INHERIT).build()));
        }
        rootKey = key(root);
        marker = (UUID.randomUUID() + "\n" + deadline).getBytes(StandardCharsets.US_ASCII);
        Path identity = root.resolve(".ownership");
        Files.write(identity, marker, StandardOpenOption.CREATE_NEW);
        files.put(identity, key(identity));
    }

    public static LocalSharingArtifacts create(Instant startedAt) throws IOException {
        if (startedAt == null || startedAt.isAfter(Instant.now()) || !Instant.now().isBefore(startedAt.plusSeconds(604800))) {
            throw new IOException("Local artifact start required");
        }
        Path parent = Path.of(System.getenv("TEMP")).toRealPath();
        return new LocalSharingArtifacts(Files.createTempDirectory(parent, "vietlineage-sharing-local-"), startedAt);
    }

    public Path root() {
        return root;
    }

    public Instant deadline() {
        return deadline;
    }

    public synchronized Path write(String name, byte[] content) throws IOException {
        if (name == null || !name.matches("[a-z][a-z0-9-]{0,63}\\.[a-z0-9]{1,12}") || content == null || files.size() >= 32) {
            throw new IOException("Invalid local artifact");
        }
        verifyRoot();
        if (!Instant.now().isBefore(deadline)) {
            throw new IOException("Local artifact deadline passed");
        }
        Path path = root.resolve(name);
        Files.write(path, content, StandardOpenOption.CREATE_NEW);
        files.put(path, key(path));
        return path;
    }

    public synchronized void dispose(BooleanSupplier allHelpersStopped) throws IOException {
        if (allHelpersStopped == null || !allHelpersStopped.getAsBoolean()) {
            throw new IOException("Local helpers must be stopped");
        }
        verifyRoot();
        try (var contents = Files.list(root)) {
            var entries = contents.toList();
            if (entries.size() != files.size() || !files.keySet().containsAll(entries)) {
                throw new IOException("Unregistered local artifact");
            }
        }
        for (Path path : files.keySet()) {
            verifyFile(path);
        }
        // Check the entire inventory before changing anything; ownership marker is removed last.
        var ordered = new ArrayList<>(files.keySet());
        ordered.remove(root.resolve(".ownership"));
        ordered.add(root.resolve(".ownership"));
        for (Path path : ordered) {
            if (!allHelpersStopped.getAsBoolean()) {
                throw new IOException("Local helper state changed");
            }
            verifyFile(path);
            Files.delete(path);
        }
        if (!rootKey.equals(key(root))) {
            throw new IOException("Local root identity changed");
        }
        Files.delete(root);
        if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Local artifacts remain");
        }
    }

    private void verifyRoot() throws IOException {
        verifyFile(root.resolve(".ownership"));
        if (!root.toRealPath().equals(root) || !rootKey.equals(key(root))
                || Files.size(root.resolve(".ownership")) != marker.length
                || !Arrays.equals(marker, Files.readAllBytes(root.resolve(".ownership")))) {
            throw new IOException("Local artifact ownership mismatch");
        }
    }

    private void verifyFile(Path path) throws IOException {
        if (!path.getParent().equals(root) || !path.toRealPath().equals(path)
                || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !files.get(path).equals(key(path))) {
            throw new IOException("Local artifact scope mismatch");
        }
    }

    private static Object key(Path path) throws IOException {
        Object value = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).fileKey();
        if (value != null) {
            return value;
        }
        String systemRoot = System.getenv("SystemRoot");
        if (systemRoot == null) {
            throw new IOException("Local file identity unavailable");
        }
        // JDK17 Windows BasicFileAttributes has no fileKey. Query the native ID read-only, without a shell.
        Path tool = Path.of(systemRoot, "System32", "fsutil.exe");
        Process process = new ProcessBuilder(tool.toString(), "file", "queryfileid", path.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw new IOException("Local file identity unavailable");
            }
            byte[] bytes = process.getInputStream().readNBytes(4097);
            var match = Pattern.compile("0x[0-9a-fA-F]{16,32}").matcher(new String(bytes, StandardCharsets.UTF_8));
            if (bytes.length > 4096 || !match.find()) {
                throw new IOException("Local file identity unavailable");
            }
            return match.group().toLowerCase(Locale.ROOT);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IOException("Local file identity interrupted");
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                try {
                    if (!process.waitFor(5, TimeUnit.SECONDS)) {
                        throw new IOException("Local identity helper did not stop");
                    }
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Local identity helper stop interrupted");
                }
            }
        }
    }
}
