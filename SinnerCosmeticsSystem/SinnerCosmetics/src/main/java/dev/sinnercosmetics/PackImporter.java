package dev.sinnercosmetics;

import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class PackImporter {
    private static final long MAX_UNCOMPRESSED_BYTES = 512L * 1024 * 1024;
    private static final int MAX_ENTRIES = 20_000;
    record ImportBatch(List<Path> staged, List<String> failures) {
    }

    private final SinnerCosmeticsPlugin plugin;
    private final java.io.File dataFolder;

    PackImporter(SinnerCosmeticsPlugin plugin) {
        this.plugin = plugin;
        this.dataFolder = plugin.getDataFolder();
    }

    PackImporter(java.io.File dataFolder) {
        this.plugin = null;
        this.dataFolder = dataFolder;
    }

    Path importPack(String filename) throws IOException {
        if (filename == null || !filename.matches("[A-Za-z0-9_.-]{1,120}\\.zip")) {
            throw new IllegalArgumentException("Use a ZIP filename containing only letters, digits, dot, underscore, or hyphen");
        }
        Path imports = dataFolder.toPath().resolve("imports").toAbsolutePath().normalize();
        Path archive = imports.resolve(filename).normalize();
        if (!archive.startsWith(imports) || !Files.isRegularFile(archive, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Place the ZIP inside plugins/SinnerCosmetics/imports first");
        }
        Path pluginFolder = dataFolder.toPath().getParent().toAbsolutePath().normalize();
        Path migrationRoot = pluginFolder.resolve("EcoItems/migrations/ItemsAdder").normalize();
        Files.createDirectories(migrationRoot);
        String packName = filename.substring(0, filename.length() - 4);
        if (!packName.matches("[A-Za-z0-9_.-]{1,116}")) {
            throw new IllegalArgumentException("Invalid pack filename");
        }
        Path destination = migrationRoot.resolve(packName).normalize();
        if (!destination.startsWith(migrationRoot) || Files.exists(destination)) {
            throw new IOException("The migration destination already exists or is invalid: " + packName);
        }
        Path staging = migrationRoot.resolve("." + packName + "-" + UUID.randomUUID() + ".staging");
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            List<? extends ZipEntry> entries = java.util.Collections.list(zip.entries());
            if (entries.size() > MAX_ENTRIES) {
                throw new IOException("The ZIP contains too many entries");
            }
            String root = detectItemsAdderRoot(entries);
            Files.createDirectories(staging);
            long[] expanded = {0};
            for (ZipEntry entry : entries) {
                String raw = safeEntryName(entry.getName());
                if (!raw.startsWith(root)) {
                    continue;
                }
                String relative = raw.substring(root.length());
                if (relative.isBlank() || relative.startsWith("__MACOSX/")) {
                    continue;
                }
                Path output = staging.resolve(relative).normalize();
                if (!output.startsWith(staging)) {
                    throw new IOException("Unsafe ZIP path: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(output);
                    continue;
                }
                Files.createDirectories(output.getParent());
                try (InputStream input = zip.getInputStream(entry);
                     var stream = Files.newOutputStream(output)) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        expanded[0] += count;
                        if (expanded[0] > MAX_UNCOMPRESSED_BYTES) {
                            throw new IOException("The expanded ZIP exceeds 512 MiB");
                        }
                        stream.write(buffer, 0, count);
                    }
                }
            }
            if (!Files.isDirectory(staging.resolve("contents"))) {
                throw new IOException("The ItemsAdder folder does not contain a contents directory");
            }
            try {
                Files.move(staging, destination, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(staging, destination);
            }
        } catch (IOException | RuntimeException exception) {
            try {
                deleteTree(staging);
            } catch (IOException cleanupFailure) {
                exception.addSuppressed(cleanupFailure);
            }
            throw exception;
        }
        return destination;
    }

    ImportBatch importAll() throws IOException {
        Path imports = dataFolder.toPath().resolve("imports").toAbsolutePath().normalize();
        Files.createDirectories(imports);
        List<Path> archives;
        try (var files = Files.list(imports)) {
            archives = files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                .filter(path -> path.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".zip"))
                .sorted()
                .toList();
        }
        if (archives.isEmpty()) {
            throw new IOException("No ZIP files were found in plugins/SinnerCosmetics/imports");
        }
        List<Path> staged = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (Path archive : archives) {
            String filename = archive.getFileName().toString();
            try {
                staged.add(importPack(filename));
            } catch (IOException | IllegalArgumentException exception) {
                failures.add(filename + ": " + exception.getMessage());
            }
        }
        return new ImportBatch(List.copyOf(staged), List.copyOf(failures));
    }

    private static String detectItemsAdderRoot(List<? extends ZipEntry> entries) throws IOException {
        List<String> candidates = List.of("plugins/ItemsAdder/", "ItemsAdder Setup/ItemsAdder/");
        List<String> found = new ArrayList<>();
        for (String candidate : candidates) {
            if (entries.stream().anyMatch(entry -> !entry.isDirectory() && entry.getName().replace('\\', '/').startsWith(candidate + "contents/"))) {
                found.add(candidate);
            }
        }
        if (found.size() != 1) {
            throw new IOException(found.isEmpty()
                ? "This ZIP does not contain a supported ItemsAdder contents directory"
                : "This ZIP has multiple ItemsAdder roots; import one pack per ZIP");
        }
        return found.get(0);
    }

    private static String safeEntryName(String name) throws IOException {
        String normalized = name.replace('\\', '/');
        if (normalized.startsWith("/") || normalized.matches("^[A-Za-z]:.*")) {
            throw new IOException("Unsafe absolute ZIP path: " + name);
        }
        Path path = Path.of(normalized).normalize();
        if (path.isAbsolute() || path.startsWith("..")) {
            throw new IOException("Unsafe ZIP path: " + name);
        }
        return normalized;
    }

    private static void deleteTree(Path target) throws IOException {
        if (!Files.exists(target)) {
            return;
        }
        try (var paths = Files.walk(target)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    boolean migrateWithEcoItems() {
        if (plugin == null) {
            throw new IllegalStateException("EcoItems migration requires a running plugin");
        }
        ConsoleCommandSender console = Bukkit.getConsoleSender();
        return Bukkit.dispatchCommand(console, "ecoitems migrate itemsadder");
    }
}
