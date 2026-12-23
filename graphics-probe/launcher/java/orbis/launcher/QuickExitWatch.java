package orbis.launcher;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Hold L3 and R3 (both stick clicks) for a moment to open the quick menu without touching the game, even during a
 * black start-up screen. The game is asked to stop normally so the world saves, then the application restarts
 * into the launcher's quick menu; if the game has not ended eight seconds later the application restarts anyway.
 *
 * <p>A small thread reads the console's pad through GLFW's gamepad state. Because that is experimental on this
 * port it protects itself: the first read leaves a marker file that is removed the moment it returns, so a start
 * whose first read crashed the process turns quick exit off for good (delete {@code quickexit.disabled} to try
 * again), any other problem turns it off for that start, and it can be switched off in Appearance or with
 * {@code -Dorbis.quickexit=false}.
 */
final class QuickExitWatch {
    private static final int LEFT_THUMB = 9, RIGHT_THUMB = 10;
    static final long HOLD_NANOS = 1_200_000_000L;
    static final String REQUEST = "quickmenu.request";
    private static final long REQUEST_MAX_AGE_MILLIS = 10 * 60 * 1000L;
    private static volatile Path home;
    private static boolean hookAdded;
    private static final long POLL_MILLIS = 100, START_DELAY_MILLIS = 3000, CLOSE_AFTER_MILLIS = 8000, GLFW_WAIT_MILLIS = 90_000;

    private QuickExitWatch() { }

    /** Measures how long both buttons have been held. */
    static final class Hold {
        private final long needed;
        private long since;

        Hold(long needed) { this.needed = needed; }

        /** True once both have been held for long enough; letting go starts over. */
        boolean update(boolean both, long now) {
            if (!both) { since = 0; return false; }
            if (since == 0) since = now;
            return now - since >= needed;
        }
    }

    /** Whether quick exit may run for this start; also handles the marker left by a read that never returned. */
    static boolean allowed(Path home, boolean enabled) {
        if (!enabled || "false".equals(System.getProperty("orbis.quickexit"))) return false;
        Path pending = home.resolve("quickexit.pending"), disabled = home.resolve("quickexit.disabled");
        try {
            if (Files.exists(disabled)) return false;
            if (Files.exists(pending)) {
                Files.writeString(disabled, "A start ended while quick exit was reading the controller for the first time.\n");
                Files.deleteIfExists(pending);
                System.out.println("launcher: quick exit turned off: a previous start ended during its first controller read");
                return false;
            }
        } catch (IOException unavailable) {
            return false;
        }
        return true;
    }

    /**
     * True when the last run asked for the quick menu (and the request is recent); the request is used up either
     * way, so an old one never opens the menu by surprise.
     */
    static boolean consumeRequest(Path home) {
        Path request = home.resolve(REQUEST);
        try {
            if (!Files.isRegularFile(request)) return false;
            long written = Long.parseLong(Files.readString(request).trim());
            Files.delete(request);
            return System.currentTimeMillis() - written < REQUEST_MAX_AGE_MILLIS;
        } catch (IOException | NumberFormatException unreadable) {
            try { Files.deleteIfExists(request); } catch (IOException ignored) { /* nothing more to do */ }
            return false;
        }
    }

    static void start(Path home, boolean enabled, ClassLoader game) {
        QuickExitWatch.home = home;
        if (!allowed(home, enabled)) return;
        Thread thread = new Thread(() -> watch(home, game), "orbis-quick-exit");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * GLFW as the game sees it. Loaders that keep LWJGL in their own module layer (NeoForge) do not show it to the
     * class loader the launcher started from, but the game's threads carry the right loader as their context loader.
     */
    static Class<?> findGlfw(ClassLoader preferred) {
        java.util.Set<ClassLoader> tried = new java.util.LinkedHashSet<>();
        tried.add(preferred);
        tried.add(Thread.currentThread().getContextClassLoader());
        tried.add(ClassLoader.getSystemClassLoader());
        try { for (Thread thread : Thread.getAllStackTraces().keySet()) tried.add(thread.getContextClassLoader()); }
        catch (SecurityException hidden) { /* the first three are what is left */ }
        for (ClassLoader candidate : tried) {
            if (candidate == null) continue;
            try { return Class.forName("org.lwjgl.glfw.GLFW", true, candidate); }
            catch (ClassNotFoundException | LinkageError notHere) { /* try the next loader */ }
        }
        return null;
    }

    private static void watch(Path home, ClassLoader loader) {
        Path pending = home.resolve("quickexit.pending");
        try {
            Thread.sleep(START_DELAY_MILLIS); // the game sets up its window and controller first
            Class<?> glfw = null;
            for (long waited = 0; glfw == null && waited <= GLFW_WAIT_MILLIS; waited += 1000) {
                glfw = findGlfw(loader);
                if (glfw == null) Thread.sleep(1000);
            }
            if (glfw == null) throw new ClassNotFoundException("org.lwjgl.glfw.GLFW is not visible to the launcher");
            Class<?> stateClass = Class.forName("org.lwjgl.glfw.GLFWGamepadState", true, glfw.getClassLoader());
            Method isGamepad = glfw.getMethod("glfwJoystickIsGamepad", int.class);
            Method getState = glfw.getMethod("glfwGetGamepadState", int.class, stateClass);
            Method buttons = stateClass.getMethod("buttons", int.class);
            Object state = stateClass.getMethod("malloc").invoke(null);
            Hold hold = new Hold(HOLD_NANOS);
            boolean first = true;
            while (true) {
                if (first) Files.writeString(pending, "reading the controller for the first time\n");
                boolean both = (Boolean) isGamepad.invoke(null, 0) && (Boolean) getState.invoke(null, 0, state)
                        && (Byte) buttons.invoke(state, LEFT_THUMB) != 0 && (Byte) buttons.invoke(state, RIGHT_THUMB) != 0;
                if (first) { Files.deleteIfExists(pending); first = false; System.out.println("launcher: quick exit ready (hold L3 + R3)"); }
                if (hold.update(both, System.nanoTime())) { quit(); return; }
                Thread.sleep(POLL_MILLIS);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (Throwable problem) {
            try { Files.deleteIfExists(pending); } catch (IOException ignored) { /* nothing to do */ }
            System.err.println("launcher: quick exit off for this start: " + problem);
        }
    }

    /** Restarts the application into the launcher (a fresh invocation matches no launch request, so the menu opens). */
    private static void relaunch() {
        Path home = QuickExitWatch.home;
        if (home == null || !Files.exists(home.resolve(REQUEST))) return;
        try {
            Class<?> platform = Class.forName("orbis.graphics.NativePlatform", true, QuickExitWatch.class.getClassLoader());
            System.out.println("launcher: restarting into the quick menu");
            Object result = platform.getMethod("nRelaunchWithIntent", String.class).invoke(null, java.util.UUID.randomUUID().toString());
            System.out.println("launcher: restart returned " + result);
        } catch (Throwable failure) {
            System.err.println("launcher: could not restart into the launcher: " + failure);
        }
    }

    private static void quit() {
        System.out.println("launcher: L3 + R3 held, opening the quick menu");
        try { Files.writeString(home.resolve(REQUEST), Long.toString(System.currentTimeMillis())); }
        catch (IOException | RuntimeException unwritten) { System.err.println("launcher: quick menu request not saved: " + unwritten); }
        synchronized (QuickExitWatch.class) {
            if (!hookAdded) {
                hookAdded = true;
                // However the game ends (it stops, exits itself, or is closed below), the application then restarts.
                Runtime.getRuntime().addShutdownHook(new Thread(QuickExitWatch::relaunch, "orbis-quick-menu-relaunch"));
            }
        }
        new Thread(() -> {
            try { Thread.sleep(CLOSE_AFTER_MILLIS); } catch (InterruptedException ignored) { /* closing anyway */ }
            System.out.println("launcher: the game did not close, restarting the application");
            relaunch();
            Runtime.getRuntime().halt(0);
        }, "orbis-quick-exit-close").start();
        // The game's own stop (so worlds save) when it can be found; otherwise a normal exit.
        try {
            Class<?> minecraft = Class.forName("net.minecraft.client.Minecraft", false, Thread.currentThread().getContextClassLoader());
            Object instance = minecraft.getMethod("getInstance").invoke(null);
            minecraft.getMethod("stop").invoke(instance);
        } catch (Throwable noStop) {
            System.exit(0);
        }
    }
}
