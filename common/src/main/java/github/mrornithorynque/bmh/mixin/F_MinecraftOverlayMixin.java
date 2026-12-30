package github.mrornithorynque.bmh.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import github.mrornithorynque.bmh.client.journey.JourneyCinematic;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Overlay;

/**
 * Sends a held respawn request when another overlay (a resource reload) takes the place of the journey. The overlay
 * was in Minecraft until 26.1, now it is in Gui. The class keeps its old name because the mixin config lists it by name.
 */
@Mixin(Gui.class)
public abstract class F_MinecraftOverlayMixin {

    @Inject(method = "setOverlay(Lnet/minecraft/client/gui/screens/Overlay;)V", at = @At("HEAD"))
    private void bmh$journeyReplaced(Overlay overlay, CallbackInfo ci) {

        JourneyCinematic.onOverlayChange(overlay);
    }
}
