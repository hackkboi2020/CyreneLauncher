package orbis.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * Which Java an instance runs on: Auto (the oldest runtime new enough for the game) or a newer one the player
 * picks. Kept in one small file in the launcher folder, keyed by instance id; 0 means Auto.
 */
final class JavaChoice {
    private JavaChoice() { }

    /** The Java versions the launcher can offer (the packaged 17 and the downloadable runtimes). */
    static final int[] OFFERED = {17, 21, 25};

    private static Path file(Path home) { return home.resolve("instance-java.properties"); }

    static int get(Path home, String instanceId) {
        Path file = file(home);
        if (!Files.isRegularFile(file)) return 0;
        Properties values = new Properties();
        try (InputStream in = Files.newInputStream(file)) { values.load(in); }
        catch (IOException | IllegalArgumentException unreadable) { return 0; }
        try { return Math.max(0, Integer.parseInt(values.getProperty(instanceId, "0").trim())); }
        catch (NumberFormatException bad) { return 0; }
    }

    static void set(Path home, String instanceId, int major) throws IOException {
        Properties values = new Properties();
        Path file = file(home);
        if (Files.isRegularFile(file)) {
            try (InputStream in = Files.newInputStream(file)) { values.load(in); }
            catch (IllegalArgumentException damaged) { values.clear(); }
        }
        if (major <= 0) values.remove(instanceId);
        else values.setProperty(instanceId, Integer.toString(major));
        Files.createDirectories(home);
        Path temporary = Files.createTempFile(home, "instance-java", ".tmp");
        try (OutputStream out = Files.newOutputStream(temporary)) { values.store(out, "Java version per instance (0 or absent: Auto)"); }
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Auto (0) followed by every offered version that is at least what the game needs. */
    static List<Integer> options(int required) {
        List<Integer> list = new ArrayList<>(List.of(0));
        for (int major : OFFERED) if (major >= required) list.add(major);
        return list;
    }

    /** The next (direction +1) or previous choice; a stored choice the game no longer allows counts as Auto. */
    static int step(int current, int required, int direction) {
        List<Integer> options = options(required);
        int at = options.indexOf(current);
        return options.get(Math.floorMod((at < 0 ? 0 : at) + direction, options.size()));
    }

    static String label(int choice, int required) {
        return choice <= 0 || choice < required ? "Auto (Java " + required + ")" : "Java " + choice;
    }

    /** The Java version a launch will use: the choice when it is at least what the game needs, else what the game needs. */
    static int effective(int choice, int required) { return choice >= required ? choice : required; }
}
