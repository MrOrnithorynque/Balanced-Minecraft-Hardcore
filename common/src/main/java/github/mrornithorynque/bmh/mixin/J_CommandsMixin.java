package github.mrornithorynque.bmh.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.brigadier.CommandDispatcher;

import github.mrornithorynque.bmh.handlers.AmuletPointCommand;

import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/**
 * Registers BMH's commands (AmuletPointCommand) when the server builds its command tree. The three loaders
 * fire their own command events from the same method; one common mixin serves them all. From 26.4, Commands
 * takes a consumer that fills the dispatcher, so the hook is the method that registers the vanilla commands.
 */
@Mixin(Commands.class)
public abstract class J_CommandsMixin {

    @Inject(method = "registerVanillaCommands", at = @At("TAIL"))
    private static void bmh$registerCommands(CommandDispatcher<CommandSourceStack> dispatcher,
            Commands.CommandSelection selection, CommandBuildContext context, CallbackInfo ci) {

        AmuletPointCommand.register(dispatcher);
    }
}
