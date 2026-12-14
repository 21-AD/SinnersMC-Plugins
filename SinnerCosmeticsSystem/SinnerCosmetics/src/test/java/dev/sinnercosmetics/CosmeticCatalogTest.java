package dev.sinnercosmetics;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CosmeticCatalogTest {
    @TempDir
    Path tempDir;

    @Test
    void groupsConfiguredSkinsByTheRequestedCategoriesAndSubsections() throws Exception {
        Path file = tempDir.resolve("cosmetics.yml");
        Files.writeString(file, """
            cosmetics:
              infernal-helmet:
                name: Infernal Helmet
                category: ARMOR
                subsection: Head
                slot: HEAD
                ecoitem: infernal_rune_moth:hat
                tradeable: true
              aether-wings:
                name: Aether Wings
                category: WINGS
                subsection: Wings
                slot: WINGS
                ecoitem: elitewings:aether
            """);

        CosmeticCatalog catalog = new CosmeticCatalog(file.toFile());
        assertEquals(1, catalog.inCategory(CosmeticDefinition.Category.ARMOR).size());
        assertEquals("Head", catalog.subsections(CosmeticDefinition.Category.ARMOR).get(0));
        assertEquals(CosmeticDefinition.Slot.WINGS, catalog.get("aether-wings").slot());
        assertTrue(catalog.get("infernal-helmet").tradeable());
    }

    @Test
    void rejectsArmorDefinitionsThatTargetNonArmorSlots() {
        CosmeticDefinition invalid = new CosmeticDefinition("wrong-slot", "Wrong Slot",
            CosmeticDefinition.Category.ARMOR, "Head", CosmeticDefinition.Slot.HAND,
            "eco:item", false);
        assertThrows(IllegalArgumentException.class, () -> CosmeticCatalog.validateForCommand(invalid));
    }
}
