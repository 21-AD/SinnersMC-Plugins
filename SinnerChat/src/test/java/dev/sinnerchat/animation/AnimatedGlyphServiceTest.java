package dev.sinnerchat.animation;

import dev.sinnerchat.SinnerChatPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.logging.Logger;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AnimatedGlyphServiceTest {
    @TempDir
    Path tempDirectory;

    @Test
    void spatialEncodingPreservesPositionFramesAndTransparentPixels() {
        BufferedImage first = new BufferedImage(SpatialGif.WIDTH, SpatialGif.HEIGHT, BufferedImage.TYPE_INT_ARGB);
        BufferedImage second = new BufferedImage(SpatialGif.WIDTH, SpatialGif.HEIGHT, BufferedImage.TYPE_INT_ARGB);
        first.setRGB(0, 0, 0xFFFF0000);
        first.setRGB(1, 0, 0xFF0000FF);
        second.setRGB(0, 0, 0xFF0000FF);
        second.setRGB(1, 0, 0xFFFF0000);
        var transparent = SpatialGif.encode(java.util.List.of(first, second), 2, null);
        assertEquals(0xFF0000, decoded(transparent, 0));
        assertEquals(0x0000FF, decoded(transparent, 1));
        assertEquals(-1, decoded(transparent, 2));
        assertEquals(0x0000FF, decoded(transparent, SpatialGif.WIDTH * SpatialGif.HEIGHT));
        var filled = SpatialGif.encode(java.util.List.of(first), 2, 0x00FF00);
        assertEquals(0x00FF00, decoded(filled, 2));
    }

    private int decoded(SpatialGif.Encoded encoded, int pixel) {
        int index = (encoded.pixels()[pixel / 8] >>> ((pixel % 8) * 4)) & 15;
        return index == 0 ? -1 : encoded.palette()[index - 1];
    }

    @Test
    void generatesTwoNamedSpatialColorsAndValidatesConfiguration() throws Exception {
        Path gifs = Files.createDirectories(tempDirectory.resolve("gifs"));
        writeTwoFrameGif(gifs.resolve("one.gif"));
        writeTwoFrameGif(gifs.resolve("two.gif"));
        YamlConfiguration config = new YamlConfiguration();
        config.set("chat-colors.first.gif", "one");
        config.set("chat-colors.first.Usage", "gif");
        config.set("chat-colors.second.gif", "two");
        config.set("chat-colors.second.Usage", "gif");
        config.set("chat-colors.second.background.enabled", true);
        config.set("chat-colors.second.background.color", "&a");
        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        when(plugin.getDataFolder()).thenReturn(tempDirectory.toFile());
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("AnimatedGlyphServiceTest"));
        when(plugin.getResource("pack-assets/text.fsh")).thenAnswer(invocation ->
            getClass().getClassLoader().getResourceAsStream("pack-assets/text.fsh"));

        AnimatedGlyphService service = new AnimatedGlyphService(plugin);
        service.generate();
        assertNotNull(service.spatialChatColor("first"));
        assertNotNull(service.spatialChatColor("second"));
        assertNull(service.spatialChatColor("unknown"));
        assertEquals(TextColor.color(0x0001FE), service.chatColor("one"));
        String shader = Files.readString(tempDirectory.resolve("resource-pack/assets/minecraft/shaders/core/text.fsh"));
        assertTrue(shader.contains("const uint spatialData[192]"));
        assertTrue(shader.contains("if (id == 1) return 2;"));
        assertFalse(shader.contains("${"));

        config.set("chat-colors.second.background.color", "not-a-color");
        assertThrows(IOException.class, service::generate);
        assertTrue(Files.isRegularFile(service.archivePath()));
        config.set("chat-colors.second.background.color", "&a");
        config.set("chat-colors.second.Usage", "invalid");
        assertThrows(IOException.class, service::generate);
    }

    @Test
    void generatesAndReloadsTenSpatialGifsWithinTheShaderBudget() throws Exception {
        Path gifs = Files.createDirectories(tempDirectory.resolve("gifs"));
        YamlConfiguration config = new YamlConfiguration();
        for (int i = 0; i < 10; i++) {
            writeGif(gifs.resolve("gif" + i + ".gif"), 16, i);
            config.set("chat-colors.color" + i + ".gif", "gif" + i);
            config.set("chat-colors.color" + i + ".Usage", "gif");
        }
        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        when(plugin.getDataFolder()).thenReturn(tempDirectory.toFile());
        when(plugin.getConfig()).thenReturn(config);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("AnimatedGlyphServiceTest"));
        when(plugin.getResource("pack-assets/text.fsh")).thenAnswer(invocation ->
            getClass().getClassLoader().getResourceAsStream("pack-assets/text.fsh"));

        AnimatedGlyphService service = new AnimatedGlyphService(plugin);
        service.generate();
        for (int i = 0; i < 10; i++) {
            assertEquals(TextColor.color((i << 16) | 0x02FE), service.spatialChatColor("color" + i));
        }
        String shader = Files.readString(tempDirectory.resolve("resource-pack/assets/minecraft/shaders/core/text.fsh"));
        assertTrue(shader.contains("const uint spatialData[1440]"));
        assertTrue(shader.contains("if (id == 9) return 6;"));
        assertTrue(shader.contains("int pixel = frame * 192 + y * 16 + x;"));
        assertTrue(shader.contains("if (id == 9) { offset = 1296; frames = 6;"));
        assertFalse(shader.contains("${"));

        AnimatedGlyphService reloaded = new AnimatedGlyphService(plugin);
        reloaded.loadGlyphIndex();
        assertEquals(service.spatialChatColor("color9"), reloaded.spatialChatColor("color9"));
        config.set("chat-colors.extra.gif", "gif0");
        config.set("chat-colors.extra.Usage", "gif");
        assertThrows(IOException.class, service::generate);
        assertTrue(Files.isRegularFile(service.archivePath()));
    }

    @Test
    void spatialQualityStaysWithinPackedDataBudgetForEverySupportedCount() {
        for (int count = 1; count <= 10; count++) {
            SpatialGif.Format format = SpatialGif.formatFor(count);
            assertTrue(count * format.width() * format.height() * format.maxFrames() / 8 <= 1536);
            assertTrue(format.maxFrames() >= 2);
        }
    }

    @Test
    void generatedShaderIncludesAnimatedGifTextColors() throws Exception {
        Path gifDirectory = Files.createDirectories(tempDirectory.resolve("gifs"));
        writeTwoFrameGif(gifDirectory.resolve("pulse.gif"));

        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        when(plugin.getDataFolder()).thenReturn(tempDirectory.toFile());
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("AnimatedGlyphServiceTest"));
        when(plugin.getResource("pack-assets/text.fsh")).thenAnswer(invocation ->
            getClass().getClassLoader().getResourceAsStream("pack-assets/text.fsh"));

        AnimatedGlyphService service = new AnimatedGlyphService(plugin);
        AnimatedGlyphService.PackResult result = service.generate();

        assertEquals(1, result.gifCount());
        assertEquals(2, result.frameCount());
        assertEquals(TextColor.color(0x0001FE), service.chatColor("PULSE"));
        Component glyph = MiniMessage.miniMessage().deserialize("<gif:pulse>", service.tagResolver());
        assertEquals(2, countShadowlessGlyphFrames(glyph));
        String shader = Files.readString(tempDirectory.resolve("resource-pack/assets/minecraft/shaders/core/text.fsh"));
        assertEquals(1, shader.split("#version", -1).length - 1);
        assertTrue(shader.startsWith("#version 330"));
        assertTrue(shader.contains("if (paletteIndex == 0) return 2;"));
        assertTrue(shader.contains("if (frameCount == 2) return true;"));
        assertTrue(shader.contains("case 0: return vec3(1.000000, 0.000000, 0.000000);"));
        assertTrue(shader.contains("case 1: return vec3(0.000000, 0.000000, 1.000000);"));
        assertFalse(shader.contains("${"));
    }

    private long countShadowlessGlyphFrames(Component component) {
        long count = component.color() != null
            && component.color().red() == 254
            && ShadowColor.none().equals(component.shadowColor()) ? 1 : 0;
        return count + component.children().stream().mapToLong(this::countShadowlessGlyphFrames).sum();
    }

    @Test
    void initializeCopiesAndGeneratesTheBundledDefaultGif() throws Exception {
        SinnerChatPlugin plugin = mock(SinnerChatPlugin.class);
        when(plugin.getDataFolder()).thenReturn(tempDirectory.toFile());
        when(plugin.getConfig()).thenReturn(new YamlConfiguration());
        when(plugin.getLogger()).thenReturn(Logger.getLogger("AnimatedGlyphServiceTest"));
        when(plugin.getResource("pack-assets/text.fsh")).thenAnswer(invocation ->
            getClass().getClassLoader().getResourceAsStream("pack-assets/text.fsh"));
        when(plugin.getResource("gifs/ember.gif")).thenAnswer(invocation ->
            getClass().getClassLoader().getResourceAsStream("gifs/ember.gif"));
        when(plugin.getResource("gifs/ember-attribution.txt")).thenAnswer(invocation ->
            getClass().getClassLoader().getResourceAsStream("gifs/ember-attribution.txt"));

        AnimatedGlyphService service = new AnimatedGlyphService(plugin);
        service.initialize();

        assertTrue(Files.isRegularFile(tempDirectory.resolve("gifs/ember.gif")));
        assertTrue(service.names().contains("ember"));
        assertNotNull(service.chatColor("ember"));
        assertTrue(Files.isRegularFile(service.archivePath()));
        var glyphIndex = YamlConfiguration.loadConfiguration(tempDirectory.resolve("glyphs.yml").toFile());
        var colors = glyphIndex.getIntegerList("glyphs.ember.chat-color-frames");
        assertTrue(colors.size() > 2);
        assertTrue(colors.stream().distinct().count() > 2);
        try (ZipFile archive = new ZipFile(service.archivePath().toFile())) {
            assertNotNull(archive.getEntry("EMBER-ASSET-ATTRIBUTION.txt"));
        }
    }

    private void writeTwoFrameGif(Path path) throws IOException {
        writeGif(path, 2, 0);
    }

    private void writeGif(Path path, int frames, int seed) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("gif");
        ImageWriter writer = writers.next();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(path.toFile())) {
            writer.setOutput(output);
            writer.prepareWriteSequence(null);
            ImageWriteParam parameters = writer.getDefaultWriteParam();
            for (int index = 0; index < frames; index++) {
                int color = index % 2 == 0 ? 0xFFFF0000 | (seed << 8) : 0xFF0000FF | (seed << 8);
                BufferedImage frame = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < frame.getHeight(); y++) {
                    for (int x = 0; x < frame.getWidth(); x++) {
                        frame.setRGB(x, y, color);
                    }
                }
                IIOMetadata metadata = writer.getDefaultImageMetadata(
                    ImageTypeSpecifier.createFromRenderedImage(frame), parameters);
                String format = metadata.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree(format);
                IIOMetadataNode control = child(root, "GraphicControlExtension");
                control.setAttribute("disposalMethod", "none");
                control.setAttribute("userInputFlag", "FALSE");
                control.setAttribute("transparentColorFlag", "FALSE");
                control.setAttribute("delayTime", frames == 2 ? "5" : "10");
                control.setAttribute("transparentColorIndex", "0");
                metadata.setFromTree(format, root);
                writer.writeToSequence(new IIOImage(frame, null, metadata), parameters);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
    }

    private IIOMetadataNode child(IIOMetadataNode parent, String name) {
        for (int index = 0; index < parent.getChildNodes().getLength(); index++) {
            if (parent.getChildNodes().item(index).getNodeName().equals(name)) {
                return (IIOMetadataNode) parent.getChildNodes().item(index);
            }
        }
        IIOMetadataNode result = new IIOMetadataNode(name);
        parent.appendChild(result);
        return result;
    }
}
