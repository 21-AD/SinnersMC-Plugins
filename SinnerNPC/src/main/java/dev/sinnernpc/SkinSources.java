package dev.sinnernpc;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.Iterator;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

final class SkinSources {
    private SkinSources() {
    }

    static UUID playerUuid(String source) {
        if (!source.matches("(?i)[0-9a-f]{32}|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            return null;
        }

        String compact = source.replace("-", "");
        return UUID.fromString(compact.substring(0, 8) + "-" + compact.substring(8, 12) + "-"
                + compact.substring(12, 16) + "-" + compact.substring(16, 20) + "-" + compact.substring(20));
    }

    static boolean validSignedSkin(String value, String signature) {
        if (value.isBlank() || signature.isBlank()) {
            return false;
        }
        try {
            return Base64.getDecoder().decode(value).length > 0
                    && Base64.getDecoder().decode(signature).length > 0;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    static String profileId(String source) {
        if (NpcDefinition.validSkinName(source) || playerUuid(source) != null) {
            return source;
        }
        try {
            URI uri = new URI(source);
            if (!"https".equalsIgnoreCase(uri.getScheme())
                    || !("namemc.com".equalsIgnoreCase(uri.getHost())
                    || "www.namemc.com".equalsIgnoreCase(uri.getHost()))
                    || uri.getUserInfo() != null || uri.getPort() != -1) {
                return null;
            }
            String[] parts = uri.getPath().split("/");
            return parts.length == 3 && parts[1].equals("profile")
                    && (NpcDefinition.validSkinName(parts[2]) || playerUuid(parts[2]) != null)
                    ? parts[2] : null;
        } catch (URISyntaxException exception) {
            return null;
        }
    }

    static String prepareFile(Path dataFolder, String filename) throws IOException {
        if (!filename.matches("[a-z0-9_-]{1,64}\\.png")) {
            throw new IllegalArgumentException("Invalid filename");
        }
        Path source = dataFolder.resolve("skins").resolve(filename);
        if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS) || Files.size(source) > 1024 * 1024) {
            throw new IOException("Skin file is missing, is a link, or exceeds 1 MiB: " + source);
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(source.toFile())) {
            if (input == null) {
                throw new IOException("Cannot read skin file: " + source);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("Not a PNG image: " + source);
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                if (!reader.getFormatName().equalsIgnoreCase("png")
                        || reader.getWidth(0) != 64 || reader.getHeight(0) != 64) {
                    throw new IOException("Skin must be a 64x64 PNG: " + source);
                }
                reader.read(0);
            } finally {
                reader.dispose();
            }
        }
        Path assets = dataFolder.resolve("resource-pack").resolve("assets").resolve("sinnernpc")
                .resolve("textures").resolve("entity").resolve("npcskins");
        Files.createDirectories(assets);
        Files.copy(source, assets.resolve(filename), StandardCopyOption.REPLACE_EXISTING);
        return filename.substring(0, filename.length() - 4);
    }
}
