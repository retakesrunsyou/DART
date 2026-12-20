package net.peregrine.client.core;

import java.util.HashMap;
import java.util.Map;

/** Each row corresponds to eight cells in the sheet built by tools/make_menu_icons.py. */
enum Icons {
    GRID, GAUGE, MODS, SUN, LAYERS, CUBE, SHIRT, PEOPLE,
    KEYBOARD, SLIDERS, HUD, NEWS, SEARCH, STAR, CLOSE, BACK,
    SWORD, PENCIL, ARROW, EYE, SHIELD, BED, PICK, ARMOR,
    FRAME, HILLS, CROSSHAIR, CLOCK, CHART, COMPASS, CHAT, BAR,
    STARS, PRISM, HALO, FLAME, SPARK, JUMP, BOLT, TARGET,
    TRAIL, MOON, WEATHER, FOG, HAND, POTION, HEART, DROP,
    NOTE, SPEAKER, MIC, CAMERA, VIDEO, PIN, SERVER, SIGNAL,
    LIST, WINDOW, TERMINAL, PULSE, PIE, GEM, TOTEM, RELOAD;

    private static final Map<String, Icons> MODULES = new HashMap<>();

    private void assign(String... names) {
        for (String name : names) {
            MODULES.put(name, this);
        }
    }

    static {
        SWORD.assign("old_animations", "swing_speed", "knives", "combo");
        CUBE.assign("menu_3d", "block_count", "block_info", "item_physics", "place_animation", "item_switch");
        BAR.assign("action_bar", "boss_bars", "smooth_hotbar", "xp", "tab_list");
        STARS.assign("ambience", "fewer_particles", "glint_color", "shiny_potions");
        SHIELD.assign("anti_leak", "no_hurt_cam", "durability_alert", "nick_hider");
        BED.assign("anti_afk");
        PICK.assign("pickaxe_look", "area_miner");
        ARMOR.assign("armor");
        ARROW.assign("arrows", "flight_boost", "fly_stop", "reach", "toggle_sprint", "toggle_sneak");
        RELOAD.assign("auto_reconnect", "smooth_join");
        GAUGE.assign("benchmark", "fps", "boost", "speed");
        TERMINAL.assign("better_f3", "quick_commands");
        HILLS.assign("biome", "hide_plants", "hd_look");
        FRAME.assign("block_outline", "hitboxes", "chunk_borders", "borderless", "stretched", "no_menu_blur");
        CHAT.assign("chat", "chat_size", "screen_text", "own_nametag");
        PIN.assign("coords", "chunk", "waypoints", "nether_coords");
        LAYERS.assign("chunk_fade", "packs", "clean_overlays", "schematic", "shulker_preview", "frame_gen");
        FLAME.assign("low_fire", "clear_lava");
        DROP.assign("clear_water", "saturation", "hit_color");
        WEATHER.assign("clear_weather");
        SPEAKER.assign("click_sounds", "sound_filters");
        VIDEO.assign("clips");
        CLOCK.assign("clock", "day", "stopwatch", "session", "tnt_timer", "cooldowns", "time_changer");
        COMPASS.assign("compass", "rotation");
        SHIRT.assign("cosmetics");
        KEYBOARD.assign("keystrokes", "cps");
        CROSSHAIR.assign("crosshair");
        MOON.assign("custom_sky", "static_sky");
        PRISM.assign("effect_presets", "viewmodel_fx");
        POTION.assign("effects", "potion_count");
        EYE.assign("entity_culling", "freelook", "snaplook", "zoom", "custom_fov", "static_fov");
        FOG.assign("fog", "clean_edges");
        HEART.assign("health", "food");
        SUN.assign("fullbright", "light", "light_engine");
        HALO.assign("halo");
        HAND.assign("hand_aura", "hand_position");
        SPARK.assign("hit_effects");
        GRID.assign("inventory_hud", "inventory_tweaks", "item_tracker", "smooth_inventory");
        JUMP.assign("jump_circles");
        BOLT.assign("kill_effects", "zero_delay");
        NOTE.assign("music", "lyrics");
        WINDOW.assign("main_menu", "pause_menu", "clean_menus");
        CHART.assign("memory", "mc_tiers");
        TRAIL.assign("motion_blur", "trail");
        GEM.assign("ore_outline");
        PIE.assign("pie_chart");
        SIGNAL.assign("ping");
        PEOPLE.assign("players", "profile", "skeletons", "gpu_mobs");
        LIST.assign("scoreboard");
        SERVER.assign("server");
        TOTEM.assign("small_totem", "totems");
        PULSE.assign("stable_fps");
        CAMERA.assign("steady_camera");
        TARGET.assign("target_ring", "target");
        MIC.assign("voice");
    }

    static Icons of(Module m) {
        return MODULES.getOrDefault(m.id, m instanceof HudModule ? HUD : SLIDERS);
    }

    void draw(Draw d, int x, int y, int size, int color) {
        if (!d.hasTextures()) {
            MenuIcons.draw(d, name().toLowerCase(java.util.Locale.ROOT), x, y, size, color);
            return;
        }
        float u = (ordinal() % 8) / 8f, v = (ordinal() / 8) / 8f;
        d.texture(Draw.GUI + "modules.png", x, y, size, size, u, v, u + 0.125f, v + 0.125f, color);
    }
}
