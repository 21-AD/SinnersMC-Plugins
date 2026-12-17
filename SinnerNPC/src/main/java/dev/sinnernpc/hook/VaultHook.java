package dev.sinnernpc.hook;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.plugin.ServicesManager;

public final class VaultHook implements Hook {
    private final ServicesManager services;
    private boolean enabled;

    public VaultHook(ServicesManager services) {
        this.services = services;
    }

    @Override
    public String name() {
        return "Vault";
    }

    @Override
    public boolean available() {
        return enabled;
    }

    @Override
    public void enable() {
        enabled = true;
    }

    @Override
    public void disable() {
        enabled = false;
    }

    public Economy economy() {
        return enabled ? services.load(Economy.class) : null;
    }

    public Permission permissions() {
        return enabled ? services.load(Permission.class) : null;
    }
}
