package dev.sinnernpc.hook;

import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;

public interface ViewerSkins extends Hook {
    void showOwnSkin(Player viewer, Mannequin mannequin);

    void restoreSkin(Player viewer, Mannequin mannequin);
}
