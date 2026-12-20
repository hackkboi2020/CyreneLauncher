package orbis.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** The launcher's look and motion settings, kept in appearance.properties beside the other launcher files. */
final class Appearance {
    private Appearance() { }

    /** A theme: the hue that tints every surface, and its accent colours. */
    record Theme(String name, float hue, int accent, int accentHi, int accentDark, int spark) { }

    static final Theme[] THEMES = {
            new Theme("Midnight Blue", 222, 0xff2563eb, 0xff4d8dff, 0xff1e3a8a, 0xff6fe3ff),
            new Theme("Emerald", 160, 0xff059669, 0xff10b981, 0xff065f46, 0xffb4f5d6),
            new Theme("Sunset", 22, 0xffea580c, 0xfff97316, 0xff9a3412, 0xffffd08a),
            new Theme("Rose", 345, 0xffe11d48, 0xfffb4d70, 0xff9f1239, 0xffffb8cb),
            new Theme("Violet", 262, 0xff7c3aed, 0xff9d6bff, 0xff5b21b6, 0xffdcc0ff),
            new Theme("Ocean", 195, 0xff0891b2, 0xff22b8d8, 0xff155e75, 0xffa8f4ff)};
    static final String[] INTRO_MODES = {"Full", "Short", "Off"};

    static int theme, intro, customHue = 200;
    static boolean transitions = true, sway = true, quickExit = true;

    /** The six presets plus one made from a hue the player picks. */
    static final int THEME_COUNT = THEMES.length + 1;

    static Theme themeAt(int index) {
        if (index < THEMES.length) return THEMES[index];
        float h = customHue;
        return new Theme("Custom", h, hsl(h, 0.78f, 0.45f), hsl(h, 0.85f, 0.58f), hsl(h, 0.70f, 0.30f), hsl(h, 0.90f, 0.82f));
    }

    static Theme current() { return themeAt(theme); }

    /** Colours the interface in the chosen theme: accents and every surface (backgrounds, panels, bars, lines). */
    static void apply() {
        Theme t = current();
        Renderer.ACCENT = t.accent();
        Renderer.ACCENT_HI = t.accentHi();
        Renderer.ACCENT_DARK = t.accentDark();
        Renderer.SPARK = t.spark();
        float h = t.hue();
        Renderer.BACKGROUND = hsl(h, 0.38f, 0.065f);
        Renderer.BACKGROUND_TOP = hsl(h, 0.40f, 0.105f);
        Renderer.PANEL = hsl(h, 0.36f, 0.115f);
        Renderer.PANEL_HI = hsl(h, 0.36f, 0.175f);
        Renderer.BAR = hsl(h, 0.38f, 0.085f);
        Renderer.LINE = hsl(h, 0.28f, 0.21f);
        Renderer.CHIP = hsl(h, 0.30f, 0.20f);
        Renderer.DIM = hsl(h, 0.18f, 0.68f);
        Renderer.DARK = hsl(h, 0.40f, 0.04f);
        Renderer.SHADE = (0xc0 << 24) | (Renderer.DARK & 0xffffff);
    }

    /** An opaque colour from hue (degrees), saturation and lightness. */
    static int hsl(float hue, float saturation, float lightness) {
        float chroma = (1 - Math.abs(2 * lightness - 1)) * saturation;
        float h = (hue % 360 + 360) % 360 / 60f;
        float x = chroma * (1 - Math.abs(h % 2 - 1));
        float r = 0, g = 0, b = 0;
        if (h < 1) { r = chroma; g = x; }
        else if (h < 2) { r = x; g = chroma; }
        else if (h < 3) { g = chroma; b = x; }
        else if (h < 4) { g = x; b = chroma; }
        else if (h < 5) { r = x; b = chroma; }
        else { r = chroma; b = x; }
        float m = lightness - chroma / 2;
        return 0xff000000 | Math.round((r + m) * 255) << 16 | Math.round((g + m) * 255) << 8 | Math.round((b + m) * 255);
    }

    static void reset() {
        theme = 0;
        customHue = 200;
        intro = 0;
        transitions = true;
        sway = true;
        quickExit = true;
        apply();
    }

    static void load(Path home) {
        reset();
        Path file = home.resolve("appearance.properties");
        if (!Files.isRegularFile(file)) return;
        Properties values = new Properties();
        try (InputStream in = Files.newInputStream(file)) { values.load(in); }
        catch (IOException | IllegalArgumentException unreadable) { return; }
        theme = bounded(values.getProperty("theme"), THEME_COUNT);
        customHue = bounded(values.getProperty("hue"), 360);
        intro = bounded(values.getProperty("intro"), INTRO_MODES.length);
        transitions = !"false".equals(values.getProperty("transitions"));
        sway = !"false".equals(values.getProperty("sway"));
        quickExit = !"false".equals(values.getProperty("quickexit"));
        apply();
    }

    static void save(Path home) throws IOException {
        Properties values = new Properties();
        values.setProperty("theme", Integer.toString(theme));
        values.setProperty("hue", Integer.toString(customHue));
        values.setProperty("intro", Integer.toString(intro));
        values.setProperty("transitions", Boolean.toString(transitions));
        values.setProperty("sway", Boolean.toString(sway));
        values.setProperty("quickexit", Boolean.toString(quickExit));
        Files.createDirectories(home);
        Path temporary = Files.createTempFile(home, "appearance", ".tmp");
        try (OutputStream out = Files.newOutputStream(temporary)) {
            values.store(out, "Cyrene Launcher appearance");
        }
        Files.move(temporary, home.resolve("appearance.properties"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static int bounded(String value, int count) {
        try { return Math.floorMod(Integer.parseInt(value == null ? "0" : value.trim()), count); }
        catch (NumberFormatException bad) { return 0; }
    }
}
