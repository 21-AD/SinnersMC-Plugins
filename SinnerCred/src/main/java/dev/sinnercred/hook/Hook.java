package dev.sinnercred.hook;

public interface Hook {
    String name();

    default void onEnable() {
    }

    default void onDisable() {
    }
}
