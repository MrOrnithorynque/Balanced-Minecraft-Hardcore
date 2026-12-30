package github.mrornithorynque.bmh.selftest;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;

/**
 * The text that a mock player got since the last read: action bar, title and chat. A read empties the channel, so a test
 * that needs two kinds of text reads them from one Inbox. A translatable text is "key", then "|arg" for each argument.
 */
final class Inbox {

    final List<String> overlays = new ArrayList<>();
    final List<String> titles = new ArrayList<>();
    final List<String> chats = new ArrayList<>();

    static Inbox read(ServerPlayer player) {
        Inbox inbox = new Inbox();
        for (Packet<?> packet : MockPlayers.sent(player)) {
            add(inbox.overlays, MockPlayers.overlayText(packet));
            add(inbox.titles, MockPlayers.titleText(packet));
            add(inbox.chats, MockPlayers.chatText(packet));
        }
        return inbox;
    }

    /** True when the action bar showed this key, with or without arguments. */
    boolean overlay(String key) {
        return overlays.stream().anyMatch(t -> t.equals(key) || t.startsWith(key + "|"));
    }

    /** The first title with this key, or null. */
    String title(String key) {
        return titles.stream().filter(t -> t.equals(key) || t.startsWith(key + "|")).findFirst().orElse(null);
    }

    private static void add(List<String> list, Component text) {
        if (text == null) return;
        if (text.getContents() instanceof TranslatableContents translatable) {
            StringBuilder line = new StringBuilder(translatable.getKey());
            for (Object arg : translatable.getArgs()) line.append('|').append(arg instanceof Component c ? c.getString() : arg);
            list.add(line.toString());
        } else {
            list.add(text.getString());
        }
    }
}
