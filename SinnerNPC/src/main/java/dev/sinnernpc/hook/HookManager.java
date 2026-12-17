package dev.sinnernpc.hook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class HookManager {
    private final Map<String, Hook> hooks = new LinkedHashMap<>();

    public void register(Hook hook) {
        Objects.requireNonNull(hook, "hook");
        if (hooks.containsKey(hook.name())) {
            throw new IllegalArgumentException("Duplicate hook: " + hook.name());
        }
        hook.enable();
        hooks.put(hook.name(), hook);
    }

    public Hook get(String name) {
        return hooks.get(name);
    }

    public void unregister(String name) {
        Hook hook = hooks.remove(name);
        if (hook != null) {
            hook.disable();
        }
    }

    public void disableAll() {
        var enabled = new ArrayList<>(hooks.values());
        for (int i = enabled.size() - 1; i >= 0; i--) {
            enabled.get(i).disable();
        }
        hooks.clear();
    }
}
