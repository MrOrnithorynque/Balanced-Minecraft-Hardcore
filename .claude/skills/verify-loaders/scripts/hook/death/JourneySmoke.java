package github.mrornithorynque.bmh.client;

import java.lang.reflect.Proxy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/**
 * THROWAWAY verification hook for the journey respawn, never committed. Only with BMH_JOURNEY_SMOKE=1 in a
 * singleplayer runClient: sets BMH's rules, kills the player, presses the death screen's Respawn button, logs every
 * position packet and saves a frame every 3 ticks until the cinematic ends, then quits. Lines start with [JOURNEY-SMOKE].
 * What differs between Minecraft versions is in ClientCompat, which death_client.sh copies from hook/compat/ (one file
 * per version) next to this one.
 */
public final class JourneySmoke {

    public static final boolean ENABLED = "1".equals(System.getenv("BMH_JOURNEY_SMOKE"));
    private static final String TIME = System.getenv().getOrDefault("BMH_JOURNEY_TIME", "1000");
    // With doImmediateRespawn there is no death screen: the frames start at the kill.
    private static final boolean IMMEDIATE = "1".equals(System.getenv("BMH_JOURNEY_IMMEDIATE"));
    // A resource reload during the fade puts a LoadingOverlay in the place of the journey.
    private static final boolean RELOAD = "1".equals(System.getenv("BMH_JOURNEY_RELOAD"));
    private static int ticks = -1;
    private static int pressTick = -1;
    private static int endTick = -1;
    private static int frame = 0;
    private static LocalPlayer deadPlayer;
    private static long pressMillis;

    private JourneySmoke() {
    }

    public static void tick(Minecraft mc) {
        if (!ENABLED || mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) {
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        ticks++;
        if (ticks == 0) {
            log("world joined at " + pos(mc.player) + " worldSpawn=" + ClientCompat.worldSpawn(mc));
            // Every BMH sound the client plays, with its time after the Respawn press.
            // A proxy, not a lambda: onPlaySound takes 2 arguments up to 1.20.2 and 3 from 1.20.3. Dev runs keep the name.
            mc.getSoundManager().addListener((SoundEventListener) Proxy.newProxyInstance(
                    SoundEventListener.class.getClassLoader(), new Class<?>[] { SoundEventListener.class }, (proxy, method, args) -> {
                        if ("onPlaySound".equals(method.getName()) && args[0] instanceof SoundInstance sound) {
                            String id = ClientCompat.soundName(sound);
                            // the namespace is bmh, or the path holds "amethyst" (the namespace never does)
                            if (id.startsWith("bmh:") || id.contains("amethyst")) {
                                log("sound " + id + " t+" + (System.currentTimeMillis() - pressMillis) + "ms");
                            }
                        }
                        return null;
                    }));
        } else if (ticks == 40) {
            run(server, "difficulty peaceful", ClientCompat.gamerule("doDaylightCycle", false),
                    ClientCompat.gamerule("doWeatherCycle", false), "weather clear", "time set " + TIME,
                    ClientCompat.gamerule("doImmediateRespawn", IMMEDIATE), ClientCompat.gamerule("randomDeathSpawnPoint", true),
                    ClientCompat.gamerule("displayTextOnRespawn", true), "gamemode survival @a");
        } else if (ticks == 100) {
            deadPlayer = mc.player;
            log("killing the player at " + pos(mc.player) + " immediate=" + IMMEDIATE);
            run(server, "kill @a");
            if (IMMEDIATE) {
                pressTick = ticks;
                pressMillis = System.currentTimeMillis();
            }
        } else if (ticks == 140 && !IMMEDIATE) {
            log("death screen open=" + (ClientCompat.screen(mc) instanceof DeathScreen) + " screen=" + name(ClientCompat.screen(mc)));
            shot(mc, "journey-0-death.png");
        } else if (ticks == 150 && !IMMEDIATE) {
            pressRespawn(mc);
            pressTick = ticks;
            pressMillis = System.currentTimeMillis();
        }

        if (RELOAD && pressTick >= 0 && ticks == pressTick + 4) {
            log("reloading resources, overlay=" + name(ClientCompat.overlay(mc)));
            mc.reloadResourcePacks();
        }

        if (pressTick >= 0 && endTick < 0 && ticks > pressTick) {
            int since = ticks - pressTick;
            if (since % 3 == 0) {
                shot(mc, String.format("journey-1-%03d.png", frame++));
            }
            if (since % 5 == 0 || since < 12) {
                log("t+" + (System.currentTimeMillis() - pressMillis) + "ms overlay=" + name(ClientCompat.overlay(mc)) + " screen="
                        + name(ClientCompat.screen(mc)) + " respawned=" + (mc.player != deadPlayer) + " pos=" + pos(mc.player)
                        + " tickCount=" + mc.player.tickCount + " paused=" + mc.isPaused() + " waiting=" + waiting());
            }
            if (since > 10 && ClientCompat.overlay(mc) == null && mc.player != deadPlayer) {
                endTick = ticks;
                log("overlay gone at t+" + (System.currentTimeMillis() - pressMillis) + "ms pos=" + pos(mc.player));
            }
            if (since > 900) {
                endTick = ticks;
                log("TIMEOUT waiting for the overlay to end");
            }
        }

        if (endTick >= 0) {
            if (ticks == endTick + 1 || ticks == endTick + 20) {
                shot(mc, "journey-2-after-" + (ticks - endTick) + ".png");
            }
            if (ticks == endTick + 39) {
                log("final respawned=" + (mc.player != deadPlayer) + " alive=" + mc.player.isAlive() + " screen="
                        + name(ClientCompat.screen(mc)) + " overlay=" + name(ClientCompat.overlay(mc)) + " pos=" + pos(mc.player));
            }
            if (ticks == endTick + 40) {
                log("stopping");
                mc.stop();
            }
        }
        if (ticks > 3000) {
            log("stopping (global timeout)");
            mc.stop();
        }
    }

    /** Called by the packet mixin after each position packet and respawn packet, on the render thread. */
    public static void packet(Minecraft mc, String what) {
        if (ENABLED && pressTick >= 0 && mc.player != null) {
            log(what + " t+" + (System.currentTimeMillis() - pressMillis) + "ms pos=" + pos(mc.player));
        }
    }

    // JourneyCinematic.waitingPlayer is private: read it by reflection.
    private static String waiting() {
        try {
            java.lang.reflect.Field f = Class.forName("github.mrornithorynque.bmh.client.journey.JourneyCinematic").getDeclaredField("waitingPlayer");
            f.setAccessible(true);
            Object ref = f.get(null);
            return String.valueOf(ref instanceof java.lang.ref.Reference<?> r ? r.get() != null : ref);
        } catch (ReflectiveOperationException e) {
            return "?" + e.getClass().getSimpleName();
        }
    }

    private static void pressRespawn(Minecraft mc) {
        if (!(ClientCompat.screen(mc) instanceof DeathScreen deathScreen)) {
            log("no death screen to press (screen=" + name(ClientCompat.screen(mc)) + ")");
            return;
        }
        for (GuiEventListener child : deathScreen.children()) {
            if (child instanceof Button button && button.getMessage().equals(Component.translatable("deathScreen.respawn"))) {
                log("pressing Respawn (active=" + button.active + ")");
                ClientCompat.press(button);
                log("after press: overlay=" + name(ClientCompat.overlay(mc)) + " button active=" + button.active);
                return;
            }
        }
        log("no Respawn button found");
    }

    private static void run(IntegratedServer server, String... commands) {
        server.execute(() -> {
            CommandSourceStack source = server.createCommandSourceStack().withSuppressedOutput();
            for (String command : commands) {
                server.getCommands().performPrefixedCommand(source, command);
            }
        });
    }

    private static void shot(Minecraft mc, String name) {
        ClientCompat.screenshot(mc, name, message -> log("screenshot " + name));
    }

    private static String pos(LocalPlayer player) {
        return Math.round(player.getX()) + "," + Math.round(player.getY()) + "," + Math.round(player.getZ());
    }

    private static String name(Object o) {
        return o == null ? "-" : o.getClass().getSimpleName();
    }

    private static void log(String message) {
        System.out.println("[JOURNEY-SMOKE] " + message);
    }
}
