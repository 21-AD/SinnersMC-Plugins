package dev.sinnernpc;

import dev.sinnernpc.hook.Hook;
import dev.sinnernpc.hook.HookManager;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class HookManagerTest {
    @Test
    void managesLifecycleAndRejectsDuplicateHooks() {
        HookManager manager = new HookManager();
        List<String> events = new ArrayList<>();
        Hook hook = new Hook() {
            public String name() { return "test"; }
            public boolean available() { return true; }
            public void enable() { events.add("enable"); }
            public void disable() { events.add("disable"); }
        };
        manager.register(hook);
        assertThrows(IllegalArgumentException.class, () -> manager.register(hook));
        manager.unregister("test");
        manager.disableAll();
        assertEquals(List.of("enable", "disable"), events);
    }
}
