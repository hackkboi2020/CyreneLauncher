package orbis.launcher;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Browses and deletes inside one instance folder; nothing outside that folder can be listed, entered or deleted. */
final class FileBrowser {
    record Entry(Path path, boolean directory, boolean link, long size) {
        String name() { return path.getFileName().toString(); }
    }

    static final long MAX_EDIT_BYTES = 256 * 1024;
    private static final Set<String> TEXT_EXTENSIONS = Set.of("txt", "json", "json5", "toml", "cfg", "conf", "config",
            "properties", "yml", "yaml", "xml", "ini", "md", "mcmeta", "lang", "snbt", "csv", "log", "mixins", "js", "zs");

    private final Path root;
    private Path dir;

    FileBrowser(Path root) throws IOException {
        this.root = root.toRealPath();
        this.dir = this.root;
    }

    Path root() { return root; }
    Path dir() { return dir; }
    boolean atRoot() { return dir.equals(root); }

    /** The current folder as the player sees it: "/" for the instance folder, "/config/sub" below it. */
    String display() {
        return atRoot() ? "/" : "/" + root.relativize(dir).toString().replace('\\', '/');
    }

    /** Folders first, then files, each A to Z. Links are listed but never followed. */
    List<Entry> list() throws IOException {
        List<Entry> found = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path p : stream) {
                boolean link = Files.isSymbolicLink(p);
                boolean directory = !link && Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS);
                long size = 0;
                if (!directory) {
                    try { size = Files.size(p); } catch (IOException unreadable) { /* shown as 0 */ }
                }
                found.add(new Entry(p, directory, link, size));
            }
        }
        found.sort(Comparator.comparing((Entry e) -> !e.directory())
                .thenComparing(e -> e.name().toLowerCase(Locale.ROOT)).thenComparing(Entry::name));
        return found;
    }

    boolean enter(Entry entry) {
        if (!entry.directory() || entry.link() || !inside(entry.path())) return false;
        dir = entry.path();
        return true;
    }

    boolean up() {
        if (atRoot()) return false;
        dir = dir.getParent();
        return true;
    }

    static boolean editable(Entry entry) {
        if (entry.directory() || entry.link() || entry.size() > MAX_EDIT_BYTES) return false;
        String name = entry.name().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        return dot >= 0 && TEXT_EXTENSIONS.contains(name.substring(dot + 1));
    }

    /** True when the path is strictly below the instance folder (the folder itself does not count). */
    boolean inside(Path path) {
        Path normal = path.toAbsolutePath().normalize();
        return normal.startsWith(root) && !normal.equals(root);
    }

    /** Deletes a file, a link (not what it points to) or a whole folder with everything in it. */
    void delete(Path target) throws IOException {
        if (!inside(target)) throw new IOException("Only files inside the instance folder can be deleted.");
        // The parent must really be inside the instance folder (no symbolic link in between leads outside).
        Path parent = target.toAbsolutePath().normalize().getParent();
        if (parent == null || !parent.toRealPath().startsWith(root))
            throw new IOException("That path leaves the instance folder.");
        if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            Files.delete(target);
            return;
        }
        Files.walkFileTree(target, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path folder, IOException failure) throws IOException {
                if (failure != null) throw failure;
                Files.delete(folder);
                return FileVisitResult.CONTINUE;
            }
        });
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) dir = root;
    }

    /** A name that is one plain file or folder name: no separators, no dots-only names, not too long. */
    static boolean validName(String name) {
        return name != null && !name.isBlank() && name.length() <= 100 && !name.equals(".") && !name.equals("..")
                && name.chars().noneMatch(c -> c == '/' || c == '\\' || c == 0 || c < 32 || c == ':' || c == '*' || c == '?'
                || c == '"' || c == '<' || c == '>' || c == '|') && name.equals(name.strip());
    }

    /** Makes a folder in the folder being browsed. */
    Path createFolder(String name) throws IOException {
        if (!validName(name)) throw new IOException("That is not a usable folder name.");
        Path target = dir.resolve(name);
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw new IOException(name + " already exists.");
        if (!inside(target)) throw new IOException("Only folders inside the instance folder can be made.");
        return Files.createDirectory(target);
    }

    /** Renames a file or folder within its own folder. */
    Path rename(Entry entry, String name) throws IOException {
        if (!validName(name)) throw new IOException("That is not a usable name.");
        if (!inside(entry.path())) throw new IOException("Only files inside the instance folder can be renamed.");
        Path target = entry.path().resolveSibling(name);
        if (!inside(target)) throw new IOException("That name leaves the instance folder.");
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw new IOException(name + " already exists.");
        return Files.move(entry.path(), target);
    }

    static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KiB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MiB", bytes / 1048576.0);
    }
}
