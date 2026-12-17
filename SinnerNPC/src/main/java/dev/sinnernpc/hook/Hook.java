package dev.sinnernpc.hook;

public interface Hook {
    String name();

    boolean available();

    void enable();

    void disable();
}
