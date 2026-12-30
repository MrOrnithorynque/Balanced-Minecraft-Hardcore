package github.mrornithorynque.bmh.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

import github.mrornithorynque.bmh.handlers.AmuletPoints;
import github.mrornithorynque.bmh.handlers.HomecomingHandler;
import github.mrornithorynque.bmh.handlers.KeepItemAfterDeath;

import javax.annotation.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Gives every ServerPlayer the points of the Navigator's Amulet (see AmuletPoints), the record of an exile that has
 * not ended (see HomecomingHandler) and the Eternal Items that wait for the respawn (see KeepItemAfterDeath): saved
 * with the player, and carried over to the new player on death and when coming back from the End.
 */
@Mixin(ServerPlayer.class)
public abstract class C_ServerPlayerMixin implements AmuletPoints.Holder, HomecomingHandler.Holder,
        KeepItemAfterDeath.Holder {

    @Unique
    private List<AmuletPoints.Point> bmh$points = new ArrayList<>();

    @Unique
    @Nullable
    private HomecomingHandler.Record bmh$homecoming;

    @Unique
    private List<ItemStack> bmh$keptItems = new ArrayList<>();

    @Override
    public List<ItemStack> bmh$getKeptItems() {

        return this.bmh$keptItems;
    }

    @Override
    public void bmh$setKeptItems(List<ItemStack> items) {

        this.bmh$keptItems = new ArrayList<>(items);
    }

    @Override
    @Nullable
    public HomecomingHandler.Record bmh$getHomecoming() {

        return this.bmh$homecoming;
    }

    @Override
    public void bmh$setHomecoming(@Nullable HomecomingHandler.Record record) {

        this.bmh$homecoming = record;
    }

    @Override
    public List<AmuletPoints.Point> bmh$getPoints() {

        return this.bmh$points;
    }

    @Override
    public void bmh$setPoints(List<AmuletPoints.Point> points) {

        this.bmh$points = new ArrayList<>(points);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void bmh$savePoints(CompoundTag tag, CallbackInfo ci) {

        AmuletPoints.write(this.bmh$points, tag);
        HomecomingHandler.write(this.bmh$homecoming, tag);
        KeepItemAfterDeath.write(this.bmh$keptItems, tag, ((ServerPlayer) (Object) this).registryAccess());
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void bmh$loadPoints(CompoundTag tag, CallbackInfo ci) {

        this.bmh$points = AmuletPoints.read(tag);
        this.bmh$homecoming = HomecomingHandler.read(tag);
        this.bmh$keptItems = KeepItemAfterDeath.read(tag, ((ServerPlayer) (Object) this).registryAccess());
    }

    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void bmh$copyPoints(ServerPlayer oldPlayer, boolean alive, CallbackInfo ci) {

        this.bmh$points = new ArrayList<>(((AmuletPoints.Holder) oldPlayer).bmh$getPoints());
        this.bmh$homecoming = ((HomecomingHandler.Holder) oldPlayer).bmh$getHomecoming();
        this.bmh$keptItems = new ArrayList<>(((KeepItemAfterDeath.Holder) oldPlayer).bmh$getKeptItems());
    }
}
