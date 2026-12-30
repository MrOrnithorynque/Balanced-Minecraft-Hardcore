package github.mrornithorynque.bmh.neoforge;

import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import github.mrornithorynque.bmh.BalancedMcHardcore;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

@Mod(BalancedMcHardcore.MODID)
public class BalancedMcHardcoreNeoForge {

    private static final Logger LOGGER = LogUtils.getLogger();

    public BalancedMcHardcoreNeoForge(IEventBus modEventBus, ModContainer container) {

        LOGGER.info("[BalancedMcHardcoreMain] Loading...");

        // NeoForge 26.3 renames COMMON to LOCAL. The file keeps its old name, so a player keeps their settings.
        container.registerConfig(ModConfig.Type.LOCAL, NeoForgeConfig.SPEC, "bmh-common.toml");

        BalancedMcHardcore.init();
        NeoForgePlatformHelper.registerAll(modEventBus);

        NeoForge.EVENT_BUS.register(NeoForgeEvents.class);

        // The config screen needs the client classes: never touch them on a dedicated server.
        if (FMLEnvironment.getDist().isClient()) {
            NeoForgeClientEvents.registerConfigScreen(container);
        }

        LOGGER.info("[BalancedMcHardcoreMain] Setup complete.");
    }
}
