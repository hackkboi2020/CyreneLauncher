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

    record Theme(String name, int accent, int accentHi, int accentDark, int glow, int spark) { }

    static final Theme[] THEMES = {
            new Theme("Midnight Blue", 0xff2563eb, 0xff4d8dff, 0xff1e3a8a, 0xff0f1626, 0xff6fe3ff),
            new Theme("Emerald", 0xff059669, 0xff10b981, 0xff065f46, 0xff0c1b1d, 0xffb4f5d6),
            new Theme("Sunset", 0xffea580c, 0xfff97316, 0xff9a3412, 0xff1c140f, 0xffffd08a),
            new Theme("Rose", 0xffe11d48, 0xfffb4d70, 0xff9f1239, 0xff1c0f18, 0xffffb8cb),
            new Theme("Violet", 0xff7c3aed, 0xff9d6bff, 0xff5b21b6, 0xff16112b, 0xffdcc0ff),
            new Theme("Ocean", 0xff0891b2, 0xff22b8d8, 0xff155e75, 0xff0c1a26, 0xffa8f4ff)};
    static final String[] INTRO_MODES = {"Full", "Short", "Off"};

    static int theme, intro;
    static boolean transitions = true, sway = true;

    static Theme current() { return THEMES[theme]; }

    /** Colours the interface in the chosen theme. */
    static void apply() {
        Theme t = current();
        Renderer.ACCENT = t.accent();
        Renderer.ACCENT_HI = t.accentHi();
        Renderer.ACCENT_DARK = t.accentDark();
        Renderer.BACKGROUND_TOP = t.glow();
        Renderer.SPARK = t.spark();
    }

    static void reset() {
        theme = 0;
        intro = 0;
        transitions = true;
        sway = true;
        apply();
    }

    static void load(Path home) {
        reset();
        Path file = home.resolve("appearance.properties");
        if (!Files.isRegularFile(file)) return;
        Properties values = new Properties();
        try (InputStream in = Files.newInputStream(file)) { values.load(in); }
        catch (IOException | IllegalArgumentException unreadable) { return; }
        theme = bounded(values.getProperty("theme"), THEMES.length);
        intro = bounded(values.getProperty("intro"), INTRO_MODES.length);
        transitions = !"false".equals(values.getProperty("transitions"));
        sway = !"false".equals(values.getProperty("sway"));
        apply();
    }

    static void save(Path home) throws IOException {
        Properties values = new Properties();
        values.setProperty("theme", Integer.toString(theme));
        values.setProperty("intro", Integer.toString(intro));
        values.setProperty("transitions", Boolean.toString(transitions));
        values.setProperty("sway", Boolean.toString(sway));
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
