package net.peregrine.client.core;

import com.mojang.blaze3d.platform.IconSet;
import com.mojang.blaze3d.platform.Window;
import java.io.IOException;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;

/** Applies the bundled app icon to the standalone Minecraft window. */
public final class WindowBrand {
    private WindowBrand() {}

    public static void apply(Window window) {
        var directory = FabricLoader.getInstance().getModContainer("peregrine-client")
                .flatMap(mod -> mod.findPath("assets/peregrine-client/window-icon/icons/icon_128x128.png"))
                .map(path -> path.getParent().getParent());
        if (directory.isEmpty()) {
            return;
        }
        PackLocationInfo location = new PackLocationInfo("dart-client-icon", Component.literal("DART Client"),
                PackSource.BUILT_IN, Optional.empty());
        try (PathPackResources icons = new PathPackResources(location, directory.get())) {
            window.setIcon(icons, IconSet.RELEASE);
        } catch (IOException e) {
            System.out.println("[DART Client] Couldn't read the window icon: " + e.getMessage());
        }
    }
}
