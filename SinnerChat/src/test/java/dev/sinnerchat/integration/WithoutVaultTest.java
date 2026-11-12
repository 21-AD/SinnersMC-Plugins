package dev.sinnerchat.integration;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

class WithoutVaultTest {
    @Test
    void mainPluginAndCommandsCanLinkWithoutVault() throws Exception {
        ClassLoader loader = new ClassLoader(getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                synchronized (getClassLoadingLock(name)) {
                    if (name.startsWith("net.milkbowl.vault.")) {
                        throw new ClassNotFoundException(name);
                    }
                    if (!name.startsWith("dev.sinnerchat.")) {
                        return super.loadClass(name, resolve);
                    }
                    Class<?> loaded = findLoadedClass(name);
                    if (loaded == null) {
                        String resource = name.replace('.', '/') + ".class";
                        try (InputStream stream = getParent().getResourceAsStream(resource)) {
                            if (stream == null) {
                                throw new ClassNotFoundException(name);
                            }
                            byte[] bytes = stream.readAllBytes();
                            loaded = defineClass(name, bytes, 0, bytes.length);
                        } catch (IOException exception) {
                            throw new ClassNotFoundException(name, exception);
                        }
                    }
                    if (resolve) {
                        resolveClass(loaded);
                    }
                    return loaded;
                }
            }
        };
        Class<?> plugin = Class.forName("dev.sinnerchat.SinnerChatPlugin", false, loader);
        Class<?> command = Class.forName("dev.sinnerchat.chat.SinnerChatCommand", false, loader);
        assertDoesNotThrow(plugin::getDeclaredMethods);
        assertDoesNotThrow(plugin::getDeclaredFields);
        assertDoesNotThrow(command::getDeclaredMethods);
    }
}
