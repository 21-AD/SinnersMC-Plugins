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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AnimatedGlyphServiceTest {
    @TempDir
    Path tempDirectory;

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
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("gif");
        ImageWriter writer = writers.next();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(path.toFile())) {
            writer.setOutput(output);
            writer.prepareWriteSequence(null);
            ImageWriteParam parameters = writer.getDefaultWriteParam();
            for (int color : new int[] {0xFFFF0000, 0xFF0000FF}) {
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
                control.setAttribute("delayTime", "5");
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
