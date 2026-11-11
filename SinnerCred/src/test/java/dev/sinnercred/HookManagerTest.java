package dev.sinnercred;

import dev.sinnercred.hook.Hook;
import dev.sinnercred.hook.HookManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HookManagerTest {
    @Test
    void registerAndUnregisterHook() {
        HookManager manager = new HookManager();
        Hook hook = new Hook() {
            @Override
            public String name() {
                return "demo";
            }
        };

        manager.register(hook);
        assertTrue(manager.isRegistered("demo"));

        manager.unregister("demo");
        assertFalse(manager.isRegistered("demo"));
    }
}
