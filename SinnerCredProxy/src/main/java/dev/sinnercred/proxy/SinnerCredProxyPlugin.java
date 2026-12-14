package dev.sinnercred.proxy;

import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.config.Configuration;
import net.md_5.bungee.config.ConfigurationProvider;
import net.md_5.bungee.config.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class SinnerCredProxyPlugin extends Plugin {
    @FunctionalInterface
    interface DatabaseTask<T> {
        T run() throws SQLException;
    }

    private ExecutorService databaseExecutor;
    private ProxyDatabase database;
    private int decimals;

    @Override
    public void onEnable() {
        try {
            File folder = getDataFolder();
            if (!folder.exists() && !folder.mkdirs()) {
                throw new IOException("Unable to create the SinnerCredProxy data folder.");
            }
            File file = new File(folder, "config.yml");
            if (!file.isFile()) {
                try (InputStream resource = getResourceAsStream("config.yml")) {
                    if (resource == null) {
                        throw new IOException("Missing default config.yml.");
                    }
                    Files.copy(resource, file.toPath());
                }
            }
            Configuration config = ConfigurationProvider.getProvider(YamlConfiguration.class).load(file);
            ProxySettings settings = ProxySettings.from(config);
            database = ProxyDatabase.open(settings);
            database.verify();
            decimals = settings.decimals();
            databaseExecutor = Executors.newSingleThreadExecutor(task -> {
                Thread thread = new Thread(task, "SinnerCredProxy-Database");
                thread.setDaemon(true);
                return thread;
            });
            getProxy().getPluginManager().registerCommand(this,
                new SinnerCredProxyCommand(this, database, settings));
            getLogger().info("SinnerCredProxy enabled; network economy commands are ready.");
        } catch (IOException | SQLException | IllegalArgumentException exception) {
            getLogger().log(Level.SEVERE,
                "SinnerCredProxy could not start. Check its MySQL config and ensure a Paper SinnerCred backend has initialized the shared database.",
                exception);
            throw new IllegalStateException("Unable to initialize SinnerCredProxy.", exception);
        }
    }

    @Override
    public void onDisable() {
        if (databaseExecutor != null) {
            databaseExecutor.shutdownNow();
        }
        getProxy().getPluginManager().unregisterCommands(this);
    }

    int decimals() {
        return decimals;
    }

    <T> void executeDatabaseTask(CommandSender sender, String description, DatabaseTask<T> task,
                                 Consumer<T> success) {
        try {
            databaseExecutor.execute(() -> {
                try {
                    success.accept(task.run());
                } catch (SQLException exception) {
                    getLogger().log(Level.SEVERE, "SinnerCredProxy database operation failed: " + description,
                        exception);
                    sender.sendMessage(new TextComponent(
                        "SinnerCredProxy could not complete that database request. Try again later."));
                }
            });
        } catch (RejectedExecutionException exception) {
            sender.sendMessage(new TextComponent("SinnerCredProxy is shutting down; try again later."));
        }
    }
}
