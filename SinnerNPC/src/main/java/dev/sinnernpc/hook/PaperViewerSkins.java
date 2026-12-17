package dev.sinnernpc.hook;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;

/**
 * Paper 26.3 does not expose per-viewer entity metadata through its API.
 * Resolve the profile accessor from the running server rather than hard-coding
 * a protocol metadata index.
 */
public final class PaperViewerSkins implements ViewerSkins {
    private final Object profileAccessor;
    private final Method createValue;
    private final Method createResolved;
    private final Method playerProfile;
    private final Method playerHandle;
    private final Method profileHandle;
    private final Field connection;
    private final Method send;
    private final Constructor<?> packet;
    private boolean enabled;

    public PaperViewerSkins() throws ReflectiveOperationException {
        Class<?> mannequin = Class.forName("net.minecraft.world.entity.decoration.Mannequin");
        Class<?> accessor = Class.forName("net.minecraft.network.syncher.EntityDataAccessor");
        Class<?> dataValue = Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue");
        Class<?> nmsProfile = Class.forName("net.minecraft.world.item.component.ResolvableProfile");
        Class<?> gameProfile = Class.forName("com.mojang.authlib.GameProfile");
        Class<?> craftPlayer = Class.forName("org.bukkit.craftbukkit.entity.CraftPlayer");
        Class<?> serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer");
        Class<?> paperProfile = Class.forName("io.papermc.paper.datacomponent.item.PaperResolvableProfile");
        Class<?> packetType = Class.forName("net.minecraft.network.protocol.Packet");
        Class<?> listener = Class.forName("net.minecraft.server.network.ServerCommonPacketListenerImpl");
        Class<?> metadataPacket = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket");
        Field profile = mannequin.getDeclaredField("DATA_PROFILE");
        profile.setAccessible(true);
        profileAccessor = profile.get(null);
        createValue = dataValue.getMethod("create", accessor, Object.class);
        createResolved = nmsProfile.getMethod("createResolved", gameProfile);
        playerProfile = craftPlayer.getMethod("getProfile");
        playerHandle = craftPlayer.getMethod("getHandle");
        profileHandle = paperProfile.getMethod("getHandle");
        connection = serverPlayer.getField("connection");
        send = listener.getMethod("send", packetType);
        packet = metadataPacket.getConstructor(int.class, List.class);
    }

    @Override
    public String name() {
        return "PaperViewerSkins";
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

    @Override
    public void showOwnSkin(Player viewer, Mannequin mannequin) {
        try {
            sendProfile(viewer, mannequin, createResolved.invoke(null, playerProfile.invoke(viewer)));
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to send viewer skin metadata", exception);
        }
    }

    @Override
    public void restoreSkin(Player viewer, Mannequin mannequin) {
        try {
            sendProfile(viewer, mannequin, profileHandle.invoke(mannequin.getProfile()));
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to restore mannequin skin metadata", exception);
        }
    }

    private void sendProfile(Player viewer, Mannequin mannequin, Object profile) throws ReflectiveOperationException {
        if (!enabled) {
            throw new IllegalStateException("Viewer skin hook is unavailable");
        }
        Object value = createValue.invoke(null, profileAccessor, profile);
        Object metadata = packet.newInstance(mannequin.getEntityId(), List.of(value));
        Object playerConnection = connection.get(playerHandle.invoke(viewer));
        send.invoke(playerConnection, metadata);
    }
}
