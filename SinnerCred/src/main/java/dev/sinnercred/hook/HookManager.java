package dev.sinnercred.hook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

public final class HookManager {
    private final Map<String, Hook> hooks = new LinkedHashMap<>();

    public void register(Hook hook) {
        if (hook == null) {
            return;
        }
        hooks.put(hook.name(), hook);
        hook.onEnable();
    }

    public boolean isRegistered(String name) {
        return hooks.containsKey(name);
    }

    public Hook get(String name) {
        return hooks.get(name);
    }

    public void unregister(String name) {
        Hook hook = hooks.remove(name);
        if (hook != null) {
            hook.onDisable();
        }
    }

    public void unregisterAll() {
        for (String name : new ArrayList<>(hooks.keySet())) {
            unregister(name);
        }
    }
}
