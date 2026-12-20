package orbis.launcher;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Minecraft's key bindings as stored in options.txt ({@code key_key.attack:key.mouse.left}) and the keys to choose from. */
final class KeyBindings {
    private KeyBindings() { }

    record Action(String id, String label, String fallback) {
        String optionKey() { return "key_" + id; }
    }

    static final String UNBOUND = "key.keyboard.unknown";

    private static Action action(String id, String label, String fallback) { return new Action(id, label, fallback); }

    static final List<Action> ACTIONS = buildActions();

    private static List<Action> buildActions() {
        List<Action> list = new ArrayList<>(List.of(
                action("key.forward", "Walk forward", "key.keyboard.w"),
                action("key.left", "Walk left", "key.keyboard.a"),
                action("key.back", "Walk backward", "key.keyboard.s"),
                action("key.right", "Walk right", "key.keyboard.d"),
                action("key.jump", "Jump", "key.keyboard.space"),
                action("key.sneak", "Sneak", "key.keyboard.left.shift"),
                action("key.sprint", "Sprint", "key.keyboard.left.control"),
                action("key.attack", "Attack / destroy", "key.mouse.left"),
                action("key.use", "Use item / place block", "key.mouse.right"),
                action("key.pickItem", "Pick block", "key.mouse.middle"),
                action("key.inventory", "Open inventory", "key.keyboard.e"),
                action("key.drop", "Drop item", "key.keyboard.q"),
                action("key.swapOffhand", "Swap hands", "key.keyboard.f"),
                action("key.chat", "Open chat", "key.keyboard.t"),
                action("key.command", "Open command", "key.keyboard.slash"),
                action("key.playerlist", "Player list", "key.keyboard.tab"),
                action("key.togglePerspective", "Change perspective", "key.keyboard.f5"),
                action("key.screenshot", "Screenshot", "key.keyboard.f2"),
                action("key.fullscreen", "Fullscreen", "key.keyboard.f11"),
                action("key.advancements", "Advancements", "key.keyboard.l")));
        for (int i = 1; i <= 9; i++) list.add(action("key.hotbar." + i, "Hotbar slot " + i, "key.keyboard." + i));
        return List.copyOf(list);
    }

    /** Every key the picker cycles through, ending with "not set". */
    static final List<String> KEYS = buildKeys();

    private static List<String> buildKeys() {
        List<String> keys = new ArrayList<>();
        for (char c = 'a'; c <= 'z'; c++) keys.add("key.keyboard." + c);
        for (int i = 0; i <= 9; i++) keys.add("key.keyboard." + i);
        for (int i = 1; i <= 12; i++) keys.add("key.keyboard.f" + i);
        for (String name : new String[]{"up", "down", "left", "right", "space", "left.shift", "right.shift", "left.control",
                "right.control", "left.alt", "right.alt", "tab", "enter", "backspace", "caps.lock", "grave.accent", "minus",
                "equal", "left.bracket", "right.bracket", "backslash", "semicolon", "apostrophe", "comma", "period", "slash",
                "home", "end", "page.up", "page.down", "insert", "delete"}) keys.add("key.keyboard." + name);
        for (String name : new String[]{"left", "right", "middle", "4", "5"}) keys.add("key.mouse." + name);
        keys.add(UNBOUND);
        return List.copyOf(keys);
    }

    /** The key part of a stored value (newer versions may add a modifier after a colon). */
    static String keyOf(String stored) {
        if (stored == null) return null;
        String value = stored.replace("\"", "").trim();
        int colon = value.indexOf(':');
        return colon < 0 ? value : value.substring(0, colon);
    }

    static String current(OptionsFile file, Action action) {
        String key = keyOf(file.get(action.optionKey()));
        return key == null || key.isEmpty() ? action.fallback() : key;
    }

    /** "key.keyboard.left.shift" as "Left Shift", "key.mouse.left" as "Mouse Left", and the unbound key as "Not set". */
    static String friendly(String key) {
        if (UNBOUND.equals(key)) return "Not set";
        boolean mouse = key.startsWith("key.mouse.");
        String name = key.replaceFirst("^key\\.(keyboard|mouse)\\.", "");
        StringBuilder out = new StringBuilder(mouse ? "Mouse " : "");
        for (String word : name.split("\\.")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0 && out.charAt(out.length() - 1) != ' ') out.append(' ');
            out.append(word.length() == 1 ? word.toUpperCase(Locale.ROOT) : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return out.toString();
    }

    /** The next key (direction +1) or the previous one (-1) in the picker; an unknown stored key starts from the first. */
    static String step(String key, int direction) {
        int at = KEYS.indexOf(key);
        return KEYS.get(Math.floorMod((at < 0 ? 0 : at) + direction, KEYS.size()));
    }

    /** The other actions that currently use the same key (an unbound key never conflicts). */
    static List<Action> conflicts(OptionsFile file, Action action) {
        List<Action> others = new ArrayList<>();
        String key = current(file, action);
        if (UNBOUND.equals(key)) return others;
        for (Action other : ACTIONS) if (other != action && current(file, other).equals(key)) others.add(other);
        return others;
    }
}
