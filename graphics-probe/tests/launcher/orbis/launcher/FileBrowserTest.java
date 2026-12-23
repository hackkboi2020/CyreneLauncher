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

        // options.txt: one value changes, everything else (order, other lines, line endings) stays.
        Path optionsPath = root.resolve("options-test/options.txt");
        check(OptionsFile.read(optionsPath).get("renderDistance") == null, "a missing options file is empty");
        Files.createDirectories(optionsPath.getParent());
        Files.writeString(optionsPath, "version:3465\r\nrenderDistance:12\r\nfancyGraphics:true\r\nkey_key.attack:key.mouse.left\r\n");
        OptionsFile optionsFile = OptionsFile.read(optionsPath);
        check("12".equals(optionsFile.get("renderDistance")) && optionsFile.get("nope") == null, "values are read");
        optionsFile.set("renderDistance", "6");
        optionsFile.set("maxFps", "60");
        optionsFile.write(optionsPath);
        check(Files.readString(optionsPath).equals("version:3465\r\nrenderDistance:6\r\nfancyGraphics:true\r\nkey_key.attack:key.mouse.left\r\nmaxFps:60\r\n"),
                "a change keeps the other lines, their order and CRLF; a new key is added at the end");
        check(!"render".equals(OptionsFile.read(optionsPath).get("render")), "a key is matched whole, not by prefix");
        try { optionsFile.set("bad:key", "1"); throw new AssertionError("a colon in a key is refused"); } catch (IllegalArgumentException expected) { /* fine */ }
        try (var listing = Files.list(optionsPath.getParent())) {
            check(listing.noneMatch(p -> p.getFileName().toString().startsWith(".options-")), "saving leaves no temporary file");
        }

        GameOptions.Option render = GameOptions.ALL[0], fps = GameOptions.ALL[2], vsync = GameOptions.ALL[3], fov = null, mouse = null, entity = null;
        for (GameOptions.Option o : GameOptions.ALL) { if (o.key().equals("fov")) fov = o; if (o.key().equals("mouseSensitivity")) mouse = o; if (o.key().equals("entityDistanceScaling")) entity = o; }
        check(GameOptions.change(render, "12", -1).equals("11") && GameOptions.change(render, "32", 1).equals("32")
                && GameOptions.change(render, "2", -1).equals("2") && GameOptions.change(render, null, 1).equals("13"), "integers step within limits");
        check(GameOptions.change(fps, "260", 1).equals("30") && GameOptions.change(fps, "30", -1).equals("260")
                && GameOptions.display(fps, "260").equals("Unlimited"), "choices wrap around");
        check(GameOptions.change(vsync, "true", 1).equals("false") && GameOptions.display(vsync, null).equals("On"), "booleans flip");
        check(GameOptions.display(fov, "0.0").equals("70\u00b0") && GameOptions.display(fov, "1.0").equals("110\u00b0")
                && GameOptions.change(fov, "0.0", 1).equals("0.125") && GameOptions.change(fov, "1.0", 1).equals("1.0"), "field of view is stored as a fraction");
        check(GameOptions.display(mouse, "0.5").equals("100%") && GameOptions.change(mouse, "0.5", 1).equals("0.525")
                && GameOptions.display(entity, "1.0").equals("100%") && GameOptions.change(entity, "0.5", -1).equals("0.5"), "percentages");
        for (GameOptions.Preset preset : GameOptions.PRESETS) {
            for (var entry : preset.values().entrySet()) {
                GameOptions.Option option = java.util.Arrays.stream(GameOptions.ALL).filter(o -> o.key().equals(entry.getKey())).findFirst().orElseThrow();
                check(GameOptions.display(option, entry.getValue()) != null && !GameOptions.display(option, entry.getValue()).isEmpty(),
                        "preset " + preset.name() + " sets a value the page can show for " + entry.getKey());
            }
        }

        // Java choice: Auto, or a version at least what the game needs; a stale choice counts as Auto.
        Path javaHome = Files.createDirectories(root.resolve("java"));
        check(JavaChoice.get(javaHome, "a") == 0 && JavaChoice.options(21).equals(List.of(0, 21, 25)) && JavaChoice.options(17).equals(List.of(0, 17, 21, 25))
                && JavaChoice.options(25).equals(List.of(0, 25)), "the offered versions are the ones the game accepts");
        check(JavaChoice.step(0, 21, 1) == 21 && JavaChoice.step(21, 21, 1) == 25 && JavaChoice.step(25, 21, 1) == 0 && JavaChoice.step(0, 21, -1) == 25
                && JavaChoice.step(17, 21, 1) == 21, "stepping wraps through Auto and ignores a version below the game's need");
        JavaChoice.set(javaHome, "a", 25);
        JavaChoice.set(javaHome, "b", 21);
        check(JavaChoice.get(javaHome, "a") == 25 && JavaChoice.get(javaHome, "b") == 21 && JavaChoice.get(javaHome, "c") == 0, "choices are kept per instance");
        JavaChoice.set(javaHome, "a", 0);
        check(JavaChoice.get(javaHome, "a") == 0 && JavaChoice.get(javaHome, "b") == 21, "Auto removes the choice");
        check(JavaChoice.effective(0, 21) == 21 && JavaChoice.effective(25, 21) == 25 && JavaChoice.effective(17, 21) == 21, "the Java used is never below what the game needs");
        check(JavaChoice.label(0, 21).equals("Auto (Java 21)") && JavaChoice.label(25, 21).equals("Java 25"), "labels");

        // A loader asking for a module the Java was built without is explained.
        check(Launcher.explain(new java.lang.module.FindException("Module java.instrument not found, required by org.spongepowered.mixin"))
                .startsWith("this Java has no java.instrument module, which org.spongepowered.mixin needs."), "a missing module is explained");
        check(Launcher.explain(new RuntimeException("outer", new java.lang.module.FindException("Module jdk.unsupported not found, required by x.y")))
                .contains("jdk.unsupported"), "also when wrapped");
        check(Launcher.explain(new IOException("plain")).equals("plain"), "other failures keep their message");

        // The instance folders get a readable index and a name marker, kept up to date.
        Path storeHome = Files.createDirectories(root.resolve("store-home"));
        InstanceStore store = new InstanceStore(storeHome, root.resolve("imported"), root.resolve("profile"), root.resolve("versions"), 1024, 1536);
        store.load();
        InstanceStore.Instance first = store.list().get(0);
        String index = Files.readString(storeHome.resolve("instances/INSTANCES.txt"));
        check(index.contains(first.id() + " = Existing Minecraft") && index.contains("(selected)"), "the index lists the folder and the name");
        check(Files.exists(storeHome.resolve("instances").resolve(first.id()).resolve("NAME - Existing Minecraft.txt")), "each folder has a name marker");
        store.rename(first.id(), "My Pack");
        check(Files.readString(storeHome.resolve("instances/INSTANCES.txt")).contains(first.id() + " = My Pack")
                && Files.exists(storeHome.resolve("instances").resolve(first.id()).resolve("NAME - My Pack.txt"))
                && !Files.exists(storeHome.resolve("instances").resolve(first.id()).resolve("NAME - Existing Minecraft.txt")),
                "a rename updates the index and replaces the marker");
        check(new InstanceStore(storeHome, root.resolve("imported"), root.resolve("profile"), root.resolve("versions"), 1024, 1536).load().size() == 1,
                "the index files do not disturb loading the instances");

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

        // The quick menu request is used once and only while fresh.
        Path requestHome = Files.createDirectories(root.resolve("request"));
        check(!QuickExitWatch.consumeRequest(requestHome), "no request, no menu");
        Files.writeString(requestHome.resolve(QuickExitWatch.REQUEST), Long.toString(System.currentTimeMillis()));
        check(QuickExitWatch.consumeRequest(requestHome) && !QuickExitWatch.consumeRequest(requestHome), "a fresh request opens the menu once");
        Files.writeString(requestHome.resolve(QuickExitWatch.REQUEST), Long.toString(System.currentTimeMillis() - 3_600_000L));
        check(!QuickExitWatch.consumeRequest(requestHome) && !Files.exists(requestHome.resolve(QuickExitWatch.REQUEST)), "an old request is discarded");
        Files.writeString(requestHome.resolve(QuickExitWatch.REQUEST), "junk");
        check(!QuickExitWatch.consumeRequest(requestHome) && !Files.exists(requestHome.resolve(QuickExitWatch.REQUEST)), "a damaged request is discarded");

        // New folders and renames stay inside the instance folder and refuse bad names.
        FileBrowser editor = new FileBrowser(game);
        editor.createFolder("screenshots");
        check(Files.isDirectory(game.resolve("screenshots")), "a folder is made");
        rejected(() -> editor.createFolder("screenshots"), "an existing name is refused");
        for (String bad : new String[]{"", " ", "..", ".", "a/b", "a\\b", "x:y", "a*", " padded", "nul\u0000"}) rejected(() -> editor.createFolder(bad), "bad name '" + bad + "'");
        FileBrowser.Entry made = editor.list().stream().filter(e -> e.name().equals("screenshots")).findFirst().orElseThrow();
        editor.rename(made, "shots");
        check(Files.isDirectory(game.resolve("shots")) && !Files.exists(game.resolve("screenshots")), "a rename moves it");
        FileBrowser.Entry shots = editor.list().stream().filter(e -> e.name().equals("shots")).findFirst().orElseThrow();
        rejected(() -> editor.rename(shots, "../escaped"), "a rename cannot leave the folder");
        rejected(() -> editor.rename(shots, "options.txt"), "a rename cannot replace a file");
        check(Files.isDirectory(game.resolve("shots")), "a refused rename changes nothing");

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
