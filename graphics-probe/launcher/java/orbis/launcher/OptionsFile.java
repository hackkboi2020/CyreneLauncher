package orbis.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Minecraft's options.txt as ordered {@code key:value} lines. Changing one value leaves every other line, their
 * order and the file's line endings alone; a missing file starts empty (Minecraft fills in what is absent).
 */
final class OptionsFile {
    private final List<String> lines;
    private final String newline;

    private OptionsFile(List<String> lines, String newline) {
        this.lines = lines;
        this.newline = newline;
    }

    static OptionsFile read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) return new OptionsFile(new ArrayList<>(), "\n");
        if (Files.size(file) > 1024 * 1024) throw new IOException("options.txt is unexpectedly large");
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        String newline = text.contains("\r\n") ? "\r\n" : "\n";
        List<String> lines = new ArrayList<>(List.of(text.split("\r?\n", -1)));
        if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) lines.remove(lines.size() - 1);
        return new OptionsFile(lines, newline);
    }

    /** The value of a key, or null when the file does not have it. */
    String get(String key) {
        int at = indexOf(key);
        return at < 0 ? null : lines.get(at).substring(key.length() + 1);
    }

    void set(String key, String value) {
        if (key.isEmpty() || key.contains(":") || key.contains("\n") || value.contains("\n") || value.contains("\r"))
            throw new IllegalArgumentException("Invalid option " + key);
        int at = indexOf(key);
        if (at < 0) lines.add(key + ":" + value);
        else lines.set(at, key + ":" + value);
    }

    private int indexOf(String key) {
        String prefix = key + ":";
        for (int i = 0; i < lines.size(); i++) if (lines.get(i).startsWith(prefix)) return i;
        return -1;
    }

    /** Writes through a temporary file next to the target, so a failed save never leaves half an options file. */
    void write(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path temporary = Files.createTempFile(file.toAbsolutePath().getParent(), ".options-", ".tmp");
        try {
            Files.write(temporary, (String.join(newline, lines) + newline).getBytes(StandardCharsets.UTF_8));
            try { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException unsupported) { Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING); }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
