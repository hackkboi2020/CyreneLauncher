package orbis.launcher;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The end of a log file as lines, for the console page. */
final class LogTail {
    private LogTail() { }

    enum Level { ERROR, WARN, LAUNCHER, INFO }

    /** The last {@code maxLines} lines, reading at most {@code maxBytes} from the end of the file. */
    static List<String> read(Path file, int maxLines, int maxBytes) throws IOException {
        if (!Files.isRegularFile(file)) return new ArrayList<>();
        try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
            long length = in.length(), start = Math.max(0, length - maxBytes);
            byte[] bytes = new byte[(int) (length - start)];
            in.seek(start);
            in.readFully(bytes);
            String text = new String(bytes, StandardCharsets.UTF_8);
            List<String> lines = new ArrayList<>(List.of(text.split("\r?\n", -1)));
            if (start > 0 && !lines.isEmpty()) lines.remove(0); // the first line is cut in the middle
            if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) lines.remove(lines.size() - 1);
            return lines.size() > maxLines ? new ArrayList<>(lines.subList(lines.size() - maxLines, lines.size())) : lines;
        }
    }

    static Level level(String line) {
        String upper = line.toUpperCase(Locale.ROOT);
        if (upper.contains("ERROR") || upper.contains("EXCEPTION") || upper.contains("FATAL") || upper.contains("CRASH")
                || upper.contains("FAILED") || line.startsWith("\tat ") || line.startsWith("Caused by")) return Level.ERROR;
        if (upper.contains("WARN")) return Level.WARN;
        if (line.startsWith("launcher:") || line.startsWith("orbis-compat:")) return Level.LAUNCHER;
        return Level.INFO;
    }

    /** What the "errors and warnings only" filter keeps. */
    static boolean important(String line) {
        Level level = level(line);
        return level == Level.ERROR || level == Level.WARN;
    }

    /** A cheap fingerprint to notice that the file grew or changed. */
    static String stamp(Path file) {
        try { return Files.size(file) + ":" + Files.getLastModifiedTime(file).toMillis(); }
        catch (IOException missing) { return "none"; }
    }
}
