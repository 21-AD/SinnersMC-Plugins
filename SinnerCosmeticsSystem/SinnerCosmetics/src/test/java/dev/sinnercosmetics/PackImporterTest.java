package dev.sinnercosmetics;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackImporterTest {
    @TempDir
    Path tempDir;

    @Test
    void extractsItemsAdderContentIntoEcoItemsMigrationFolder() throws Exception {
        Path pluginFolder = tempDir.resolve("plugins");
        Path dataFolder = pluginFolder.resolve("SinnerCosmetics");
        Path imports = dataFolder.resolve("imports");
        Files.createDirectories(imports);
        writeZip(imports.resolve("wing-pack.zip"),
            "plugins/ItemsAdder/contents/elitewings/config.yml", "items: {}");

        Path staged = new PackImporter(dataFolder.toFile()).importPack("wing-pack.zip");

        assertEquals(pluginFolder.resolve("EcoItems/migrations/ItemsAdder/wing-pack"), staged);
        assertTrue(Files.exists(staged.resolve("contents/elitewings/config.yml")));
    }

    @Test
    void rejectsZipSlipPathsWithoutWritingOutsideTheMigrationFolder() throws Exception {
        Path pluginFolder = tempDir.resolve("plugins");
        Path dataFolder = pluginFolder.resolve("SinnerCosmetics");
        Path imports = dataFolder.resolve("imports");
        Files.createDirectories(imports);
        writeZip(imports.resolve("unsafe.zip"),
            "ItemsAdder Setup/ItemsAdder/contents/test/config.yml", "items: {}",
            "ItemsAdder Setup/ItemsAdder/contents/../../../../escaped.yml", "unsafe");

        assertThrows(java.io.IOException.class, () -> new PackImporter(dataFolder.toFile()).importPack("unsafe.zip"));
        assertFalse(Files.exists(pluginFolder.resolve("escaped.yml")));
        assertFalse(Files.exists(tempDir.resolve("escaped.yml")));
    }

    @Test
    void importsAllValidZipFilesFromTheImportFolder() throws Exception {
        Path dataFolder = tempDir.resolve("plugins/SinnerCosmetics");
        Path imports = dataFolder.resolve("imports");
        Files.createDirectories(imports);
        writeZip(imports.resolve("pack-one.zip"),
            "plugins/ItemsAdder/contents/one/config.yml", "items: {}");
        writeZip(imports.resolve("pack-two.zip"),
            "ItemsAdder Setup/ItemsAdder/contents/two/config.yml", "items: {}");

        PackImporter.ImportBatch result = new PackImporter(dataFolder.toFile()).importAll();

        assertEquals(2, result.staged().size());
        assertTrue(result.failures().isEmpty());
        assertTrue(Files.exists(dataFolder.getParent().resolve("EcoItems/migrations/ItemsAdder/pack-one/contents/one/config.yml")));
        assertTrue(Files.exists(dataFolder.getParent().resolve("EcoItems/migrations/ItemsAdder/pack-two/contents/two/config.yml")));
    }

    private static void writeZip(Path path, String... pairs) throws Exception {
        try (OutputStream file = Files.newOutputStream(path);
             ZipOutputStream zip = new ZipOutputStream(file)) {
            for (int index = 0; index < pairs.length; index += 2) {
                zip.putNextEntry(new ZipEntry(pairs[index]));
                zip.write(pairs[index + 1].getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }
}
