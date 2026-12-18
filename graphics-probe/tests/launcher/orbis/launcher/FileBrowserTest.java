package orbis.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** File browsing, deleting, text editing and appearance settings. */
public final class FileBrowserTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createDirectories(Path.of(args[0]));
        Path game = Files.createDirectories(root.resolve("game"));
        Path outside = Files.createDirectories(root.resolve("outside"));
        Files.writeString(outside.resolve("precious.txt"), "keep me");
        Files.createDirectories(game.resolve("config/sub"));
        Files.createDirectories(game.resolve("mods"));
        Files.writeString(game.resolve("options.txt"), "fov:70.0\r\nguiScale:3\r\n");
        Files.writeString(game.resolve("config/a.json"), "{\n  \"x\": 1\n}");
        Files.write(game.resolve("servers.dat"), new byte[]{1, 2, 0, 3});
        Files.writeString(game.resolve("config/sub/deep.txt"), "deep");
        Files.createSymbolicLink(game.resolve("escape"), outside);

        FileBrowser browser = new FileBrowser(game);
        List<FileBrowser.Entry> top = browser.list();
        check(top.get(0).directory() && top.get(top.size() - 1).name().equals("servers.dat"), "folders first, then files A to Z");
        check(browser.display().equals("/"), "root shows as /");
        FileBrowser.Entry escape = top.stream().filter(e -> e.name().equals("escape")).findFirst().orElseThrow();
        check(escape.link() && !escape.directory() && !browser.enter(escape), "links are never entered");
        FileBrowser.Entry config = top.stream().filter(e -> e.name().equals("config")).findFirst().orElseThrow();
        check(browser.enter(config) && browser.display().equals("/config") && !browser.atRoot(), "enter a folder");
        check(browser.up() && browser.atRoot() && !browser.up(), "up stops at the instance folder");

        FileBrowser.Entry options = top.stream().filter(e -> e.name().equals("options.txt")).findFirst().orElseThrow();
        FileBrowser.Entry servers = top.stream().filter(e -> e.name().equals("servers.dat")).findFirst().orElseThrow();
        check(FileBrowser.editable(options) && !FileBrowser.editable(servers) && !FileBrowser.editable(config), "only text files are editable");

        // Text editing keeps line endings and the final newline.
        TextFile text = TextFile.read(game.resolve("options.txt"));
        check(text.lines.equals(List.of("fov:70.0", "guiScale:3")), "lines are split without line endings");
        text.lines.set(0, "fov:90.0");
        text.lines.add("gamma:1.0");
        text.write(game.resolve("options.txt"));
        check(Files.readString(game.resolve("options.txt")).equals("fov:90.0\r\nguiScale:3\r\ngamma:1.0\r\n"),
                "CRLF and the trailing newline survive a save");
        TextFile json = TextFile.read(game.resolve("config/a.json"));
        json.write(game.resolve("config/a.json"));
        check(Files.readString(game.resolve("config/a.json")).equals("{\n  \"x\": 1\n}"), "no trailing newline stays none");
        Files.writeString(game.resolve("empty.txt"), "");
        TextFile empty = TextFile.read(game.resolve("empty.txt"));
        check(empty.lines.equals(List.of("")), "an empty file has one empty line");
        empty.write(game.resolve("empty.txt"));
        check(Files.size(game.resolve("empty.txt")) == 0, "an empty file stays empty");
        rejected(() -> TextFile.read(game.resolve("servers.dat")), "binary files are refused");
        Files.write(game.resolve("latin.txt"), "caf\u00e9".getBytes(StandardCharsets.ISO_8859_1));
        rejected(() -> TextFile.read(game.resolve("latin.txt")), "text that is not UTF-8 is refused");
        Files.write(game.resolve("big.txt"), new byte[(int) FileBrowser.MAX_EDIT_BYTES + 1]);
        rejected(() -> TextFile.read(game.resolve("big.txt")), "huge files are refused");
        try (var listing = Files.list(game)) {
            check(listing.noneMatch(p -> p.getFileName().toString().startsWith(".edit-")), "saving leaves no temporary file");
        }

        // Deleting stays inside the instance folder.
        browser.delete(game.resolve("config"));
        check(!Files.exists(game.resolve("config")), "a folder is deleted with its contents");
        browser.delete(game.resolve("escape"));
        check(!Files.exists(game.resolve("escape"), java.nio.file.LinkOption.NOFOLLOW_LINKS)
                && Files.exists(outside.resolve("precious.txt")), "deleting a link removes the link, not its target");
        rejected(() -> browser.delete(game), "the instance folder itself cannot be deleted");
        rejected(() -> browser.delete(outside.resolve("precious.txt")), "files outside the instance folder cannot be deleted");
        rejected(() -> browser.delete(game.resolve("../outside/precious.txt")), "dot-dot paths cannot leave the instance folder");
        check(Files.exists(outside.resolve("precious.txt")), "outside files are untouched");

        // Appearance round-trips and tolerates a damaged file.
        Path home = root.resolve("home");
        Appearance.load(home);
        check(Appearance.theme == 0 && Appearance.intro == 0 && Appearance.transitions && Appearance.sway, "defaults");
        Appearance.theme = 3; Appearance.intro = 1; Appearance.transitions = false; Appearance.sway = false;
        Appearance.apply();
        check(Renderer.ACCENT == Appearance.THEMES[3].accent(), "the theme colours the interface");
        int rosePanel = Renderer.PANEL, roseBackground = Renderer.BACKGROUND;
        Appearance.theme = 0; Appearance.apply();
        check(rosePanel != Renderer.PANEL && roseBackground != Renderer.BACKGROUND, "a theme tints the surfaces, not just the accent");
        check((Renderer.PANEL >>> 24) == 255 && (rosePanel >>> 24) == 255, "surfaces stay opaque");
        Appearance.theme = 3; Appearance.apply();
        Appearance.save(home);
        Appearance.reset();
        Appearance.load(home);
        check(Appearance.theme == 3 && Appearance.intro == 1 && !Appearance.transitions && !Appearance.sway, "settings persist");
        Files.writeString(home.resolve("appearance.properties"), "theme=999\nintro=abc\n");
        Appearance.load(home);
        check(Appearance.theme >= 0 && Appearance.theme < Appearance.THEMES.length && Appearance.intro == 0, "bad values fall back");
        Appearance.reset();
        System.out.println("File browser, text editing and appearance passed");
    }

    private interface Action { void run() throws Exception; }

    private static void rejected(Action action, String message) {
        try { action.run(); }
        catch (IOException expected) { return; }
        catch (Exception other) { throw new AssertionError(message + ": " + other); }
        throw new AssertionError(message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
