package github.mrornithorynque.bmh.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.serialization.MapCodec;

import github.mrornithorynque.bmh.client.AmuletCompass;

import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperties;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;

/**
 * Registers the numeric item model property "bmh:north" (client/AmuletCompass), the needle of the Navigator's Amulet.
 * Vanilla fills this client registry once, in ClientBootstrap, before any item model loads, and freezes it right
 * after. No loader patches this class, so one mixin covers the three loaders. Client list.
 */
@Mixin(RangeSelectItemModelProperties.class)
public abstract class M_RangeSelectPropertiesMixin {

    @Inject(method = "bootstrap(Lnet/minecraft/core/WritableRegistry;)V", at = @At("TAIL"))
    private static void bmh$registerAmuletNeedle(WritableRegistry<MapCodec<? extends RangeSelectItemModelProperty>> registry,
            CallbackInfo ci) {

        Registry.register(registry, AmuletCompass.ID, AmuletCompass.MAP_CODEC);
    }
}
