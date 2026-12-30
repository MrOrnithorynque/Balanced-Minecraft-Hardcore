package github.mrornithorynque.bmh.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;

import github.mrornithorynque.bmh.client.RitualHandRenderer;
import github.mrornithorynque.bmh.items.DormantTotemOfEternityItem;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;

/**
 * In first person, the moon ritual draws the Dormant Totem raised in front of the eyes (client/RitualHandRenderer) in
 * place of vanilla's hand pose for its use animation. Vanilla, Forge and NeoForge all draw each hand through this
 * method. The class was ItemInHandRenderer until 26.1. The mixin keeps its old name because the config lists it by name.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class P_ItemInHandRitualMixin {

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void bmh$ritualHand(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state, float partialTick, float pitch,
            InteractionHand hand, float swing, ItemStack stack, float equip, PoseStack poseStack, SubmitNodeCollector collector,
            int light, CallbackInfo ci) {

        // The hands on the screen are always those of this client's player.
        LocalPlayer player = Minecraft.getInstance().player;

        if (player == null || !player.isUsingItem() || player.getUsedItemHand() != hand || !(stack.getItem() instanceof DormantTotemOfEternityItem)) {
            return;
        }

        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();

        RitualHandRenderer.render(player, stack, arm == HumanoidArm.RIGHT, partialTick, poseStack, collector);
        ci.cancel();
    }
}
