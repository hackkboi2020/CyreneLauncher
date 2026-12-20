package orbis.launcher;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** The Minecraft options the launcher offers to change, how each is shown and stepped, and the performance presets. */
final class GameOptions {
    private GameOptions() { }

    enum Kind { INT, CHOICE, BOOL, PERCENT, FOV }

    /**
     * One option. INT steps by {@code step} between min and max; CHOICE cycles {@code values} (shown as
     * {@code names}); PERCENT stores percent/{@code scale} (min and max are percent); FOV stores (degrees - 70) / 40.
     */
    record Option(String key, String label, Kind kind, int min, int max, int step, String[] values, String[] names,
                  String fallback, String hint, int scale) { }

    private static Option integer(String key, String label, int min, int max, String fallback, String hint) {
        return new Option(key, label, Kind.INT, min, max, 1, null, null, fallback, hint, 1);
    }

    private static Option choice(String key, String label, String[] values, String[] names, String fallback, String hint) {
        return new Option(key, label, Kind.CHOICE, 0, 0, 1, values, names, fallback, hint, 1);
    }

    private static Option bool(String key, String label, String fallback, String hint) {
        return new Option(key, label, Kind.BOOL, 0, 0, 1, null, null, fallback, hint, 1);
    }

    static final Option[] ALL = {
            integer("renderDistance", "Render distance", 2, 32, "12", "The biggest lever for lag: fewer chunks to draw."),
            integer("simulationDistance", "Simulation distance", 5, 32, "12", "How far away mobs and crops keep working."),
            choice("maxFps", "Max framerate", new String[]{"30", "60", "120", "144", "260"},
                    new String[]{"30", "60", "120", "144", "Unlimited"}, "120", "A steady 60 feels better than a stuttering 120."),
            bool("enableVsync", "VSync", "true", "Keeps frames in step with the display."),
            choice("graphicsMode", "Graphics", new String[]{"0", "1", "2"}, new String[]{"Fast", "Fancy", "Fabulous"}, "1",
                    "Fast is the lightest; Fabulous is the heaviest."),
            choice("particles", "Particles", new String[]{"0", "1", "2"}, new String[]{"All", "Decreased", "Minimal"}, "0",
                    "Fewer particles help in busy scenes."),
            new Option("entityDistanceScaling", "Entity distance", Kind.PERCENT, 50, 500, 25, null, null, "1.0",
                    "How far away mobs and items are drawn.", 100),
            integer("biomeBlendRadius", "Biome blend", 0, 7, "2", "Smooths colours between biomes; 0 is cheapest."),
            new Option("fov", "Field of view", Kind.FOV, 30, 110, 5, null, null, "0.0", "Degrees of the view.", 1),
            choice("guiScale", "Interface size", new String[]{"0", "1", "2", "3", "4"},
                    new String[]{"Auto", "1x", "2x", "3x", "4x"}, "0", "Menus and hotbar size."),
            new Option("mouseSensitivity", "Look sensitivity", Kind.PERCENT, 0, 200, 5, null, null, "0.5",
                    "How fast the camera turns.", 200),
            bool("bobView", "View bobbing", "true", "The gentle sway while walking."),
            bool("toggleSprint", "Toggle sprint", "false", "Tap to start sprinting instead of holding."),
            bool("toggleCrouch", "Toggle sneak", "false", "Tap to start sneaking instead of holding."),
            bool("autoJump", "Auto jump", "false", "Hop up single blocks automatically."),
    };

    private static double parse(String value, double fallback) {
        try { return Double.parseDouble(value.replace("\"", "").trim()); }
        catch (NumberFormatException bad) { return fallback; }
    }

    private static String number(double value) {
        String text = String.format(Locale.ROOT, "%.4f", value);
        text = text.replaceAll("0+$", "");
        return text.endsWith(".") ? text + "0" : text;
    }

    private static int index(String[] values, String value) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i;
        return -1;
    }

    /** What the player sees for a stored value (the option's default when the file has none). */
    static String display(Option option, String stored) {
        String value = stored == null ? option.fallback() : stored.replace("\"", "");
        return switch (option.kind()) {
            case BOOL -> "true".equals(value) ? "On" : "Off";
            case INT -> value;
            case CHOICE -> {
                int at = index(option.values(), value);
                yield at < 0 ? value : option.names()[at];
            }
            case PERCENT -> Math.round(parse(value, 0) * option.scale()) + "%";
            case FOV -> Math.round(70 + parse(value, 0) * 40) + "\u00b0";
        };
    }

    /** The stored value one step further (direction +1) or back (-1), within the option's limits; choices wrap around. */
    static String change(Option option, String stored, int direction) {
        String value = stored == null ? option.fallback() : stored.replace("\"", "");
        switch (option.kind()) {
            case BOOL:
                return "true".equals(value) ? "false" : "true";
            case INT: {
                int now = (int) Math.round(parse(value, parse(option.fallback(), option.min())));
                return Integer.toString(Math.max(option.min(), Math.min(option.max(), now + direction * option.step())));
            }
            case CHOICE: {
                int at = index(option.values(), value);
                int length = option.values().length;
                return option.values()[Math.floorMod((at < 0 ? 0 : at) + direction, length)];
            }
            case PERCENT: {
                long percent = Math.round(parse(value, parse(option.fallback(), 0)) * option.scale());
                percent = Math.max(option.min(), Math.min(option.max(), percent + (long) direction * option.step()));
                return number((double) percent / option.scale());
            }
            default: {
                long degrees = Math.round(70 + parse(value, 0) * 40);
                degrees = Math.max(option.min(), Math.min(option.max(), degrees + (long) direction * option.step()));
                return number((degrees - 70) / 40.0);
            }
        }
    }

    record Preset(String name, String description, Map<String, String> values) { }

    private static Map<String, String> values(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i + 1]);
        return map;
    }

    static final Preset[] PRESETS = {
            new Preset("Performance", "Smoothest on the console: short view, light graphics, few particles.",
                    values("renderDistance", "4", "simulationDistance", "5", "maxFps", "60", "enableVsync", "true",
                            "graphicsMode", "0", "particles", "2", "entityDistanceScaling", "0.5", "biomeBlendRadius", "0")),
            new Preset("Balanced", "A sensible middle: a medium view with normal graphics.",
                    values("renderDistance", "8", "simulationDistance", "8", "maxFps", "60", "enableVsync", "true",
                            "graphicsMode", "1", "particles", "1", "entityDistanceScaling", "1.0", "biomeBlendRadius", "2")),
            new Preset("Quality", "Prettiest: a long view and full particles, for when the game runs well.",
                    values("renderDistance", "12", "simulationDistance", "10", "maxFps", "120", "enableVsync", "true",
                            "graphicsMode", "1", "particles", "0", "entityDistanceScaling", "1.0", "biomeBlendRadius", "3")),
    };
}
