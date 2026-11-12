package dev.sinnerchat;

import dev.sinnerchat.animation.AnimatedGlyphService;
import dev.sinnerchat.api.ChatHookManager;
import dev.sinnerchat.api.ChatTransport;
import dev.sinnerchat.api.CurrencyPayment;
import dev.sinnerchat.api.LocalChatTransport;
import dev.sinnerchat.api.SinnerChatHook;
import dev.sinnerchat.api.SinnerChatMessageEvent;
import dev.sinnerchat.chat.SinnerChatCommand;
import dev.sinnerchat.chat.ChatGradientCommand;
import dev.sinnerchat.chat.DefaultChatListener;
import dev.sinnerchat.chat.MiniMessageChatFormatter;
import dev.sinnerchat.integration.BetterGuiHook;
import dev.sinnerchat.integration.PlaceholderApiHook;
import dev.sinnerchat.integration.VaultCurrencyHook;
import dev.sinnerchat.profile.ChatProfileStore;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

public final class SinnerChatPlugin extends JavaPlugin {
    private MiniMessageChatFormatter formatter;
    private ChatProfileStore profiles;
    private ChatHookManager hooks;
    private AnimatedGlyphService animatedGlyphs;
    private BetterGuiHook betterGuiHook;
    private VaultCurrencyHook vaultCurrencyHook;
    private final Set<String> loadedHookNames = new HashSet<>();
    private LocalChatTransport localTransport;
    private boolean missingTransportWarned;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        ensureBundledEmberColor();
        profiles = new ChatProfileStore(this);
        profiles.load();
        animatedGlyphs = new AnimatedGlyphService(this);
        try {
            animatedGlyphs.initialize();
        } catch (IOException exception) {
            getLogger().severe("Unable to generate animated chat glyphs: " + exception.getMessage());
        }
        animatedGlyphs.validateChatColorReferences();
        if (!animatedGlyphs.names().isEmpty() && getConfig().getString("resource-pack.url", "").isBlank()) {
            getLogger().warning("Animated glyphs are ready, but resource-pack.url is empty. Host plugins/SinnerChat/resource-pack.zip over HTTPS to send the required pack to players.");
        }
        formatter = new MiniMessageChatFormatter(this);
        hooks = new ChatHookManager(this);

        if (getConfig().getBoolean("integrations.placeholderapi", true)
            && getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            registerHook(new PlaceholderApiHook(this));
        }
        if (getServer().getPluginManager().isPluginEnabled("BetterGUI")) {
            betterGuiHook = new BetterGuiHook();
            registerHook(betterGuiHook);
        }

        localTransport = new LocalChatTransport();
        getServer().getServicesManager().register(ChatTransport.class, localTransport, this, ServicePriority.Low);
        getServer().getServicesManager().getRegistrations(SinnerChatHook.class)
            .forEach(registration -> registerHook(registration.getProvider()));

        getServer().getPluginManager().registerEvents(new DefaultChatListener(this), this);
        SinnerChatCommand chatCommand = new SinnerChatCommand(this);
        getCommand("sinnerchat").setExecutor(chatCommand);
        getCommand("sinnerchat").setTabCompleter(chatCommand);
        getCommand("chatcolor").setExecutor(chatCommand);
        getCommand("chatcolor").setTabCompleter(chatCommand);
        ChatGradientCommand gradientCommand = new ChatGradientCommand(this);
        getCommand("chatgradient").setExecutor(gradientCommand);
        getCommand("chatgradient").setTabCompleter(gradientCommand);
        getLogger().info("SinnerChat enabled with local chat transport.");
    }

    private void ensureBundledEmberColor() {
        String path = "chat-colors.ember";
        boolean changed = false;
        if (getConfig().getConfigurationSection(path) == null) {
            getConfig().set(path + ".display-name", "&6Ember");
            getConfig().set(path + ".gif", "ember");
            getConfig().set(path + ".cost-credits", 0);
            getConfig().set(path + ".cost-coins", 0);
            changed = true;
        }

        String defaultColor = getConfig().getString("chat.default-color", "white");
        if (defaultColor == null || defaultColor.isBlank() || defaultColor.equalsIgnoreCase("white")) {
            getConfig().set("chat.default-color", "ember");
            changed = true;
        }
        if (changed) {
            saveConfig();
        }
    }

    @Override
    public void onDisable() {
        profiles.save();
        hooks.unregisterAll();
        getServer().getServicesManager().unregister(ChatTransport.class, localTransport);
    }

    public MiniMessageChatFormatter formatter() {
        return formatter;
    }

    public ChatProfileStore profiles() {
        return profiles;
    }

    public boolean openChatColorMenu(Player player) {
        return betterGuiHook != null && betterGuiHook.openFor(player);
    }

    public void refreshBetterGuiColorMenu() {
        if (betterGuiHook != null) {
            betterGuiHook.refreshMenu();
        }
    }

    public CurrencyPayment currencyPayment(boolean coins) {
        if (!getServer().getPluginManager().isPluginEnabled("Vault")
            || !getServer().getPluginManager().isPluginEnabled("SinnerCred")) {
            return null;
        }
        if (vaultCurrencyHook == null) {
            vaultCurrencyHook = new VaultCurrencyHook(this);
            registerHook(vaultCurrencyHook);
        }
        return vaultCurrencyHook.find(coins);
    }

    public AnimatedGlyphService animatedGlyphs() {
        return animatedGlyphs;
    }

    public ChatHookManager hooks() {
        syncExternalHooks();
        return hooks;
    }

    public void broadcast(Player sender, String rawMessage, Component message) {
        syncExternalHooks();
        SinnerChatMessageEvent event = new SinnerChatMessageEvent(sender, rawMessage, message);
        getServer().getPluginManager().callEvent(event);
        if (event.isCancelled()) {
            return;
        }

        Component decorated = hooks.decorate(sender, event.getMessage());
        selectTransport().broadcast(sender, decorated);
    }

    private ChatTransport selectTransport() {
        String selectedName = getConfig().getString("integrations.transport", "local");
        if (selectedName == null || selectedName.equalsIgnoreCase("local")) {
            return localTransport;
        }
        for (RegisteredServiceProvider<ChatTransport> registration : getServer().getServicesManager().getRegistrations(ChatTransport.class)) {
            ChatTransport transport = registration.getProvider();
            if (transport != localTransport && transport.name().equalsIgnoreCase(selectedName)) {
                missingTransportWarned = false;
                return transport;
            }
        }
        if (!missingTransportWarned) {
            getLogger().warning("Chat transport '" + selectedName + "' is not registered; using local chat.");
            missingTransportWarned = true;
        }
        return localTransport;
    }

    private void syncExternalHooks() {
        getServer().getServicesManager().getRegistrations(SinnerChatHook.class)
            .forEach(registration -> registerHook(registration.getProvider()));
    }

    private void registerHook(SinnerChatHook hook) {
        String key = hook.name().toLowerCase();
        if (loadedHookNames.add(key)) {
            hooks.register(hook);
        }
    }

    public boolean sendResourcePack(Player player) {
        String url = getConfig().getString("resource-pack.url", "").trim();
        if (url.isEmpty()) {
            return false;
        }
        String sha1 = getConfig().getString("resource-pack.sha1", "").trim();
        boolean required = getConfig().getBoolean("resource-pack.required", false);
        Component prompt = formatter.deserialize(getConfig().getString("resource-pack.prompt", "SinnerChat custom assets"));
        player.setResourcePack(url, sha1, required, prompt);
        return true;
    }

    public String formatCredits(double amount) {
        int decimals = Math.max(0, Math.min(4, getConfig().getInt("currency.decimals", 2)));
        return String.format(java.util.Locale.ROOT, "%1$." + decimals + "f", amount);
    }

    public void refreshResourcePackForOnlinePlayers() {
        for (Player player : getServer().getOnlinePlayers()) {
            sendResourcePack(player);
        }
    }
}