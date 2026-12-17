package dev.sinnernpc;

import java.awt.image.BufferedImage;
import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.ArgumentCaptor;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NpcCustomizationTest {
    @TempDir
    Path directory;

    @Test
    void selectionFindsNamesIgnoringCaseAndReportsLegacyDuplicates() {
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        Location location = new Location(mock(World.class), 0, 0, 0);
        NpcDefinition first = new NpcDefinition(firstId, EntityType.PLAYER, "Guide", location, "", "", "");
        NpcDefinition second = new NpcDefinition(secondId, EntityType.PLAYER, "GUIDE", location, "", "", "");
        Map<UUID, NpcDefinition> entries = Map.of(firstId, first, secondId, second);
        assertEquals(2, NpcSelection.matches(entries, "guide").size());
        assertEquals(List.of(first), NpcSelection.matches(entries, firstId.toString()));
        assertEquals(List.of(), NpcSelection.matches(entries, "unknown"));
    }

    @Test
    void lookRangeIncludesFiveBlocksButNotBeyondAndChoosesNearest() {
        World world = mock(World.class);
        Location npc = new Location(world, 0, 0, 0);
        Player boundary = mock(Player.class);
        Player outside = mock(Player.class);
        Player nearer = mock(Player.class);
        when(boundary.getLocation()).thenReturn(new Location(world, 3, 0, 4));
        when(outside.getLocation()).thenReturn(new Location(world, 5.01, 0, 0));
        when(nearer.getLocation()).thenReturn(new Location(world, 2, 0, 0));
        assertSame(boundary, NpcLook.nearest(npc, List.of(boundary, outside), 5));
        assertNull(NpcLook.nearest(npc, List.of(outside), 5));
        assertSame(nearer, NpcLook.nearest(npc, List.of(boundary, nearer), 5));
        assertSame(outside, NpcLook.nearest(npc, List.of(outside), 32));
    }

    @Test
    void acceptsOnlyNameMcProfileUrlsAndNeverTreatsOtherUrlsAsUsernames() {
        assertEquals("Notch", SkinSources.profileId("Notch"));
        assertEquals("Notch", SkinSources.profileId("https://namemc.com/profile/Notch"));
        assertEquals("Notch", SkinSources.profileId("https://www.namemc.com/profile/Notch?x=1"));
        assertNull(SkinSources.profileId("https://namemc.com/skin/123"));
        assertNull(SkinSources.profileId("https://namemc.com.evil.example/profile/Notch"));
        assertNull(SkinSources.profileId("https://namemc.com@evil.example/profile/Notch"));
    }

    @Test
    void acceptsFullAndCompactPlayerUuidsIncludingNameMcProfiles() {
        UUID uuid = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        String compact = uuid.toString().replace("-", "");
        assertEquals(uuid, SkinSources.playerUuid(uuid.toString().toUpperCase(java.util.Locale.ROOT)));
        assertEquals(uuid, SkinSources.playerUuid(compact));
        assertEquals(compact, SkinSources.profileId("https://namemc.com/profile/" + compact));
        assertNull(SkinSources.profileId("1-1-1-1-1"));
        assertNull(SkinSources.playerUuid("069a79f4-44e9-4726-a5be-fca90e38aafg"));
    }

    @Test
    void appliesUuidAsDynamicProfileWithoutChangingNpcIdentity() {
        UUID id = UUID.randomUUID();
        UUID skinUuid = UUID.randomUUID();
        NpcDefinition npc = new NpcDefinition(id, EntityType.PLAYER, "Guide",
                new Location(mock(World.class), 0, 0, 0), "", "", "").withSkinUuid(skinUuid);
        Mannequin mannequin = mock(Mannequin.class);
        ResolvableProfile.Builder builder = mock(ResolvableProfile.Builder.class);
        ResolvableProfile profile = mock(ResolvableProfile.class);
        when(builder.uuid(skinUuid)).thenReturn(builder);
        when(builder.build()).thenReturn(profile);
        try (MockedStatic<ResolvableProfile> profiles = mockStatic(ResolvableProfile.class)) {
            profiles.when(ResolvableProfile::resolvableProfile).thenReturn(builder);
            SinnerNPCPlugin.applySkin(mannequin, npc);
        }
        verify(builder).uuid(skinUuid);
        verify(mannequin).setProfile(profile);
        assertEquals(id, npc.id());
    }

    @Test
    void appliesImportedSignedTextureToPlayerModel() {
        NpcDefinition npc = new NpcDefinition(UUID.randomUUID(), EntityType.PLAYER, "Guide",
                new Location(mock(World.class), 0, 0, 0), "", "", "")
                .withSignedSkin("dGV4dHVyZQ==", "c2ln");
        Mannequin mannequin = mock(Mannequin.class);
        ResolvableProfile.Builder builder = mock(ResolvableProfile.Builder.class);
        ResolvableProfile profile = mock(ResolvableProfile.class);
        when(builder.addProperty(any(ProfileProperty.class))).thenReturn(builder);
        when(builder.build()).thenReturn(profile);
        try (MockedStatic<ResolvableProfile> profiles = mockStatic(ResolvableProfile.class)) {
            profiles.when(ResolvableProfile::resolvableProfile).thenReturn(builder);
            SinnerNPCPlugin.applySkin(mannequin, npc);
        }
        ArgumentCaptor<ProfileProperty> property = ArgumentCaptor.forClass(ProfileProperty.class);
        verify(builder).addProperty(property.capture());
        assertEquals("textures", property.getValue().getName());
        assertEquals("dGV4dHVyZQ==", property.getValue().getValue());
        assertEquals("c2ln", property.getValue().getSignature());
        verify(mannequin).setProfile(profile);
    }

    @Test
    void skinFileValidatesDimensionsAndCopiesOnlyNamedLocalPngs() throws Exception {
        Path skins = Files.createDirectories(directory.resolve("skins"));
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB), "png",
                skins.resolve("guide.png").toFile());
        assertEquals("guide", SkinSources.prepareFile(directory, "guide.png"));
        assertEquals(Files.size(skins.resolve("guide.png")), Files.size(directory.resolve("resource-pack")
                .resolve("assets").resolve("sinnernpc").resolve("textures").resolve("entity")
                .resolve("npcskins").resolve("guide.png")));
        ImageIO.write(new BufferedImage(32, 64, BufferedImage.TYPE_INT_ARGB), "png",
                skins.resolve("wrong.png").toFile());
        assertThrows(java.io.IOException.class, () -> SkinSources.prepareFile(directory, "wrong.png"));
        assertThrows(IllegalArgumentException.class, () -> SkinSources.prepareFile(directory, "../guide.png"));
        assertThrows(java.io.IOException.class, () -> SkinSources.prepareFile(directory, "missing.png"));
    }

    @Test
    void messagePlaceholdersDoNotInterpretUserSuppliedMarkup() throws Exception {
        Files.writeString(directory.resolve("messages.yml"),
                "format: minimessage\nprefix: ''\nselected: '<green>{name}'\n");
        SinnerNPCPlugin plugin = mock(SinnerNPCPlugin.class);
        when(plugin.getDataFolder()).thenReturn(directory.toFile());
        when(plugin.getResource("messages.yml")).thenAnswer(
                ignored -> getClass().getResourceAsStream("/messages.yml"));
        NpcMessages messages = new NpcMessages(plugin);
        messages.load();
        var result = messages.component("selected", "name", "<red>Injected</red>");
        assertEquals("<red>Injected</red>", PlainTextComponentSerializer.plainText().serialize(result));
        assertEquals(NamedTextColor.GREEN, result.color());
    }
}
