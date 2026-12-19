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

        // The console reads the end of a log, classifies lines, and notices changes.
        Path log = root.resolve("test.log");
        check(LogTail.read(log, 10, 1000).isEmpty(), "a missing log is empty");
        StringBuilder logText = new StringBuilder();
        for (int i = 1; i <= 50; i++) logText.append(i == 40 ? "[ERROR] boom\n" : i == 41 ? "\tat Foo.bar(Foo.java:1)\n" : "line " + i + "\n");
        Files.writeString(log, logText.toString());
        List<String> tail = LogTail.read(log, 5, 100000);
        check(tail.size() == 5 && tail.get(4).equals("line 50") && tail.get(0).equals("line 46"), "only the last lines are kept");
        List<String> cut = LogTail.read(log, 100, 40);
        check(cut.get(cut.size() - 1).equals("line 50") && cut.stream().allMatch(l -> l.startsWith("line ")), "a line cut by the byte limit is dropped");
        check(LogTail.level("[ERROR] boom") == LogTail.Level.ERROR && LogTail.level("\tat Foo.bar(Foo.java:1)") == LogTail.Level.ERROR
                && LogTail.level("[WARN] hmm") == LogTail.Level.WARN && LogTail.level("launcher: [+1.2s] x") == LogTail.Level.LAUNCHER
                && LogTail.level("fine") == LogTail.Level.INFO, "log levels");
        check(LogTail.read(log, 100, 100000).stream().filter(LogTail::important).count() == 2, "the errors filter keeps errors and stack lines");
        String before = LogTail.stamp(log);
        Files.writeString(log, "more\n", java.nio.file.StandardOpenOption.APPEND);
        check(!before.equals(LogTail.stamp(log)) && LogTail.stamp(root.resolve("nope")).equals("none"), "growth changes the stamp");

        // Network requests are retried when the failure is temporary, and not otherwise.
        int[] calls = {0};
        String done = Retry.run(3, 1, () -> {
            if (++calls[0] < 3) throw new java.net.SocketTimeoutException("Connect timed out");
            return "ok";
        });
        check(done.equals("ok") && calls[0] == 3, "a timeout is retried until it works");
        calls[0] = 0;
        rejected(() -> Retry.run(3, 1, () -> { calls[0]++; throw new java.net.SocketTimeoutException("down"); }), "gives up after the last try");
        check(calls[0] == 3, "three tries in all");
        calls[0] = 0;
        rejected(() -> Retry.run(3, 1, () -> { calls[0]++; throw new IOException("HTTP 404"); }), "other failures are final");
        check(calls[0] == 1, "no retry for a real error");

        // Quick exit: the hold must be unbroken, and a marker from a read that never returned turns it off for good.
        QuickExitWatch.Hold hold = new QuickExitWatch.Hold(1_000L);
        check(!hold.update(true, 100) && !hold.update(true, 600) && hold.update(true, 1_200), "held long enough");
        check(!hold.update(false, 1_300) && !hold.update(true, 1_400) && !hold.update(true, 2_000), "letting go starts over");
        Path quickHome = Files.createDirectories(root.resolve("quick"));
        check(QuickExitWatch.allowed(quickHome, true) && !QuickExitWatch.allowed(quickHome, false), "allowed unless switched off");
        Files.writeString(quickHome.resolve("quickexit.pending"), "x");
        check(!QuickExitWatch.allowed(quickHome, true) && Files.exists(quickHome.resolve("quickexit.disabled"))
                && !Files.exists(quickHome.resolve("quickexit.pending")), "a first read that never returned turns it off");
        check(!QuickExitWatch.allowed(quickHome, true), "and it stays off");
        Files.delete(quickHome.resolve("quickexit.disabled"));
        check(QuickExitWatch.allowed(quickHome, true), "deleting the marker allows it again");

        // Appearance round-trips and tolerates a damaged file.
        Path home = root.resolve("home");
        Appearance.load(home);
        check(Appearance.theme == 0 && Appearance.intro == 0 && Appearance.transitions && Appearance.sway, "defaults");
        Appearance.theme = 3; Appearance.intro = 1; Appearance.transitions = false; Appearance.sway = false; Appearance.quickExit = false;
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
        check(Appearance.theme == 3 && Appearance.intro == 1 && !Appearance.transitions && !Appearance.sway && !Appearance.quickExit, "settings persist");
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
