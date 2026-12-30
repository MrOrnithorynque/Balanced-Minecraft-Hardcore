package github.mrornithorynque.bmh.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.item.ItemEntity;

import github.mrornithorynque.bmh.items.IEternalItem;

/**
 * An Eternal Item on the ground lasts: explosions, cactus and other damage do not destroy it, and it never despawns.
 * The void still removes it, and so does /kill.
 *
 * No loader has an event for item entity damage, and Fabric has none for the despawn: one mixin covers the three
 * loaders.
 */
@Mixin(ItemEntity.class)
public abstract class G_ItemEntityMixin {

    // Entity.hurt is split in two since 1.21.2: the server applies the damage, the client only predicts it.
    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void bmh$eternalItemIgnoresDamage(ServerLevel level, DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {

        if (((ItemEntity) (Object) this).getItem().getItem() instanceof IEternalItem) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "hurtClient", at = @At("HEAD"), cancellable = true)
    private void bmh$eternalItemIgnoresDamageOnClient(DamageSource source, CallbackInfoReturnable<Boolean> cir) {

        if (((ItemEntity) (Object) this).getItem().getItem() instanceof IEternalItem) {
            cir.setReturnValue(false);
        }
    }

    // Vanilla does not count the age of an item with an unlimited lifetime. The check runs every tick, because an
    // item entity can change its stack, and an item loaded from a save keeps its old age. Server only: the client
    // counts its own age to spin and bob the item, and the server does not send the age.
    @Inject(method = "tick", at = @At("HEAD"))
    private void bmh$eternalItemNeverDespawns(CallbackInfo ci) {

        ItemEntity itemEntity = (ItemEntity) (Object) this;

        // The fake item of /give starts at age 5999 and must disappear on its first tick. An unlimited lifetime
        // would leave it on the ground for ever, and nobody can pick it up.
        boolean fake = itemEntity.getAge() == 5999 && itemEntity.hasPickUpDelay();

        if (!itemEntity.level().isClientSide() && !fake && itemEntity.getItem().getItem() instanceof IEternalItem) {
            itemEntity.setUnlimitedLifetime();
        }
    }
}
