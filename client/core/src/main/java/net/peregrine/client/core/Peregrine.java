package net.peregrine.client.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.peregrine.client.core.settings.KeySetting;
import net.peregrine.client.core.settings.Setting;

import net.peregrine.client.core.modules.ArmorHud;
import net.peregrine.client.core.modules.CustomFov;
import net.peregrine.client.core.modules.FlyStop;
import net.peregrine.client.core.modules.SmoothJoin;
import net.peregrine.client.core.modules.ParticleControl;
import net.peregrine.client.core.modules.Hitboxes;
import net.peregrine.client.core.modules.OwnNameTag;
import net.peregrine.client.core.modules.ScoreboardSize;
import net.peregrine.client.core.modules.ChatSize;
import net.peregrine.client.core.modules.LowFire;
import net.peregrine.client.core.modules.SmallTotem;
import net.peregrine.client.core.modules.InventoryTweaks;
import net.peregrine.client.core.modules.OldAnimations;
import net.peregrine.client.core.modules.StableFps;
import net.peregrine.client.core.modules.AntiLeak;
import net.peregrine.client.core.modules.Crosshair;
import net.peregrine.client.core.modules.Freelook;
import net.peregrine.client.core.modules.HitColor;
import net.peregrine.client.core.modules.ItemPhysics;
import net.peregrine.client.core.modules.ReachHud;
import net.peregrine.client.core.modules.ComboHud;
import net.peregrine.client.core.modules.TargetHud;
import net.peregrine.client.core.modules.BlockInfoHud;
import net.peregrine.client.core.modules.BlockCountHud;
import net.peregrine.client.core.modules.PlayersHud;
import net.peregrine.client.core.modules.RotationHud;
import net.peregrine.client.core.modules.StopwatchHud;
import net.peregrine.client.core.modules.XpHud;
import net.peregrine.client.core.modules.ChunkHud;
import net.peregrine.client.core.modules.LightHud;
import net.peregrine.client.core.modules.DurabilityAlertHud;
import net.peregrine.client.core.modules.HealthHud;
import net.peregrine.client.core.modules.ItemCountHud;
import net.peregrine.client.core.modules.NetherCoordsHud;
import net.peregrine.client.core.modules.SessionHud;
import net.peregrine.client.core.modules.BiomeHud;
import net.peregrine.client.core.modules.CompassHud;
import net.peregrine.client.core.modules.Flag;
import net.peregrine.client.core.modules.FoodHud;
import net.peregrine.client.core.modules.MemoryHud;
import net.peregrine.client.core.modules.PieChart;
import net.peregrine.client.core.modules.PerformancePresets;
import net.peregrine.client.core.modules.Saturation;
import net.peregrine.client.core.modules.PacksHud;
import net.peregrine.client.core.modules.PotionCountHud;
import net.peregrine.client.core.modules.ClockHud;
import net.peregrine.client.core.modules.DayHud;
import net.peregrine.client.core.modules.MainMenu;
import net.peregrine.client.core.modules.PingHud;
import net.peregrine.client.core.modules.ServerHud;
import net.peregrine.client.core.modules.SpeedHud;
import net.peregrine.client.core.modules.CoordsHud;
import net.peregrine.client.core.modules.CpsHud;
import net.peregrine.client.core.modules.EffectsHud;
import net.peregrine.client.core.modules.FpsHud;
import net.peregrine.client.core.modules.Fullbright;
import net.peregrine.client.core.modules.KeystrokesHud;
import net.peregrine.client.core.modules.ToggleSprint;
import net.peregrine.client.core.modules.Zoom;

/**
 * The heart of DART Client. Version adapters create it once with their
 * Platform, then forward ticks, HUD rendering, clicks and menu input to it.
 */
public final class Peregrine {

    private static Peregrine instance;

    private final Platform platform;
    public final CustomFov customFov = new CustomFov();
    private final net.peregrine.client.core.modules.GpuMobs gpuMobs;
    private final List<Module> modules = new ArrayList<Module>();
    private final List<Module> publicModules = Collections.unmodifiableList(modules);
    private final Map<String, Module> byId = new HashMap<>();
    private final List<Module> overlays = new ArrayList<>();
    private final List<HudModule> widgets = new ArrayList<>();
    private record Binding(Module owner, KeySetting setting) {}
    private final List<Binding> bindings = new ArrayList<>();
    private boolean wasInWorld;
    private final Menu menu;
    private final TitleMenu titleMenu;
    private final Deque<Long> leftClicks = new ArrayDeque<Long>();
    private final Deque<Long> rightClicks = new ArrayDeque<Long>();
    private int accent = 0xFFFFFFFF;
    private final SessionStats stats = new SessionStats();
    private final PerformancePresets presets = new PerformancePresets();
    private final StableFps stableFps = new StableFps();
    private final JoinScreen joinScreen = new JoinScreen();
    private boolean dirty;
    private int saveCountdown;

    private Peregrine(Platform platform) {
        this.platform = platform;
        // Add new features here; they show up in the menu automatically.
        modules.add(new FpsHud());
        modules.add(new CoordsHud());
        modules.add(new KeystrokesHud());
        modules.add(new CpsHud());
        modules.add(new ArmorHud());
        modules.add(new EffectsHud());
        modules.add(new ToggleSprint());
        modules.add(new Zoom());
        modules.add(new Fullbright());
        modules.add(new net.peregrine.client.core.modules.FlightBoost());
        modules.add(new net.peregrine.client.core.modules.SchematicHud());
        modules.add(new net.peregrine.client.core.modules.VoiceHud());
        modules.add(new net.peregrine.client.core.modules.InventoryHud());
        modules.add(new ClockHud());
        modules.add(new PingHud());
        modules.add(new ServerHud());
        modules.add(new SpeedHud());
        modules.add(new DayHud());
        modules.add(new MainMenu());
        modules.add(new net.peregrine.client.core.modules.PauseMenuToggle());
        // Batch 2
        modules.add(new CompassHud());
        modules.add(new BiomeHud());
        modules.add(new MemoryHud());
        modules.add(new PieChart());
        modules.add(new net.peregrine.client.core.modules.Lyrics());
        modules.add(presets);
        modules.add(new Saturation());
        modules.add(new FoodHud());
        modules.add(new PotionCountHud());
        modules.add(new PacksHud());
        modules.add(new OptionModule("toggle_sneak", "Toggle sneak",
                "Press sneak once to stay crouched, again to stand. Stays crouched in menus and when you tab out",
                Module.Category.UTILITY, Platform.Option.TOGGLE_SNEAK));
        modules.add(customFov);
        modules.add(new OptionModule("static_fov", "Static FOV",
                "Sprinting and speed effects don't stretch your view", Module.Category.VISUALS, Platform.Option.STATIC_FOV));
        modules.add(new OptionModule("steady_camera", "Steady camera",
                "No view bobbing as you walk", Module.Category.VISUALS, Platform.Option.STEADY_CAMERA));
        modules.add(new OptionModule("no_menu_blur", "No menu blur",
                "Menus don't blur the game behind them", Module.Category.VISUALS, Platform.Option.NO_MENU_BLUR));
        modules.add(new ParticleControl());
        modules.add(new OptionModule("chunk_borders", "Chunk borders",
                "Show chunk boundary lines", Module.Category.VISUALS, Platform.Option.CHUNK_BORDERS));
        modules.add(new Hitboxes());
        modules.add(new OptionModule("no_hurt_cam", "No hurt cam",
                "The screen doesn't shake when you take damage", Module.Category.VISUALS, Platform.Option.NO_HURT_CAM));
        // Batch 3
        modules.add(new HealthHud());
        modules.add(new NetherCoordsHud());
        modules.add(new SessionHud());
        modules.add(new ItemCountHud("totems", "Totem counter", "How many Totems of Undying you're carrying",
                "totem", "Totems", 1f, 0.62f));
        modules.add(new ItemCountHud("arrows", "Arrow counter", "Arrows left in your inventory",
                "arrow", "Arrows", 1f, 0.68f));
        modules.add(new DurabilityAlertHud());
        modules.add(new Flag("clean_edges", "Clean edges", "Remove the dark vignette around the screen",
                Module.Category.VISUALS));
        modules.add(new net.peregrine.client.core.modules.Weather());
        // Batch 4
        modules.add(new ReachHud());
        modules.add(new ComboHud());
        modules.add(new TargetHud());
        modules.add(new BlockInfoHud());
        modules.add(new BlockCountHud());
        modules.add(new PlayersHud());
        modules.add(new RotationHud());
        modules.add(new StopwatchHud());
        modules.add(new XpHud());
        modules.add(new ChunkHud());
        modules.add(new LightHud());
        // Performance
        modules.add(stableFps);
        modules.add(new SmoothJoin());
        modules.add(new net.peregrine.client.core.modules.ChatTweaks());
        modules.add(new net.peregrine.client.core.modules.Snaplook());
        modules.add(new net.peregrine.client.core.modules.CleanOverlays());
        // Batch 5: render hooks
        modules.add(new AntiLeak());
        modules.add(new Crosshair());
        modules.add(new Freelook());
        modules.add(new HitColor());
        modules.add(new ItemPhysics());
        // Batch 6
        modules.add(new OwnNameTag());
        modules.add(new ScoreboardSize());
        modules.add(new ChatSize());
        modules.add(new LowFire());
        modules.add(new SmallTotem());
        modules.add(new net.peregrine.client.core.modules.CleanMenus());
        modules.add(new net.peregrine.client.core.modules.Fog());
        modules.add(new net.peregrine.client.core.modules.ClearWater());
        modules.add(new net.peregrine.client.core.modules.ClearLava());
        modules.add(new net.peregrine.client.core.modules.SwingSpeed());
        modules.add(new net.peregrine.client.core.modules.BlockOutline());
        modules.add(new net.peregrine.client.core.modules.OreOutline());
        modules.add(new net.peregrine.client.core.modules.StaticSky());
        modules.add(new net.peregrine.client.core.modules.ChunkFade());
        modules.add(new net.peregrine.client.core.modules.SoundFilters());
        modules.add(new net.peregrine.client.core.modules.AntiAfk());
        modules.add(new InventoryTweaks());
        modules.add(new OldAnimations());
        modules.add(new FlyStop());
        // Batch 9
        modules.add(new net.peregrine.client.core.modules.NickHider());
        modules.add(new net.peregrine.client.core.modules.TimeChanger());
        modules.add(new net.peregrine.client.core.modules.GlintColor());
        modules.add(new Flag("shiny_potions", "Shiny potions", "Potions get the enchantment shine, like before 1.20.5",
                Module.Category.VISUALS));
        modules.add(new net.peregrine.client.core.modules.QuickCommands());
        modules.add(new net.peregrine.client.core.modules.StretchedView());
        modules.add(new net.peregrine.client.core.modules.CooldownsHud());
        modules.add(new net.peregrine.client.core.modules.ItemTrackerHud());
        modules.add(new net.peregrine.client.core.modules.ProfileHud());
        modules.add(new net.peregrine.client.core.modules.Waypoints());
        modules.add(new net.peregrine.client.core.modules.TntTimer());
        modules.add(new net.peregrine.client.core.modules.HandPosition());
        modules.add(new net.peregrine.client.core.modules.SmoothHotbar());
        modules.add(new net.peregrine.client.core.modules.SmoothInventory());
        modules.add(new net.peregrine.client.core.modules.MotionBlur());
        modules.add(new net.peregrine.client.core.modules.ScreenText());
        modules.add(new net.peregrine.client.core.modules.ActionBar());
        modules.add(new net.peregrine.client.core.modules.BossBars());
        modules.add(new net.peregrine.client.core.modules.TabList());
        modules.add(new Flag("shulker_preview", "Shulker preview", "Hover a shulker box to see what's inside",
                Module.Category.UTILITY));
        modules.add(new net.peregrine.client.core.modules.HidePlants());
        modules.add(new net.peregrine.client.core.modules.BetterF3());
        modules.add(new net.peregrine.client.core.modules.McTiers());
        modules.add(new net.peregrine.client.core.modules.Cosmetics());
        modules.add(new net.peregrine.client.core.modules.ItemSwitch());
        modules.add(new net.peregrine.client.core.modules.MusicActivity());
        modules.add(new net.peregrine.client.core.modules.PlaceAnimation());
        modules.add(new net.peregrine.client.core.modules.CustomSky());
        modules.add(new net.peregrine.client.core.modules.Knives());
        modules.add(new net.peregrine.client.core.modules.ViewmodelFx());
        modules.add(new net.peregrine.client.core.modules.Trail());
        modules.add(new net.peregrine.client.core.modules.JumpCircles());
        modules.add(new net.peregrine.client.core.modules.HitEffects());
        modules.add(new net.peregrine.client.core.modules.KillEffects());
        modules.add(new net.peregrine.client.core.modules.Halo());
        modules.add(new net.peregrine.client.core.modules.TargetRing());
        modules.add(new net.peregrine.client.core.modules.Ambience());
        modules.add(new net.peregrine.client.core.modules.HandAura());
        modules.add(new net.peregrine.client.core.modules.EffectPresets());
        modules.add(new net.peregrine.client.core.modules.ZeroDelay());
        modules.add(new net.peregrine.client.core.modules.BenchmarkRun());
        modules.add(new net.peregrine.client.core.modules.Boost());
        modules.add(new net.peregrine.client.core.modules.EntityCulling());
        String gameVersion = platform.minecraftVersion();
        gpuMobs = new net.peregrine.client.core.modules.GpuMobs(gameVersion);
        modules.add(gpuMobs);
        modules.add(new net.peregrine.client.core.modules.PileCollisions());
        modules.add(new net.peregrine.client.core.modules.AutoReconnect());
        modules.add(new net.peregrine.client.core.modules.Miner());
        modules.add(new net.peregrine.client.core.modules.SkeletonLook());
        modules.add(new net.peregrine.client.core.modules.PickaxeLook());
        modules.add(new net.peregrine.client.core.modules.FrameGeneration());
        modules.add(new net.peregrine.client.core.modules.Menu3D());
        modules.add(new net.peregrine.client.core.modules.ClickSounds());
        modules.add(new net.peregrine.client.core.modules.HdLook());
        modules.add(new net.peregrine.client.core.modules.Clips());
        modules.add(new Flag("borderless", "Borderless fullscreen", "F11 fills the screen without switching modes: alt-tab is instant",
                Module.Category.UTILITY));
        for (Module module : modules) {
            module.addPersonalization();
            if (byId.putIfAbsent(module.id, module) != null) {
                throw new IllegalStateException("Duplicate module " + module.id);
            }
            if (module instanceof Module.WorldOverlay) overlays.add(module);
            if (module instanceof HudModule hud) widgets.add(hud);
            for (Setting setting : module.settings()) {
                if (setting instanceof KeySetting key) bindings.add(new Binding(module, key));
            }
        }
        this.menu = new Menu(this);
        this.titleMenu = new TitleMenu(this);
    }

    public static Peregrine init(Platform platform) {
        if (instance != null) instance.stats.close(instance.platform);
        instance = new Peregrine(platform);
        Config.load(instance);
        ((net.peregrine.client.core.modules.CleanMenus) instance.module("clean_menus")).applyQuietly();
        return instance;
    }

    public static Peregrine get() {
        return instance;
    }

    public Platform platform() {
        return platform;
    }

    public List<Module> modules() {
        return publicModules;
    }

    public Module module(String id) {
        return byId.get(id);
    }

    /**
     * Where settings are saved. The launcher passes one shared file for every
     * instance (-Dperegrine.config), so HUD layout and options follow the player
     * across Minecraft versions; otherwise it's this instance's config folder.
     */
    public java.nio.file.Path configPath() {
        String shared = System.getProperty("peregrine.config");
        if (shared != null && !shared.isEmpty()) {
            return java.nio.file.Paths.get(shared);
        }
        return platform.configFile();
    }

    /** A line in the game's log (latest.log), marked as DART Client's. */
    public void log(String line) {
        System.out.println("[DART Client] " + line);
    }

    public Menu menu() {
        return menu;
    }

    private volatile String lastServerAddress, lastServerName;

    /** The last server you played on (for "Jump back in"), or null. */
    public String lastServerAddress() {
        return lastServerAddress;
    }

    public String lastServerName() {
        return lastServerAddress == null ? null
                : lastServerName != null && !lastServerName.isEmpty() ? lastServerName : lastServerAddress;
    }

    void setLastServer(String address, String name) {
        lastServerAddress = address;
        lastServerName = name;
    }

    private String announced = "";

    /** Tells the launcher where you're playing (for Discord), whenever that changes. */
    private void announce() {
        String now;
        if (!platform.inWorld()) {
            now = "menu";
        } else if (platform.serverAddress() == null) {
            now = "single";
        } else {
            String n = platform.serverName();
            now = "server|" + platform.serverAddress() + "|" + (n == null ? "" : n.replaceAll("\u00A7.", "").trim());
        }
        if (!now.equals(announced)) {
            announced = now;
            System.out.println("[DART Client] Playing: " + now);
        }
    }

    private void rememberServer() {
        String a = platform.serverAddress();
        if (a == null || a.isEmpty()) {
            return;
        }
        String n = platform.serverName();
        if (!a.equals(lastServerAddress) || (n != null && !n.equals(lastServerName))) {
            setLastServer(a, n);
            markDirty();
        }
    }

    private PauseMenu pauseMenu;

    public PauseMenu pauseMenu() {
        if (pauseMenu == null) {
            pauseMenu = new PauseMenu(this);
        }
        return pauseMenu;
    }

    public TitleMenu titleMenu() {
        return titleMenu;
    }

    /** The in-game menu's background: 0 = solid, 1 = see-through, 2 = none (fully transparent). */
    private int menuBackground;
    public static final String[] MENU_BACKGROUNDS = {"Solid", "50%", "None"};

    public int menuBackground() {
        return menuBackground;
    }

    public void setMenuBackground(int v) {
        menuBackground = Math.max(0, Math.min(2, v));
    }

    /** Module rows in the menu: roomy (name and a line about it) or compact (just the name). */
    private boolean compactRows;
    /** Menu animations (fades, rows sliding in); off makes everything appear at once. */
    private boolean animations = true;

    public boolean compactRows() {
        return compactRows;
    }

    public void setCompactRows(boolean v) {
        compactRows = v;
    }

    public boolean animations() {
        return animations;
    }

    public void setAnimations(boolean v) {
        animations = v;
    }

    /** A menu background color with the chosen see-through-ness applied. */
    public int menuBg(int argb) {
        float k = menuBackground == 0 ? 1f : menuBackground == 1 ? 0.5f : 0f;
        return Theme.withAlpha(argb, Math.round(((argb >>> 24) & 0xFF) * k));
    }

    /** The accent colour menus are drawn in: your own, or the holiday theme's while one is on. */
    public int accent() {
        int h = holidayAccent();
        return h != 0 ? h : accent;
    }

    /** Your own accent colour (what's saved), whatever the holiday theme shows. */
    public int userAccent() {
        return accent;
    }

    private long holidayCheckedAt;
    private int holidayAccent;

    private int holidayAccent() {
        long now = System.currentTimeMillis();
        if (now - holidayCheckedAt > 1500) {   // looked up now and then, not on every draw
            holidayCheckedAt = now;
            Module m = module("main_menu");
            holidayAccent = 0;
            if (m instanceof net.peregrine.client.core.modules.MainMenu) {
                net.peregrine.client.core.modules.MainMenu mm = (net.peregrine.client.core.modules.MainMenu) m;
                if (mm.holidayColors.value) {
                    holidayAccent = Holidays.accent(mm.holidayTheme());
                }
            }
        }
        return holidayAccent;
    }

    {
        net.peregrine.client.core.settings.ColorSetting.accent = this::accent;
    }

    public void setAccent(int argb) {
        accent = argb | 0xFF000000;
        markDirty();
    }

    /** Settings changed; they're saved a moment later (so dragging doesn't spam the disk). */
    public void markDirty() {
        dirty = true;
        saveCountdown = 20;
    }

    // ---- called by the version adapter

    // ---- keybinds: a key set on a feature's page switches it on and off while playing

    private final BitSet keysHeld = new BitSet(349);
    private final BitSet polled = new BitSet(349);
    private String toast;
    private boolean toastOn;
    private long toastAt;

    private boolean keyEvents;  // the adapter reports key presses as they happen

    /**
     * A key was pressed while playing (no screen open). Adapters call this from the
     * game's own keyboard handler, so even a very quick tap at low FPS counts.
     */
    public void onKey(int key) {
        if (!platform.inWorld() || key < 0) return;
        keyEvents = true;
        dispatchKey(key);
    }

    private void dispatchKey(int key) {
        for (Module m : modules) {
            if (m.key == key) {
                toggleByKey(m);
            }
            if (m.enabled() && platform.supports(m.id)) {
                m.keyPressed(key, platform);
            }
        }
    }

    private void toggleByKey(Module m) {
        if (!platform.supports(m.id)) {
            return;
        }
        m.setEnabled(!m.enabled());
        markDirty();
        if (m.keyNotice.value) {
            toast = m.displayName();
            toastOn = m.enabled();
            toastAt = System.currentTimeMillis();
        }
        if (SelfTest.ACTIVE) SelfTest.count("keybind:" + m.id);
    }

    /** Called every tick and every frame; acts once per key press (when the adapter has no key events). */
    void pollKeys() {
        if (keyEvents) {
            return;
        }
        if (!platform.inWorld()) {
            keysHeld.clear();
            return;
        }
        polled.clear();
        for (Binding binding : bindings) {
            if (binding.owner.enabled()) pollKey(binding.setting.key);
        }
        for (Module module : modules) pollKey(module.key);
        keysHeld.and(polled);
    }

    private void pollKey(int key) {
        // GLFW keyboard codes end at MENU. Skip unset, corrupt and duplicate bindings.
        if (key == Keys.NONE || !Keys.valid(key) || polled.get(key)) return;
        polled.set(key);
        boolean down = platform.keyDown(key);
        if (down && !keysHeld.get(key)) dispatchKey(key);
        keysHeld.set(key, down);
    }

    /** A small note under the top of the screen for a moment: "Low fire  On". */
    private void renderToast(Draw d) {
        if (toast == null) {
            return;
        }
        long age = System.currentTimeMillis() - toastAt;
        if (age > 1400) {
            toast = null;
            return;
        }
        float in = 0.3f + 0.7f * Math.min(1f, age / 120f);
        float out = age > 1100 ? 1f - (age - 1100) / 300f : 1f;
        float t = Math.max(0f, Math.min(in, out));
        Draw f = t < 1f ? new FadeDraw(d, t) : d;
        String state = toastOn ? "On" : "Off";
        int w = d.width(toast) + d.width(state) + 30;
        int h = 15;
        int x = (platform.screenWidth() - w) / 2;
        // Above the hotbar and the action bar, clear of the HUD items that usually sit at the top.
        int y = platform.screenHeight() - 88 + Math.round((1f - in) * 4);
        f.roundRect(x, y, w, h, Theme.withAlpha(Theme.PANEL, 0xE6));
        f.roundOutline(x, y, w, h, Theme.HAIRLINE);
        f.roundRect(x + 6, y + 5, 5, 5, toastOn ? accent() : Theme.FAINT);
        f.text(toast, x + 15, y + 4, Theme.TEXT, false);
        f.text(state, x + w - 6 - d.width(state), y + 4, toastOn ? accent() : Theme.MUTED, false);
    }

    private boolean optionsRepaired;

    void recordFrame(long now, boolean benchmarking) {
        stats.frame(platform, now, benchmarking || net.peregrine.client.core.modules.GpuMobs.timing);
    }

    public void tick() {
        if (!optionsRepaired) {  // undo game settings a turned-off module left switched on
            optionsRepaired = true;
            try {
                OptionModule.repair(platform, modules);
            } catch (RuntimeException e) {
                // never stop the game over this
            }
        }
        if (SelfTest.ACTIVE) {
            SelfTest.tick(this);
        }
        pollKeys();
        announce();
        boolean inWorld = platform.inWorld();
        if (!inWorld && wasInWorld) {
            keysHeld.clear();
            leftClicks.clear();
            rightClicks.clear();
            toast = null;
            for (Module module : modules) module.onDisconnect();
            net.peregrine.client.core.fx.Fx.disconnect();
        }
        wasInWorld = inWorld;
        if (inWorld) {
            Schematics.restore(platform);
        }
        Schematics.Placement placed = Schematics.current();
        Hooks.schematicOn = placed != null && placed.visible && inWorld;
        Module sm = module("schematic");
        if (sm instanceof net.peregrine.client.core.modules.SchematicHud) {  // its ghost settings apply even with the HUD off
            net.peregrine.client.core.modules.SchematicHud sh = (net.peregrine.client.core.modules.SchematicHud) sm;
            Hooks.schematicGhosts = Hooks.schematicOn && sh.ghosts.value;
            Hooks.schematicGhostAlpha = Math.round(sh.ghostOpacity.value * 2.55f);
        }
        if (inWorld) {
            stableFps.recover(platform);
            presets.recover(platform);
            rememberServer();
            net.peregrine.client.core.fx.SharedFx.tick();
            for (Module m : modules) {
                if ((m.enabled() || (m == gpuMobs && gpuMobs.testing())) && platform.supports(m.id)) {
                    m.tick(platform);
                }
            }
        } else {
            Benchmark.INSTANCE.stop();
            joinScreen.disconnect();
            stableFps.shutdown(platform);
            gpuMobs.disconnect(platform);
            net.peregrine.client.core.modules.PileCollisions.active = false;
        }
        if (dirty && --saveCountdown <= 0) {
            dirty = false;
            Config.save(this);
        }
    }

    public void renderHud(Draw d) {
        if (!platform.inWorld()) {
            return;
        }
        SelfTest.count("hud");
        pollKeys();
        for (Module m : overlays) {
            if ((m.enabled() || (m == gpuMobs && gpuMobs.testing())) && platform.supports(m.id)) {
                ((Module.WorldOverlay) m).renderWorld(d, platform);
            }
        }
        boolean editing = menu.isEditingHud();
        for (HudModule widget : widgets) {
            if (widget.enabled() && platform.supports(widget.id)) {
                widget.renderAt(d, platform, editing);
            }
        }
        renderToast(d);
        UpdateNotice.render(d, platform, -1, -1, accent());
        Module sj = module("smooth_join");
        joinScreen.render(d, platform, accent(), sj != null && sj.enabled());
    }

    /** While F3 is open: DART Client's own debug panel, if Better F3 is on. Returns true if it drew. */
    public boolean renderDebug(Draw d) {
        Module m = module("better_f3");
        if (m == null || !m.enabled() || !platform.inWorld()) {
            return false;
        }
        ((net.peregrine.client.core.modules.BetterF3) m).draw(d, platform);
        return true;
    }

    /** button: 0 = left, 1 = right. */
    public void onMouseButton(int button) {
        SelfTest.count("mouse");
        if ((button != 0 && button != 1) || !platform.inWorld() || !platform.showing(Platform.Screen.NONE)) return;
        Deque<Long> q = button == 0 ? leftClicks : rightClicks;
        long now = System.nanoTime();
        expireClicks(q, now);
        q.addLast(now);
        if (button == 0) {
            ReachHud reach = (ReachHud) module("reach");
            ComboHud combo = (ComboHud) module("combo");
            if (!reach.enabled() && !combo.enabled()) return;
            double distance = platform.targetDistance();
            if (distance >= 0 && Double.isFinite(distance)) {
                if (reach.enabled()) reach.hit(distance);
                if (combo.enabled()) combo.hit();
            }
        }
    }

    private static void expireClicks(Deque<Long> clicks, long now) {
        while (!clicks.isEmpty() && now - clicks.peekFirst() >= 1_000_000_000L) clicks.removeFirst();
    }

    public int cps(int button) {
        Deque<Long> q = button == 0 ? leftClicks : rightClicks;
        expireClicks(q, System.nanoTime());
        return q.size();
    }

    /** Draws the custom crosshair (adapters call this instead of Minecraft's when it's on). */
    public void renderCrosshair(Draw d) {
        ((Crosshair) module("crosshair")).render(d, platform);
    }

    /** How much to divide the field of view by (1 = no zoom). */
    public double zoomDivisor() {
        Zoom zoom = (Zoom) module("zoom");
        double d = zoom != null ? zoom.divisor(platform) : 1.0;
        SelfTest.count(d != 1.0 ? "zoom-active" : "zoom-hook");
        Hooks.zoomNow = d;
        return d;
    }

    /** For version adapters' hooks: is this module switched on? */
    public boolean on(String id) {
        if (SelfTest.ACTIVE) SelfTest.count("on:" + id);
        Module m = module(id);
        return m != null && m.enabled();
    }

    public void shutdown() {
        stats.close(platform);
        for (Module m : modules) {
            m.shutdown(platform);
        }
        Config.save(this);
    }
}
