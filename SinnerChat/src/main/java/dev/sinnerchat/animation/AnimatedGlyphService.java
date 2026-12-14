package dev.sinnerchat.animation;

import dev.sinnerchat.SinnerChatPlugin;
import dev.sinnerchat.chat.LegacyColorCodes;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.ArgumentQueue;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

public final class AnimatedGlyphService {
    private static final Key ANIMATED_FONT = Key.key("sinnerchat", "animated");
    private static final Key STATIC_FONT = Key.key("sinnerchat", "static");
    private static final Key SPACER_FONT = Key.key("sinnerchat", "spacer");
    private static final int FIRST_CODE_POINT = 0xE200;
    private static final int SPACER_CODE_POINT = 0xF8FF;
    private static final Pattern VALID_NAME = Pattern.compile("[a-z0-9_-]{1,48}");

    private final SinnerChatPlugin plugin;
    private final Path gifDirectory;
    private final Path generatedDirectory;
    private final Path archivePath;
    private final Path glyphIndexPath;
    private Map<String, AnimatedGlyph> glyphs = Map.of();
    private Map<String, Integer> chatColorIds = Map.of();
    private Map<String, Integer> spatialColorIds = Map.of();
    private int frameSize;
    private int frameTimeTicks;
    private int glyphHeight;
    private int glyphAscent;

    public AnimatedGlyphService(SinnerChatPlugin plugin) {
        this.plugin = plugin;
        this.gifDirectory = plugin.getDataFolder().toPath().resolve("gifs");
        this.generatedDirectory = plugin.getDataFolder().toPath().resolve("resource-pack");
        this.archivePath = plugin.getDataFolder().toPath().resolve("resource-pack.zip");
        this.glyphIndexPath = plugin.getDataFolder().toPath().resolve("glyphs.yml");
    }

    public void initialize() throws IOException {
        Files.createDirectories(gifDirectory);
        installDefaultGif();
        readSettings();
        if (hasGifFiles()) {
            generate();
        } else {
            loadGlyphIndex();
        }
    }

    public TagResolver tagResolver() {
        return TagResolver.resolver("gif", (ArgumentQueue arguments, net.kyori.adventure.text.minimessage.Context context) -> {
            String name = arguments.popOr("GIF name required, for example <gif:wave>").value().toLowerCase(Locale.ROOT);
            AnimatedGlyph glyph = glyphs.get(name);
            if (glyph == null) {
                return Tag.inserting(Component.text(":" + name + ":"));
            }
            return Tag.inserting(glyph.toComponent(glyph.animated() ? ANIMATED_FONT : STATIC_FONT, SPACER_FONT));
        });
    }

    public List<String> names() {
        return List.copyOf(glyphs.keySet());
    }

    public PackResult generate() throws IOException {
        readSettings();
        List<Path> inputGifs;
        try (var files = Files.list(gifDirectory)) {
            inputGifs = files
                .filter(Files::isRegularFile)
                .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gif"))
                .sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)))
                .toList();
        }
        if (inputGifs.isEmpty()) {
            glyphs = Map.of();
            throw new IOException("No .gif files found in " + gifDirectory);
        }
        Map<String, SpatialConfig> spatialConfigs = readSpatialConfigs();
        SpatialGif.Format spatialFormat = spatialConfigs.isEmpty() ? null : SpatialGif.formatFor(spatialConfigs.size());
        if (spatialFormat != null && spatialConfigs.size() > 2) {
            plugin.getLogger().info("Using " + spatialFormat.width() + "x" + spatialFormat.height()
                + " pixels and up to " + spatialFormat.maxFrames() + " frames per spatial GIF for "
                + spatialConfigs.size() + " chat colors.");
        }
        for (var entry : spatialConfigs.entrySet()) {
            boolean present = inputGifs.stream().map(path -> normalizeName(path.getFileName().toString()))
                .anyMatch(name -> VALID_NAME.matcher(name).matches() && name.equals(entry.getValue().gif()));
            if (!present) {
                throw new IOException("Spatial chat color '" + entry.getKey() + "' references a GIF that was not found.");
            }
        }
        deleteTree(generatedDirectory);
        Files.createDirectories(generatedDirectory);

        Path assets = generatedDirectory.resolve("assets");
        Path gifAssets = assets.resolve("sinnerchat/textures/gifs");
        Files.createDirectories(gifAssets);

        Map<String, AnimatedGlyph> nextGlyphs = new LinkedHashMap<>();
        Map<String, List<Integer>> chatColors = new LinkedHashMap<>();
        Map<String, SpatialGif.Encoded> spatialColors = new LinkedHashMap<>();
        List<FontProvider> animatedProviders = new ArrayList<>();
        List<FontProvider> staticProviders = new ArrayList<>();
        int nextCodePoint = FIRST_CODE_POINT;
        int totalFrames = 0;

        for (Path inputGif : inputGifs) {
            String name = normalizeName(inputGif.getFileName().toString());
            if (!VALID_NAME.matcher(name).matches()) {
                plugin.getLogger().warning("Ignoring GIF with invalid filename: " + inputGif.getFileName());
                continue;
            }
            if (nextGlyphs.containsKey(name)) {
                plugin.getLogger().warning("Ignoring duplicate GIF name: " + name);
                continue;
            }
            if (chatColors.size() >= 254) {
                throw new IOException("Too many GIF palettes for animated chat colors (maximum 254).");
            }

            GifAnimation animation = readGif(inputGif);
            for (var entry : spatialConfigs.entrySet()) {
                if (entry.getValue().gif().equals(name)) {
                    spatialColors.put(entry.getKey(), sampleSpatialGif(animation, entry.getValue().background(), spatialFormat));
                }
            }
            List<BufferedImage> sampledFrames = sampleFrames(animation);
            if (nextCodePoint + sampledFrames.size() >= SPACER_CODE_POINT) {
                throw new IOException("Too many GIF frames for the reserved private-use glyph range.");
            }

            List<Integer> codePoints = new ArrayList<>();
            Path textureDirectory = gifAssets.resolve(name);
            Files.createDirectories(textureDirectory);
            for (int index = 0; index < sampledFrames.size(); index++) {
                int codePoint = nextCodePoint++;
                codePoints.add(codePoint);
                Path texture = textureDirectory.resolve(String.format(Locale.ROOT, "frame_%03d.png", index));
                ImageIO.write(withHiddenLeadingCell(sampledFrames.get(index)), "png", texture.toFile());
                String file = "sinnerchat:gifs/" + name + "/frame_" + String.format(Locale.ROOT, "%03d", index) + ".png";
                FontProvider provider = new FontProvider(file, codePoint, glyphHeight, glyphAscent);
                (sampledFrames.size() == 1 ? staticProviders : animatedProviders).add(provider);
            }
            nextGlyphs.put(name, new AnimatedGlyph(name, codePoints, sampledFrames.size() > 1, frameSize));
            chatColors.put(name, sampledFrames.stream().map(AnimatedGlyphService::averageColor).toList());
            totalFrames += sampledFrames.size();
            plugin.getLogger().info("Prepared GIF glyph '" + name + "' with " + sampledFrames.size() + " frames.");
        }

        writeFont(assets.resolve("sinnerchat/font/animated.json"), animatedProviders);
        writeFont(assets.resolve("sinnerchat/font/static.json"), staticProviders);
        writeSpacerFont(assets.resolve("sinnerchat/font/spacer.json"));
        writePackMetadata(generatedDirectory.resolve("pack.mcmeta"));
        Path bundledEmber = gifDirectory.resolve("ember.gif");
        if (nextGlyphs.containsKey("ember") && isBundledEmber(bundledEmber)) {
            writeBundledEmberAttribution();
        }
        writeShader(assets.resolve("minecraft/shaders/core/text.fsh"), chatColors, spatialColors);
        String hash = zipPack();

        glyphs = Map.copyOf(nextGlyphs);
        chatColorIds = chatColorIds(chatColors);
        spatialColorIds = indexedKeys(spatialColors);
        saveGlyphIndex(nextGlyphs, chatColors, spatialColors);
        plugin.getConfig().set("resource-pack.sha1", hash);
        plugin.saveConfig();
        return new PackResult(nextGlyphs.size(), totalFrames, archivePath, hash);
    }

    private void installDefaultGif() throws IOException {
        Path defaultGif = gifDirectory.resolve("ember.gif");
        if (Files.exists(defaultGif)) {
            return;
        }
        try (InputStream input = plugin.getResource("gifs/ember.gif")) {
            if (input == null) {
                throw new IOException("Missing bundled default GIF: gifs/ember.gif");
            }
            Files.copy(input, defaultGif);
        }
    }

    private boolean isBundledEmber(Path path) throws IOException {
        try (InputStream bundled = plugin.getResource("gifs/ember.gif")) {
            return bundled != null && Files.isRegularFile(path)
                && MessageDigest.isEqual(bundled.readAllBytes(), Files.readAllBytes(path));
        }
    }

    private void writeBundledEmberAttribution() throws IOException {
        try (InputStream attribution = plugin.getResource("gifs/ember-attribution.txt")) {
            if (attribution == null) {
                throw new IOException("Missing bundled Ember GIF attribution.");
            }
            Files.write(generatedDirectory.resolve("EMBER-ASSET-ATTRIBUTION.txt"), attribution.readAllBytes());
        }
    }

    public String hash() {
        return plugin.getConfig().getString("resource-pack.sha1", "");
    }

    public Path archivePath() {
        return archivePath;
    }

    public TextColor chatColor(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        Integer paletteId = chatColorIds.get(name.toLowerCase(Locale.ROOT));
        return paletteId == null ? null : TextColor.color(chatColorMarker(paletteId));
    }

    public TextColor spatialChatColor(String colorId) {
        Integer paletteId = spatialColorIds.get(colorId);
        return paletteId == null ? null : TextColor.color((paletteId << 16) | 0x02FE);
    }

    private Map<String, SpatialConfig> readSpatialConfigs() throws IOException {
        Map<String, SpatialConfig> result = new LinkedHashMap<>();
        ConfigurationSection colors = plugin.getConfig().getConfigurationSection("chat-colors");
        if (colors == null) {
            return result;
        }
        for (String id : colors.getKeys(false)) {
            String usage = colors.getString(id + ".Usage", "color");
            if (!usage.equalsIgnoreCase("color") && !usage.equalsIgnoreCase("gif")) {
                throw new IOException("Chat color '" + id + "' has invalid Usage; expected color or gif.");
            }
            if (!usage.equalsIgnoreCase("gif")) {
                continue;
            }
            String gif = colors.getString(id + ".gif", "").trim().toLowerCase(Locale.ROOT);
            if (gif.isEmpty()) {
                throw new IOException("Spatial chat color '" + id + "' needs a gif name.");
            }
            Integer background = null;
            if (colors.getBoolean(id + ".background.enabled", false)) {
                String value = colors.getString(id + ".background.color", "#FFFFFF");
                TextColor parsed = LegacyColorCodes.color(value);
                if (parsed == null) {
                    throw new IOException("Invalid background color for chat color '" + id + "': " + value);
                }
                background = parsed.value();
            }
            result.put(id, new SpatialConfig(gif, background));
        }
        if (result.size() > SpatialGif.MAX_GIFS) {
            throw new IOException("At most " + SpatialGif.MAX_GIFS + " chat colors may use spatial GIF mode in one resource pack.");
        }
        return result;
    }

    public void validateChatColorReferences() {
        ConfigurationSection colors = plugin.getConfig().getConfigurationSection("chat-colors");
        if (colors == null) {
            return;
        }
        for (String id : colors.getKeys(false)) {
            String gifName = colors.getString(id + ".gif", "").trim();
            if (!gifName.isEmpty() && !chatColorIds.containsKey(gifName.toLowerCase(Locale.ROOT))) {
                plugin.getLogger().warning("Chat color '" + id + "' references GIF '" + gifName
                    + "', but that GIF has no generated color palette.");
            }
            String usage = colors.getString(id + ".Usage", "color");
            if (!usage.equalsIgnoreCase("color") && !usage.equalsIgnoreCase("gif")) {
                plugin.getLogger().warning("Chat color '" + id + "' has invalid Usage; expected color or gif.");
            } else if (usage.equalsIgnoreCase("gif") && !spatialColorIds.containsKey(id)) {
                plugin.getLogger().warning("Chat color '" + id + "' has no generated spatial GIF; run /sinnerchat gif generate.");
            }
        }
    }

    static int chatColorMarker(int paletteId) {
        if (paletteId < 0 || paletteId > 253) {
            throw new IllegalArgumentException("GIF palette ID must be between 0 and 253.");
        }
        return (paletteId << 16) | 0x01FE;
    }

    static int averageColor(BufferedImage image) {
        long red = 0L;
        long green = 0L;
        long blue = 0L;
        long alpha = 0L;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getRGB(x, y);
                int pixelAlpha = pixel >>> 24;
                red += (long) ((pixel >>> 16) & 0xFF) * pixelAlpha;
                green += (long) ((pixel >>> 8) & 0xFF) * pixelAlpha;
                blue += (long) (pixel & 0xFF) * pixelAlpha;
                alpha += pixelAlpha;
            }
        }
        if (alpha == 0L) {
            return 0xFFFFFF;
        }
        return ((int) (red / alpha) << 16) | ((int) (green / alpha) << 8) | (int) (blue / alpha);
    }

    void loadGlyphIndex() {
        if (!Files.isRegularFile(glyphIndexPath)) {
            glyphs = Map.of();
            chatColorIds = Map.of();
            spatialColorIds = Map.of();
            return;
        }
        FileConfiguration index = YamlConfiguration.loadConfiguration(glyphIndexPath.toFile());
        ConfigurationSection section = index.getConfigurationSection("glyphs");
        if (section == null) {
            glyphs = Map.of();
            chatColorIds = Map.of();
            spatialColorIds = Map.of();
            return;
        }
        Map<String, AnimatedGlyph> loaded = new LinkedHashMap<>();
        Map<String, Integer> loadedChatColorIds = new LinkedHashMap<>();
        for (String name : section.getKeys(false)) {
            List<Integer> codePoints = index.getIntegerList("glyphs." + name + ".code-points");
            if (!codePoints.isEmpty()) {
                loaded.put(name, new AnimatedGlyph(
                    name,
                    codePoints,
                    index.getBoolean("glyphs." + name + ".animated", codePoints.size() > 1),
                    index.getInt("glyphs." + name + ".size", frameSize)
                ));
                List<Integer> palette = index.getIntegerList("glyphs." + name + ".chat-color-frames");
                int paletteId = index.getInt("glyphs." + name + ".chat-color-id", -1);
                if (!palette.isEmpty() && paletteId >= 0 && paletteId <= 253) {
                    loadedChatColorIds.put(name, paletteId);
                }
            }
        }
        glyphs = Map.copyOf(loaded);
        chatColorIds = Map.copyOf(loadedChatColorIds);
        Map<String, Integer> spatial = new LinkedHashMap<>();
        ConfigurationSection spatialSection = index.getConfigurationSection("spatial-colors");
        if (spatialSection != null) {
            for (String id : spatialSection.getKeys(false)) {
                int paletteId = spatialSection.getInt(id, -1);
                if (paletteId >= 0 && paletteId < SpatialGif.MAX_GIFS) {
                    spatial.put(id, paletteId);
                }
            }
        }
        spatialColorIds = Map.copyOf(spatial);
    }

    private void saveGlyphIndex(Map<String, AnimatedGlyph> values, Map<String, List<Integer>> chatColors,
                                Map<String, SpatialGif.Encoded> spatialColors) throws IOException {
        FileConfiguration index = new YamlConfiguration();
        Map<String, Integer> paletteIds = chatColorIds(chatColors);
        values.forEach((name, glyph) -> {
            index.set("glyphs." + name + ".code-points", glyph.codePoints());
            index.set("glyphs." + name + ".animated", glyph.animated());
            index.set("glyphs." + name + ".size", glyph.size());
            index.set("glyphs." + name + ".chat-color-id", paletteIds.get(name));
            index.set("glyphs." + name + ".chat-color-frames", chatColors.get(name));
        });
        indexedKeys(spatialColors).forEach((id, value) -> index.set("spatial-colors." + id, value));
        index.save(glyphIndexPath.toFile());
    }

    private Map<String, Integer> chatColorIds(Map<String, List<Integer>> palettes) {
        return indexedKeys(palettes);
    }

    private <T> Map<String, Integer> indexedKeys(Map<String, T> palettes) {
        Map<String, Integer> ids = new LinkedHashMap<>();
        int index = 0;
        for (String name : palettes.keySet()) {
            ids.put(name, index++);
        }
        return Map.copyOf(ids);
    }

    private SpatialGif.Encoded sampleSpatialGif(GifAnimation animation, Integer background, SpatialGif.Format format) {
        long duration = animation.frames().stream().mapToLong(GifFrame::durationMillis).sum();
        int count = animation.frames().size() == 1 ? 1
            : Math.min(format.maxFrames(), Math.max(2, (int) Math.round((double) duration / (frameTimeTicks * 50L))));
        int ticks = Math.max(1, (int) Math.round((double) duration / (count * 50L)));
        List<BufferedImage> frames = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            BufferedImage source = frameAt(animation.frames(), duration * i / count).image();
            BufferedImage frame = new BufferedImage(format.width(), format.height(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = frame.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, format.width(), format.height(), null);
            graphics.dispose();
            frames.add(frame);
        }
        return SpatialGif.encode(frames, ticks, background);
    }

    private void readSettings() {
        frameSize = clamp(plugin.getConfig().getInt("animation.frame-size", 32), 8, 128);
        frameTimeTicks = clamp(plugin.getConfig().getInt("animation.frame-time-ticks", 2), 1, 200);
        glyphHeight = clamp(plugin.getConfig().getInt("animation.glyph-height", frameSize), 1, 256);
        glyphAscent = clamp(plugin.getConfig().getInt("animation.glyph-ascent", Math.max(1, glyphHeight - 2)), 0, 256);
    }

    private boolean hasGifFiles() throws IOException {
        try (var files = Files.list(gifDirectory)) {
            return files.anyMatch(path -> Files.isRegularFile(path)
                && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gif"));
        }
    }

    private List<BufferedImage> sampleFrames(GifAnimation animation) {
        int maxFrames = clamp(plugin.getConfig().getInt("animation.max-frames", 120), 2, 254);
        long intervalMillis = frameTimeTicks * 50L;
        long duration = animation.frames().stream().mapToLong(GifFrame::durationMillis).sum();
        int count = animation.frames().size() == 1
            ? 1
            : (int) Math.max(2L, Math.min(maxFrames, Math.round((double) duration / intervalMillis)));
        if (duration > (long) maxFrames * intervalMillis) {
            plugin.getLogger().warning("GIF duration exceeds the configured frame limit; playback will be faster: " + animation.name());
        }

        List<BufferedImage> output = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            long sampleAt = duration == 0 ? 0 : (duration * index) / count;
            GifFrame source = frameAt(animation.frames(), sampleAt);
            output.add(scaleFrame(source.image(), frameSize));
        }
        return output;
    }

    private GifFrame frameAt(List<GifFrame> frames, long timeMillis) {
        long end = 0;
        for (GifFrame frame : frames) {
            end += frame.durationMillis();
            if (timeMillis < end) {
                return frame;
            }
        }
        return frames.getLast();
    }

    private GifAnimation readGif(Path path) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(path.toFile())) {
            if (input == null) {
                throw new IOException("Unable to open GIF: " + path.getFileName());
            }
            var readers = ImageIO.getImageReadersByFormatName("gif");
            if (!readers.hasNext()) {
                throw new IOException("No GIF decoder is available.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, false, false);
                int canvasWidth = reader.getWidth(0);
                int canvasHeight = reader.getHeight(0);
                IIOMetadata streamMetadata = reader.getStreamMetadata();
                Node logicalScreen = findNode(streamMetadata == null ? null : streamMetadata.getAsTree("javax_imageio_gif_stream_1.0"), "LogicalScreenDescriptor");
                canvasWidth = intAttribute(logicalScreen, "logicalScreenWidth", canvasWidth);
                canvasHeight = intAttribute(logicalScreen, "logicalScreenHeight", canvasHeight);

                BufferedImage canvas = new BufferedImage(canvasWidth, canvasHeight, BufferedImage.TYPE_INT_ARGB);
                BufferedImage restorePrevious = null;
                java.awt.Rectangle previousBounds = null;
                String previousDisposal = "none";
                List<GifFrame> frames = new ArrayList<>();
                int imageCount = reader.getNumImages(true);

                for (int index = 0; index < imageCount; index++) {
                    if (index > 0) {
                        if (previousDisposal.equals("restoreToBackgroundColor") && previousBounds != null) {
                            Graphics2D clear = canvas.createGraphics();
                            clear.setComposite(AlphaComposite.Clear);
                            clear.fillRect(previousBounds.x, previousBounds.y, previousBounds.width, previousBounds.height);
                            clear.dispose();
                        } else if (previousDisposal.equals("restoreToPrevious") && restorePrevious != null) {
                            canvas = copyImage(restorePrevious);
                        }
                    }

                    BufferedImage beforeFrame = copyImage(canvas);
                    BufferedImage image = reader.read(index);
                    IIOMetadata metadata = reader.getImageMetadata(index);
                    Node root = metadata.getAsTree("javax_imageio_gif_image_1.0");
                    Node descriptor = findNode(root, "ImageDescriptor");
                    Node control = findNode(root, "GraphicControlExtension");
                    int left = intAttribute(descriptor, "imageLeftPosition", 0);
                    int top = intAttribute(descriptor, "imageTopPosition", 0);
                    int width = intAttribute(descriptor, "imageWidth", image.getWidth());
                    int height = intAttribute(descriptor, "imageHeight", image.getHeight());
                    Graphics2D draw = canvas.createGraphics();
                    draw.setComposite(AlphaComposite.SrcOver);
                    draw.drawImage(image, left, top, null);
                    draw.dispose();

                    int delayCentiseconds = intAttribute(control, "delayTime", 10);
                    long delayMillis = Math.max(20L, delayCentiseconds * 10L);
                    frames.add(new GifFrame(copyImage(canvas), delayMillis));
                    restorePrevious = beforeFrame;
                    previousBounds = new java.awt.Rectangle(left, top, width, height);
                    previousDisposal = stringAttribute(control, "disposalMethod", "none");
                }
                if (frames.isEmpty()) {
                    throw new IOException("GIF contains no frames: " + path.getFileName());
                }
                return new GifAnimation(normalizeName(path.getFileName().toString()), frames);
            } finally {
                reader.dispose();
            }
        }
    }

    private BufferedImage scaleFrame(BufferedImage source, int size) {
        BufferedImage result = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = result.createGraphics();
        graphics.setComposite(AlphaComposite.Clear);
        graphics.fillRect(0, 0, size, size);
        graphics.setComposite(AlphaComposite.SrcOver);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double scale = Math.min((double) size / source.getWidth(), (double) size / source.getHeight());
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        int left = (size - width) / 2;
        int top = (size - height) / 2;
        graphics.drawImage(source, left, top, width, height, null);
        graphics.dispose();
        return result;
    }

    private void writeFont(Path path, List<FontProvider> providers) throws IOException {
        if (providers.isEmpty()) {
            return;
        }
        Files.createDirectories(path.getParent());
        StringBuilder json = new StringBuilder("{\"providers\":[");
        boolean first = true;
        for (FontProvider provider : providers) {
            if (!first) {
                json.append(',');
            }
            first = false;
            json.append("{\"type\":\"bitmap\",\"file\":\"")
                .append(jsonEscape(provider.texture()))
                .append("\",\"height\":").append(provider.height())
                .append(",\"ascent\":").append(provider.ascent())
                .append(",\"chars\":[\" ")
                .appendCodePoint(provider.codePoint()).append("\"]}");
        }
        json.append("]}");
        Files.writeString(path, json, StandardCharsets.UTF_8);
    }

    private void writeSpacerFont(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        String spacer = new String(Character.toChars(SPACER_CODE_POINT));
        String json = "{\"providers\":[{\"type\":\"space\",\"advances\":{\"" + spacer + "\":-" + glyphHeight + "}}]}";
        Files.writeString(path, json, StandardCharsets.UTF_8);
    }

    private BufferedImage withHiddenLeadingCell(BufferedImage frame) {
        BufferedImage atlas = new BufferedImage(frameSize * 2, frameSize, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = atlas.createGraphics();
        graphics.setComposite(AlphaComposite.Clear);
        graphics.fillRect(0, 0, atlas.getWidth(), atlas.getHeight());
        graphics.setComposite(AlphaComposite.SrcOver);
        graphics.drawImage(frame, frameSize, 0, null);
        graphics.dispose();
        return atlas;
    }

    private void writePackMetadata(Path path) throws IOException {
        Files.createDirectories(path.getParent());
        String metadata = "{\"pack\":{\"description\":\"SinnerChat animated glyphs\",\"min_format\":[97,1],\"max_format\":[97,1]}}";
        Files.writeString(path, metadata, StandardCharsets.UTF_8);
    }

    private void writeShader(Path path, Map<String, List<Integer>> chatColors,
                             Map<String, SpatialGif.Encoded> spatialColors) throws IOException {
        StringBuilder frameCounts = new StringBuilder();
        StringBuilder glyphFrameCounts = new StringBuilder();
        StringBuilder colorCases = new StringBuilder();
        chatColors.values().stream().map(List::size).filter(size -> size > 1).distinct()
            .forEach(size -> glyphFrameCounts.append("    if (frameCount == ").append(size).append(") return true;\n"));
        int paletteId = 0;
        for (List<Integer> palette : chatColors.values()) {
            frameCounts.append("    if (paletteIndex == ").append(paletteId).append(") return ")
                .append(palette.size()).append(";\n");
            colorCases.append("    if (paletteIndex == ").append(paletteId).append(") {\n")
                .append("        switch (frameIndex) {\n");
            for (int frameIndex = 0; frameIndex < palette.size(); frameIndex++) {
                colorCases.append("            case ").append(frameIndex).append(": return ")
                    .append(glslColor(palette.get(frameIndex))).append(";\n");
            }
            colorCases.append("        }\n    }\n");
            paletteId++;
        }
        try (InputStream input = plugin.getResource("pack-assets/text.fsh")) {
            if (input == null) {
                throw new IOException("Missing SinnerChat 26.3 text shader template.");
            }
            String shader = new String(input.readAllBytes(), StandardCharsets.UTF_8)
                .replace("${FRAME_TIME_TICKS}", Integer.toString(frameTimeTicks))
                .replace("${ANIMATED_GLYPH_FRAME_COUNTS}", glyphFrameCounts)
                .replace("${ANIMATED_COLOR_FRAME_COUNTS}", frameCounts)
                .replace("${ANIMATED_COLOR_CASES}", colorCases)
                .replace("${SPATIAL_GIF_SHADER}", spatialShader(spatialColors));
            Files.createDirectories(path.getParent());
            Files.writeString(path, shader, StandardCharsets.UTF_8);
        }
    }

    private String spatialShader(Map<String, SpatialGif.Encoded> colors) {
        if (colors.isEmpty()) {
            return "int spatialFrameCount(int id) { return 0; }\nvec4 spatialGifColor(int id) { return vec4(0.0); }";
        }
        StringBuilder data = new StringBuilder();
        StringBuilder cases = new StringBuilder();
        StringBuilder counts = new StringBuilder();
        StringBuilder metadata = new StringBuilder();
        SpatialGif.Encoded first = colors.values().iterator().next();
        int width = first.width();
        int height = first.height();
        int id = 0, offset = 0;
        for (SpatialGif.Encoded gif : colors.values()) {
            if (gif.width() != width || gif.height() != height) {
                throw new IllegalArgumentException("Spatial GIF dimensions must match within a resource pack.");
            }
            counts.append("    if (id == ").append(id).append(") return ").append(gif.frameCount()).append(";\n");
            metadata.append("    if (id == ").append(id).append(") { offset = ").append(offset)
                .append("; frames = ").append(gif.frameCount()).append("; ticks = ").append(gif.frameTicks()).append("; }\n");
            cases.append("    if (id == ").append(id).append(") {\n")
                .append("        switch (color) {\n");
            for (int i = 0; i < gif.palette().length; i++) {
                cases.append("            case ").append(i + 1).append(": return vec4(")
                    .append(glslColor(gif.palette()[i])).append(", 1.0);\n");
            }
            cases.append("        }\n        return vec4(0.0);\n    }\n");
            for (int value : gif.pixels()) {
                if (!data.isEmpty()) {
                    data.append(',');
                }
                data.append(String.format(Locale.ROOT, "0x%08xu", value));
            }
            offset += gif.pixels().length;
            id++;
        }
        return "const uint spatialData[" + offset + "] = uint[](" + data + ");\n"
            + "int spatialFrameCount(int id) {\n" + counts + "    return 0;\n}\n"
            + "vec4 spatialGifColor(int id) {\n"
            + "    vec2 scale = max(ScreenSize * vec2(abs(ProjMat[0][0]), abs(ProjMat[1][1])) * 0.5, vec2(0.001));\n"
            + "    vec2 pos = gl_FragCoord.xy / scale;\n"
            + "    int x = int(floor(mod((pos.x - 2.0) / 320.0, 1.0) * " + width + ".0));\n"
            + "    int y = int(floor((1.0 - mod((pos.y - 40.0) / 36.0, 1.0)) * " + height + ".0));\n"
            + "    y = clamp(y, 0, " + (height - 1) + ");\n"
            + "    int offset = 0, frames = 1, ticks = 1;\n" + metadata
            + "    int frame = int(mod(floor(GameTime * 24000.0 / float(ticks)), float(frames)));\n"
            + "    int pixel = frame * " + (width * height) + " + y * " + width + " + x;\n"
            + "    uint packed = spatialData[offset + pixel / 8];\n"
            + "    int color = int((packed >> uint((pixel % 8) * 4)) & 15u);\n"
            + cases + "    return vec4(0.0);\n}\n";
    }

    private String glslColor(int rgb) {
        return String.format(Locale.ROOT, "vec3(%.6f, %.6f, %.6f)",
            ((rgb >>> 16) & 0xFF) / 255.0,
            ((rgb >>> 8) & 0xFF) / 255.0,
            (rgb & 0xFF) / 255.0);
    }

    private String zipPack() throws IOException {
        Files.createDirectories(archivePath.getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archivePath))) {
            try (var paths = Files.walk(generatedDirectory)) {
                for (Path path : paths.filter(Files::isRegularFile).toList()) {
                    String entryName = generatedDirectory.relativize(path).toString().replace('\\', '/');
                    zip.putNextEntry(new ZipEntry(entryName));
                    Files.copy(path, zip);
                    zip.closeEntry();
                }
            }
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(archivePath));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-1 is unavailable", exception);
        }
    }

    private BufferedImage copyImage(BufferedImage source) {
        BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = copy.createGraphics();
        graphics.drawImage(source, 0, 0, null);
        graphics.dispose();
        return copy;
    }

    private Node metadataRoot(IIOMetadata metadata, String format) throws IOException {
        if (metadata == null) {
            return null;
        }
        try {
            return metadata.getAsTree(format);
        } catch (IllegalArgumentException exception) {
            throw new IOException("Unsupported GIF metadata format: " + format, exception);
        }
    }

    private Node findNode(Node parent, String name) {
        if (parent == null) {
            return null;
        }
        if (parent.getNodeName().equals(name)) {
            return parent;
        }
        for (Node child = parent.getFirstChild(); child != null; child = child.getNextSibling()) {
            Node match = findNode(child, name);
            if (match != null) {
                return match;
            }
        }
        return null;
    }

    private int intAttribute(Node node, String name, int fallback) {
        String value = stringAttribute(node, name, null);
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private String stringAttribute(Node node, String name, String fallback) {
        if (node == null) {
            return fallback;
        }
        NamedNodeMap attributes = node.getAttributes();
        Node value = attributes == null ? null : attributes.getNamedItem(name);
        return value == null ? fallback : value.getNodeValue();
    }

    private int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private String normalizeName(String filename) {
        String base = filename.replaceFirst("(?i)\\.gif$", "").toLowerCase(Locale.ROOT);
        return base.replaceAll("[^a-z0-9_-]", "_");
    }

    private String jsonEscape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (var paths = Files.walk(path)) {
            for (Path entry : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(entry);
            }
        }
    }

    private String sha1(Path path) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(path)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-1 is not available", exception);
        }
    }

    private void createZip() throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archivePath)); var paths = Files.walk(generatedDirectory)) {
            for (Path file : paths.filter(Files::isRegularFile).toList()) {
                String relative = generatedDirectory.relativize(file).toString().replace('\\', '/');
                zip.putNextEntry(new ZipEntry(relative));
                Files.copy(file, zip);
                zip.closeEntry();
            }
        }
    }

    private record GifFrame(BufferedImage image, long durationMillis) {}
    private record GifAnimation(String name, List<GifFrame> frames) {}
    private record SpatialConfig(String gif, Integer background) {}
    private record FontProvider(String texture, int codePoint, int height, int ascent) {}
    private record AnimatedGlyph(String name, List<Integer> codePoints, boolean animated, int size) {
        private Component toComponent(Key font, Key spacerFont) {
            Component text = Component.empty();
            for (int index = 0; index < codePoints.size(); index++) {
                Component frame = Component.text(new String(Character.toChars(codePoints.get(index))))
                    .font(font);
                if (animated) {
                    int marker = (254 << 16) | (codePoints.size() << 8) | index;
                    frame = frame.color(TextColor.color(marker)).shadowColor(ShadowColor.none());
                } else {
                    frame = frame.color(TextColor.color(0xFFFFFF));
                }
                text = text.append(frame);
                if (animated && index < codePoints.size() - 1) {
                    int marker = (254 << 16) | (codePoints.size() << 8) | index;
                    int spacerCodePoint = SPACER_CODE_POINT;
                    text = text.append(Component.text(new String(Character.toChars(spacerCodePoint)))
                        .font(spacerFont)
                        .color(TextColor.color(marker)));
                }
            }
            return text;
        }
    }
    public record PackResult(int gifCount, int frameCount, Path archive, String sha1) {}
}