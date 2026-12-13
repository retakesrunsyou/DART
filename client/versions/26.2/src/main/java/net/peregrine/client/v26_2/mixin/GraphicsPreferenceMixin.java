package net.peregrine.client.v26_2.mixin;

import net.minecraft.client.Options;
import net.minecraft.client.PreferredGraphicsApi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An options upgrade can reset the preferred API to default. Restore only
 * the explicit request for this launch, before Minecraft checks for a past
 * GPU crash. The game's own recovery and driver fallback still run as usual.
 */
@Mixin(Options.class)
abstract class GraphicsPreferenceMixin {
    @Shadow private PreferredGraphicsApi preferredGraphicsBackendFromStartup;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0)
    private void dart$restorePreference(CallbackInfo info) {
        PreferredGraphicsApi requested = switch (System.getProperty("dart.requestedGraphicsApi", "")) {
            case "vulkan" -> PreferredGraphicsApi.VULKAN;
            case "opengl" -> PreferredGraphicsApi.OPENGL;
            default -> null;
        };
        if (requested == null) return;
        var option = ((Options) (Object) this).preferredGraphicsBackend();
        if (option.get() != PreferredGraphicsApi.DEFAULT) return;
        option.set(requested);
        preferredGraphicsBackendFromStartup = requested;
    }
}
