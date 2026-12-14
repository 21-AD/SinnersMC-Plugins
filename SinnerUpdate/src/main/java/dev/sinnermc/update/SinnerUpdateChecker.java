package dev.sinnermc.update;

import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Properties;

public final class SinnerUpdateChecker {
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();

    private SinnerUpdateChecker() {
    }

    public static void check(JavaPlugin plugin) {
        Properties updateProperties = new Properties();
        try (InputStream resource = plugin.getClass().getClassLoader().getResourceAsStream("update.properties")) {
            if (resource == null) {
                plugin.getLogger().warning("GitHub update check is unavailable: update.properties is missing.");
                return;
            }
            updateProperties.load(resource);
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not read GitHub update settings: " + exception.getMessage());
            return;
        }

        URI versionUri;
        URI downloadUri;
        try {
            versionUri = URI.create(updateProperties.getProperty("version-url", ""));
            downloadUri = URI.create(updateProperties.getProperty("download-url", ""));
            if (!"https".equalsIgnoreCase(versionUri.getScheme())
                || !"https".equalsIgnoreCase(downloadUri.getScheme())) {
                throw new IllegalArgumentException("Update URLs must use HTTPS");
            }
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("GitHub update settings are invalid: " + exception.getMessage());
            return;
        }

        String currentVersion = plugin.getPluginMeta().getVersion();
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin,
            () -> checkRemoteVersion(plugin, versionUri, downloadUri, currentVersion));
    }

    private static void checkRemoteVersion(JavaPlugin plugin, URI versionUri, URI downloadUri, String currentVersion) {
        HttpRequest request = HttpRequest.newBuilder(versionUri)
            .timeout(Duration.ofSeconds(10))
            .header("User-Agent", "SinnersMC-Update-Checker")
            .header("Cache-Control", "no-cache")
            .GET()
            .build();
        try {
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                plugin.getLogger().warning("GitHub version check failed with HTTP " + response.statusCode()
                    + " for " + versionUri);
                return;
            }
            String latestVersion = response.body().trim();
            int comparison = compareVersions(latestVersion, currentVersion);
            if (comparison > 0) {
                plugin.getLogger().warning(plugin.getName() + " update available: " + currentVersion + " -> "
                    + latestVersion + ". Download: " + downloadUri);
            } else if (comparison < 0) {
                plugin.getLogger().warning("GitHub lists " + plugin.getName() + " " + latestVersion
                    + ", older than the installed version " + currentVersion + ".");
            } else {
                plugin.getLogger().info(plugin.getName() + " is up to date (v" + currentVersion + ").");
            }
        } catch (IOException exception) {
            plugin.getLogger().warning("GitHub version check failed: " + exception.getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            plugin.getLogger().warning("GitHub version check was interrupted.");
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("GitHub returned an invalid version for " + plugin.getName() + ": "
                + exception.getMessage());
        }
    }

    public static boolean isNewerVersion(String latestVersion, String currentVersion) {
        return compareVersions(latestVersion, currentVersion) > 0;
    }

    private static int compareVersions(String first, String second) {
        int[] firstParts = parseVersion(first);
        int[] secondParts = parseVersion(second);
        for (int index = 0; index < firstParts.length; index++) {
            int comparison = Integer.compare(firstParts[index], secondParts[index]);
            if (comparison != 0) {
                return comparison;
            }
        }
        return 0;
    }

    private static int[] parseVersion(String version) {
        String[] parts = version.split("\\.", -1);
        if (parts.length != 3) {
            throw new IllegalArgumentException("Expected a major.minor.patch version");
        }
        try {
            return new int[] {
                Integer.parseInt(parts[0]),
                Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2])
            };
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Expected a numeric major.minor.patch version", exception);
        }
    }
}
