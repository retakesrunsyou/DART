package net.peregrine.client.core;

/** A feature players can turn on and off from the in-game menu. */
public abstract class Module {

    public enum Category {
        HUD("HUD"), UTILITY("Utility"), VISUALS("Visuals"), PERFORMANCE("Performance");

        public final String label;

        Category(String label) {
            this.label = label;
        }
    }

    public final String id;
    public final String name;
    public final String description;
    public final Category category;
    private final boolean defaultOn;
    private boolean enabled;
    /** A key that switches this feature on and off while playing (GLFW code), or Keys.NONE. */
    public int key = Keys.NONE;
    /** Starred in the menu: shown first. */
    public boolean favorite;
    final net.peregrine.client.core.settings.TextSetting alias;
    final net.peregrine.client.core.settings.BoolSetting keyNotice =
            new net.peregrine.client.core.settings.BoolSetting("ui_key_notice", "Show keybind notification", true);

    protected Module(String id, String name, String description, Category category, boolean defaultOn) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.category = category;
        this.defaultOn = defaultOn;
        this.enabled = defaultOn;
        alias = new net.peregrine.client.core.settings.TextSetting("ui_alias", "Display name", "", 32, name);
    }

    public String displayName() {
        String custom = alias.value.trim();
        return custom.isEmpty() ? name : custom;
    }

    // Append after feature-specific settings so existing indices and profiles remain valid.
    void addPersonalization() {
        add(alias);
        add(keyNotice);
    }
    private final java.util.List<net.peregrine.client.core.settings.Setting> settings =
            new java.util.ArrayList<net.peregrine.client.core.settings.Setting>();

    /** Options shown on this feature's settings page (the gear in the menu). */
    public java.util.List<net.peregrine.client.core.settings.Setting> settings() {
        return settings;
    }

    protected <T extends net.peregrine.client.core.settings.Setting> T add(T setting) {
        settings.add(setting);
        return setting;
    }

    /** Whether this feature shows a small live preview at the top of its settings page. */
    public boolean hasPreview() {
        return false;
    }

    /** Draws the preview in the box x, y, w, h (GUI pixels); t is seconds, for animation. */
    public void preview(Draw d, Platform p, int x, int y, int w, int h, float t) {
    }

    public boolean enabled() {
        return enabled;
    }

    public boolean defaultOn() {
        return defaultOn;
    }

    public void setEnabled(boolean on) {
        if (on == enabled) {
            return;
        }
        enabled = on;
        if (on) {
            onEnable();
        } else {
            onDisable();
        }
    }

    /** For loading saved settings: sets the state without running enable/disable. */
    void setEnabledQuietly(boolean on) {
        enabled = on;
    }

    /** Some servers ban certain features; this text warns about it in the menu. */
    public String warning() {
        return null;
    }

    protected Platform platform() {
        return Peregrine.get().platform();
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }

    /** A key was pressed while playing (no screen open) and this feature is on. */
    public void keyPressed(int key, Platform p) {
    }

    /** Draws over the world while playing (markers, labels); for features that aren't HUD items. */
    public interface WorldOverlay {
        void renderWorld(Draw d, Platform p);
    }

    /** Called 20 times a second while enabled and in a world. */
    public void tick(Platform p) {
    }

    /** Called once after leaving a world, even for disabled modules. No player is available. */
    public void onDisconnect() {
    }

    /** Called when the game closes, so modules can undo changes. */
    public void shutdown(Platform p) {
    }

    public boolean matches(String query) {
        if (query.isEmpty()) {
            return true;
        }
        String q = query.toLowerCase(java.util.Locale.ROOT);
        return name.toLowerCase(java.util.Locale.ROOT).contains(q)
                || alias.value.toLowerCase(java.util.Locale.ROOT).contains(q)
                || description.toLowerCase(java.util.Locale.ROOT).contains(q)
                || category.label.toLowerCase(java.util.Locale.ROOT).contains(q);
    }
}
