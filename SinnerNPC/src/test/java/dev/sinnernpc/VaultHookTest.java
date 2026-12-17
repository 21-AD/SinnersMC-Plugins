package dev.sinnernpc;

import dev.sinnernpc.hook.VaultHook;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.permission.Permission;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VaultHookTest {
    @Test
    void discoversProvidersIndependentlyAndReleasesOnDisable() {
        ServicesManager services = mock(ServicesManager.class);
        Economy economy = mock(Economy.class);
        when(services.load(Economy.class)).thenReturn(economy);
        VaultHook hook = new VaultHook(services);
        hook.enable();
        assertTrue(hook.available());
        assertSame(economy, hook.economy());
        assertNull(hook.permissions());
        Permission permission = mock(Permission.class);
        when(services.load(Permission.class)).thenReturn(permission);
        assertSame(permission, hook.permissions());
        hook.disable();
        assertFalse(hook.available());
        assertNull(hook.economy());
        assertNull(hook.permissions());
    }

    @Test
    void permissionProviderWorksWithoutEconomyProvider() {
        ServicesManager services = mock(ServicesManager.class);
        Permission permission = mock(Permission.class);
        when(services.load(Permission.class)).thenReturn(permission);
        VaultHook hook = new VaultHook(services);
        hook.enable();
        assertNull(hook.economy());
        assertSame(permission, hook.permissions());
    }
}
