import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;

/**
 * Splits the BMH item pictures that start from a Minecraft picture, so that the Horizon package holds
 * no Minecraft picture. The Java mod keeps its full pictures in common/src/main/resources.
 * This tool compares each one with Minecraft's picture and writes to horizon/content/assets:
 * the pieces and the color pairs (minecraft/atlases/items.json), BMH's own pixels (bmh/textures/item) and the
 * moving pixels of the Totem of Eternity (bmh/textures/item/totem_of_eternity_shine.png) with their model.
 * The game of the player joins them at load time (horizon/sdk/src/recolor.rs).
 * Usage, from the repo root: java horizon/tools/Recolor.java <minecraft client jar>
 */
public class Recolor {
    /** The BMH picture, the Minecraft picture, then the pieces: x, y, width, height, and the place in ours. */
    static final String[][] PICTURES = {
        {"totem_of_eternity", "totem_of_undying", "0 0 16 16 0 0"},
        {"sleeping_totem", "totem_of_undying", "0 0 16 16 0 0"},
        {"dormant_totem", "totem_of_undying", "0 0 16 16 0 0"},
        {"eternal_bundle_filled", "yellow_bundle", "0 0 16 16 0 0"},
        // The head with most of the handle, then the end of the handle.
        {"eternal_pickaxe", "netherite_pickaxe", "0 2 15 13 1 0", "2 11 4 4 0 12"},
        // The handle.
        {"eternal_axe", "netherite_pickaxe", "2 6 10 9 0 7"},
        // The pommel, then the outline of the tip.
        {"eternal_sword", "netherite_sword", "0 13 3 3 0 13", "12 0 4 3 12 0"},
        {"eternal_sword_in_hand", "netherite_sword", "0 13 3 3 0 17", "12 0 4 3 16 0"},
    };
    static final int SIDE = 16;

    public static void main(String[] args) throws Exception {
        Path from = Path.of("common/src/main/resources/assets/bmh/textures/item");
        Path assets = Path.of("horizon/content/assets");
        Path item = assets.resolve("bmh/textures/item");
        Files.createDirectories(assets.resolve("minecraft/atlases"));
        List<String> sources = new ArrayList<>();
        try (ZipFile jar = new ZipFile(args[0])) {
            for (String[] line : PICTURES) {
                String name = line[0];
                List<String> pieces = List.of(line).subList(2, line.length);
                BufferedImage ours = ImageIO.read(from.resolve(name + ".png").toFile());
                BufferedImage game = ImageIO.read(jar.getInputStream(
                    jar.getEntry("assets/minecraft/textures/item/" + line[1] + ".png")));
                int side = ours.getWidth();
                BufferedImage base = place(game, pieces, side);
                Map<Integer, Integer> colors = colors(base, ours);
                BufferedImage own = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
                int count = 0;
                for (int y = 0; y < side; y++) {
                    for (int x = 0; x < side; x++) {
                        int color = ours.getRGB(x, y);
                        if (clear(color)) {
                            if (!clear(base.getRGB(x, y))) throw new Exception(name + " needs a clear pixel at " + x + "," + y);
                        } else if (!same(made(base, colors, x, y), color)) {
                            own.setRGB(x, y, color);
                            count++;
                        }
                    }
                }
                ImageIO.write(own, "png", item.resolve(name + ".png").toFile());
                System.out.println(name + ": " + colors.size() + " color pairs, " + count + " own pixels");
                if (ours.getHeight() > side) shine(ours, name, assets.resolve("bmh"));
                sources.add("""
                        {
                          "type": "bmh:recolor",
                          "sprite": "bmh:item/%s",
                          "base": "minecraft:item/%s",
                          "pieces": [%s],
                          "colors": {
                    %s
                          }
                        }""".formatted(name, line[1],
                    pieces.stream().map(piece -> '"' + piece + '"').collect(Collectors.joining(", ")),
                    colors.entrySet().stream()
                        .map(pair -> "        \"%06x\": \"%06x\"".formatted(pair.getKey(), pair.getValue()))
                        .collect(Collectors.joining(",\n"))));
            }
        }
        Files.writeString(assets.resolve("minecraft/atlases/items.json"),
            "{\n  \"sources\": [\n" + String.join(",\n", sources) + "\n  ]\n}\n");
    }

    static boolean clear(int color) {
        return color >>> 24 == 0;
    }

    /** True for the same color. One pixel of the Eternal Pickaxe has the opacity 254, which nobody can see. */
    static boolean same(int made, int color) {
        return (made & 0xffffff) == (color & 0xffffff) && (made >>> 24) - (color >>> 24) <= 1 && !clear(made);
    }

    /** The pieces of the Minecraft picture at their places, as `recolor` in the logic crate puts them. */
    static BufferedImage place(BufferedImage game, List<String> pieces, int side) {
        BufferedImage base = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB);
        for (String piece : pieces) {
            int[] n = Stream.of(piece.split(" ")).mapToInt(Integer::parseInt).toArray();
            for (int y = 0; y < n[3]; y++) {
                for (int x = 0; x < n[2]; x++) {
                    int color = game.getRGB(n[0] + x, n[1] + y);
                    if (!clear(color)) base.setRGB(n[4] + x, n[5] + y, color);
                }
            }
        }
        return base;
    }

    /** The pixel that the color pairs give. */
    static int made(BufferedImage base, Map<Integer, Integer> colors, int x, int y) {
        int color = base.getRGB(x, y);
        return color & 0xff000000 | colors.getOrDefault(color & 0xffffff, color & 0xffffff);
    }

    /**
     * For each Minecraft color, the BMH color that replaces it most often in the first frame.
     * A color that stays at one place or more is not in the list: the own pixels then never repeat
     * the pixel of Minecraft at the same place.
     */
    static Map<Integer, Integer> colors(BufferedImage base, BufferedImage ours) {
        Map<Integer, Map<Integer, Integer>> counts = new TreeMap<>();
        for (int y = 0; y < base.getHeight(); y++) {
            for (int x = 0; x < base.getWidth(); x++) {
                if (clear(base.getRGB(x, y))) continue;
                counts.computeIfAbsent(base.getRGB(x, y) & 0xffffff, color -> new TreeMap<>())
                    .merge(ours.getRGB(x, y) & 0xffffff, 1, Integer::sum);
            }
        }
        Map<Integer, Integer> colors = new TreeMap<>();
        counts.forEach((color, to) -> {
            if (!to.containsKey(color)) {
                colors.put(color, to.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey());
            }
        });
        return colors;
    }

    /**
     * Writes, for each frame, only the pixels that differ from the first frame, and the model that draws them.
     * The game does not animate a picture that it makes at load time, so this one is an ordinary animated file.
     */
    static void shine(BufferedImage ours, String name, Path assets) throws Exception {
        BufferedImage shine = new BufferedImage(SIDE, ours.getHeight(), BufferedImage.TYPE_INT_ARGB);
        boolean[] moving = new boolean[SIDE * SIDE];
        for (int y = 0; y < ours.getHeight(); y++) {
            for (int x = 0; x < SIDE; x++) {
                int color = ours.getRGB(x, y);
                if (color == ours.getRGB(x, y % SIDE)) continue;
                if (color >>> 24 != 255) throw new Exception("the shine needs a clear pixel at " + x + "," + y);
                shine.setRGB(x, y, color);
                moving[y % SIDE * SIDE + x] = true;
            }
        }
        ImageIO.write(shine, "png", assets.resolve("textures/item/" + name + "_shine.png").toFile());

        // A `layer1` of item/generated also gets side faces inside the totem, and they show as thin lines.
        // So the model lists the front, the back, and only the side faces that the full picture has.
        List<String> elements = new ArrayList<>();
        elements.add(element("0, 0, 7.51", "16, 16, 8.49",
            face("north", "16, 0, 0, 16") + ", " + face("south", "0, 0, 16, 16")));
        for (int y = 0; y < SIDE; y++) {
            for (int x = 0; x < SIDE; x++) {
                if (!moving[y * SIDE + x]) continue;
                int top = SIDE - y;
                String uv = "%s, %s, %s, %s".formatted(x + 0.01, y + 0.01, x + 0.99, y + 0.99);
                String turned = "%s, %s, %s, %s".formatted(x + 0.01, y + 0.99, x + 0.99, y + 0.01);
                if (edge(ours, x, y, 0, -1)) elements.add(side(x, top, x + 1, top, face("up", uv)));
                if (edge(ours, x, y, 0, 1)) elements.add(side(x, top - 1, x + 1, top - 1, face("down", uv)));
                if (edge(ours, x, y, -1, 0)) elements.add(side(x, top - 1, x, top, face("west", turned)));
                if (edge(ours, x, y, 1, 0)) elements.add(side(x + 1, top - 1, x + 1, top, face("east", turned)));
            }
        }
        System.out.println(name + "_shine: " + (elements.size() - 1) + " side faces");
        Files.writeString(assets.resolve("models/item/" + name + "_shine.json"), """
            {
              "parent": "minecraft:item/generated",
              "textures": {
                "particle": "bmh:item/%s",
                "shine": "bmh:item/%s_shine"
              },
              "elements": [
            %s
              ]
            }
            """.formatted(name, name, String.join(",\n", elements)));
    }

    /** True when some frame has this pixel and not the one next to it. */
    static boolean edge(BufferedImage ours, int x, int y, int dx, int dy) {
        int nx = x + dx, ny = y + dy;
        boolean outside = nx < 0 || ny < 0 || nx >= SIDE || ny >= SIDE;
        for (int top = 0; top < ours.getHeight(); top += SIDE) {
            if (!clear(ours.getRGB(x, top + y)) && (outside || clear(ours.getRGB(nx, top + ny)))) return true;
        }
        return false;
    }

    static String side(int x0, int y0, int x1, int y1, String face) {
        return element(x0 + ", " + y0 + ", 7.5", x1 + ", " + y1 + ", 8.5", face);
    }

    static String element(String from, String to, String faces) {
        return "    { \"from\": [%s], \"to\": [%s], \"faces\": { %s } }".formatted(from, to, faces);
    }

    static String face(String side, String uv) {
        return "\"%s\": { \"uv\": [%s], \"texture\": \"#shine\" }".formatted(side, uv);
    }
}
