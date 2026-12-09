# Light Client

**Fast to launch. Faster to play.** A Minecraft: Java Edition launcher for Windows and Linux.

Light Client brings the Peregrine launcher and in-game client together under a new name.
Existing instances and client settings continue to use their Peregrine storage paths.

## What it does

**The launcher**
- A flat near-black look with a white accent, hairline borders and small corners. Pick another accent or theme
  (Light, Dusk, Midnight, Day) in Settings
- A **customizable main menu** in game: click the wrench in the top right, then drag any button (Singleplayer,
  Multiplayer, Settings, Locker...) anywhere on screen or hide it with its ×. Hidden buttons wait in a tray at the top
  to bring back, Reset restores the default, and the layout is saved in `title-layout.txt` beside the client's config
- A **side panel** with every page by name (Home, Library, Instances, Mods, Clips, Locker, Friends, Profiles,
  Settings) and you at the bottom; hide it with the button next to the name
- **Library**: one instance at a glance. Its version, loader and performance status, Play / Update All / Add Mods,
  and its optimization mods with their icons and versions, each with a checkbox to switch it for that instance.
  After you play it shows how the game ran: your average FPS and how low it dipped
- **Home** leads with the featured server, **BunnyMC** (bunnymc.org): Play starts Minecraft straight into it
- **Recent**: the server you played last, big, with its live player count, MOTD and ping, and a Play
  button that starts Minecraft straight into it. Your other recent servers sit underneath
- **Friends**: your Xbox friends (the list Minecraft uses for Realms and Bedrock), who's online, and
  adding people by gamertag. The top bar shows your head and how many friends are online
- **Home** for your instances, **Mods & packs** for mods, resource packs, shaders and modpacks, and a side panel
  that tucks away with the button at the bottom
- **Peregrine extras on every Fabric instance**: AppleSkin, Enchantment Descriptions, Not Enough Animations,
  Continuity, Simple Voice Chat and 3D Skin Layers (skins with real 3D outer layers), kept up to date like the performance mods, plus the MakeUp Ultra Fast shader pack
  ready to switch on (shaders start off). Turn the whole set off in Settings, or one mod off in Content
- **One launcher at a time**: opening Peregrine again brings the open window to the front instead of starting a second copy
- **Recommended mods** in one click: 3D Skin Layers, LambDynamicLights and Wavey Capes
- **Locker**: try on skins and capes on your turning player, then wear them. Keep a collection of skins (from files, or
  copied from any player by name) and put one on your Minecraft account with classic or slim arms, switch your official
  Minecraft capes, pick your Peregrine cape, and choose the game's main menu background (featured ones or your own picture)
- **Your own cape** (shows in 26.1): Locker → Capes → **Make your own**, then pick a picture, GIF or short video. Pictures
  stay sharp up to 4K (a 4096 × 2048 cape); GIFs and videos (their first 8 seconds) move in game, as sharp as fits
  their length. Elytra use it too. Other Peregrine players see it too, once the Peregrine service's safety check has passed a smaller copy (nudity, sexual content, gore and hate symbols are refused); you can hide or report anyone else's, or turn them off. Videos use
  ffmpeg when it's installed, otherwise Qt's own player
- **Profiles**: share your setup under your Minecraft name (only when you press Share), and look up a friend's to grab their
  mods, resource packs and shaders from Modrinth and, if you like, their in-game mod settings. See [profiles/README.md](profiles/README.md)
- **Folders** on every instance: Schematics, Screenshots, Worlds, Resource packs, Shaders, Mods and Mod settings, one click away
- **Shaders**: add a shader pack and Iris comes along to run it; switch shaders on or off per instance
- **Seasonal touches**: bats and a harvest moon in October, snow in December

**Makes the game faster**
- **Performance mode**: Sodium, C2ME, Lithium, FerriteCore, ModernFix, Iris, Entity Culling,
  ImmediatelyFast, ScalableLux and Clumps, each picked for the instance's exact Minecraft version and loader,
  checked for updates daily, and swapped automatically when you change version. The launcher also searches
  Modrinth for additional open-source, client-compatible optimizations that match the instance version and
  loader, then matches their published feature descriptions to the detected CPU, memory and graphics hardware.
  It keeps stable releases only and checks required mod metadata for conflicts before use.
- **Hardware-aware setup**: reads CPU, memory and graphics locally, then recommends video settings, heap size and
  Java garbage collection for that device. Recommendations stay editable per instance.
- **Smooth joining**: the game gets a hardware-sized memory budget (never more than 5.5 GB, leaving room for the
  operating system and integrated graphics) and more JIT compiler threads, and on 26.1 a short loading screen stays up after you join
  until the chunks around you are built, so the first minutes in a world don't stutter
- **One accent colour**: the colour you pick in the launcher is the in-game menu's colour too
- **Fast game settings** the first time you play: Fast graphics, no clouds or entity shadows,
  smooth lighting and biome blend off, V-Sync off, and a render distance matched to the detected hardware (your later changes are kept)
- **Stable FPS** in game: when FPS dips on a busy server, particles, entity distance and then
  render distance ease off a step at a time, and come back once it's smooth again
- If a performance mod ever crashes the game, it's switched off for that instance automatically
- Tuned **Java settings**: memory and garbage collection to cut lag spikes (optional low-pause
  mode), a JIT compiler allowed to optimise Minecraft's biggest methods, huge memory pages, and a
  shader cache that survives between launches. On Java 25 (Minecraft 26.1+) **smaller Java objects**
  (compact object headers) for less memory use and fewer cleanup pauses; on Windows the game gets
  **CPU priority** over background apps. Launches skip re-checking files that haven't changed
- **Graphics driver boost** for AMD, Intel and NVIDIA, and dedicated-GPU mode for laptops
- **Flight boost** in creative and spectator, and an **Inventory HUD** that shows your whole inventory anywhere on screen
- Uses **Feral GameMode** automatically if you have it

**Measured** (same world, same spot, render distance 8, Minecraft's
own settings vs performance mode, on a test machine with no graphics card, so the game is
drawn in software; real graphics cards usually gain more from Sodium):

| Minecraft | Vanilla | Performance mode | |
|---|---|---|---|
| 26.3 | 12-13 FPS | 24-28 FPS | about 2x |
| 26.1 | 11 FPS | 18-19 FPS | about 1.7x |
| 1.21.11 | 17-18 FPS | 28-31 FPS | about 1.7x |
| 1.21.1 | 37-38 FPS (lows 16) | 42-44 FPS (lows 28) | lows +70% |

**In-game menu (Light Client)**
- **Starting screen**: a vertical navigation dock over your chosen background with Singleplayer, Multiplayer,
  Client menu, Settings, Quit, and direct access to your last server. Open **What's new** from the starting
  screen, Right Shift menu, or launcher. The **Locker** button slides in your capes, skins and backgrounds:
  try a skin on and wear it, without leaving the game. **Adjust** your own picture like the HUD editor: drag it,
  resize it from the corners or with the scroll wheel, snap it to the middle or the edges, show the whole
  picture, darken it, and switch its slow drift on or off
- Press **Right Shift** in game for the Peregrine menu, a frosted glass window with a sidebar that drops down:
  - **Modules** (HUD, Utility, Visuals, Performance): every built-in mod as a tile with its icon, a green
    **Enabled** / red **Disabled** bar to switch it and a gear for its options; star your favourites to keep them first
  - **Modules → Performance** offers Low-end, Balanced, and High-end Stable FPS presets. Open
    **Performance modules** for the individual controls. High-end preserves your render distance when FPS dips.
  - Every feature's page works like Lunar's: search its settings, a small arrow resets any one of them, and colours
    come from a full picker (any colour, opacity, or RGB) — block outline, hitboxes, hit color, glint, fog, crosshair
    and waypoints included. HUD items have their whole look on their page too: size, text, label, background and
    border colours, border thickness, corners, shadow, outline, [brackets] and your own label text
  - **Style all** (Settings): one look for every HUD item at once. **Profiles**: save every feature's settings as a
    profile (PvP, building...) and switch between them. The accent colour can be any colour, and the launcher takes it too
  - New: **Chat** (timestamps, repeated messages stacked with a count, background opacity), **Snaplook** (hold V to look
    behind you), **Clean overlays** (no pumpkin mask or powder snow frost) and a crosshair you **draw pixel by pixel**
  - **Edit HUD**: drag items (they snap to the centre, the edges and each other), resize from the corner or with the
    scroll wheel, right-click for colours (any colour from the picker, or RGB), background, shadow and more; the
    **Mods** button in the middle goes back
  - **Mods**, **Shaders** and **Resource packs**, each with **Installed** (switch on or off, remove, open the folder)
    and **Browse** (search Modrinth and install, matched to your Minecraft version, with the mods they need)
  - **Locker** (capes and skins, on your turning player) and **Friends** (who's online and what they're playing)
  - **Schematics**: put .litematic, .schem (WorldEdit) or .nbt (structure block) files in the instance's
    schematics folder, place one at your feet, then move it, turn it, mirror it and build one layer at a
    time. Outlines show what's missing (blue), the wrong block (red) and blocks turned the wrong way (orange),
    with how much is built and the blocks you still need next to what's in your inventory. A small HUD item
    shows your progress and which block goes where you're looking
  - **Voice chat**: start a party and share its 6-letter code, or join a friend's; talk on any server or
    world (up to 8 players). Your mic turns on when you speak, or use push to talk (V); mute with a key,
    and a HUD item shows who's talking
  - **Keybinds** to set every key in one place, and **Settings** (accent color and more)
- **A keybind for every feature**: set it on the feature's options page, then press it in game to switch it on or off
- FPS, coordinates, keystrokes, CPS, armor status and potion timers, placed anywhere you drag them
- Zoom, toggle sprint and sneak, fullbright, compass, biome, memory, clear weather and 40 more
- **Particles**: Normal, Semi, Strong or Hide for each kind (potions, splash potions and XP bottles, lava, explosions, hits, ...)
- **Hitboxes** without F3+B: pick which things show them (XP orbs and items off by default), their color, and whether the look line shows
- **Hit color** for mobs and for crit sparks, **no hurt camera shake**, **low fire**, **1.7 animations**
- **Small totem**: a smaller totem in your hand, and a smaller one flying at you when it pops
- **Fog** (off, or in your color), **clear water** and **clear lava**, each its own feature
- **Block outline**: the color, opacity and (on 1.21.11+) thickness of the outline on the block you look at
- **Ore outline**: one glowing outline around each ore vein you can see, in the ore's color (never through walls), with a switch per ore
  (never through walls)
- **Swing speed** (only on your screen), **static sky** (clouds, sun, moon and stars stay still),
  **chunk animation** (new chunks fade in, 1.21.11+), **sound filters** (explosions, rain, footsteps, mobs and more)
- **Anti-AFK**: after you've been idle, jumps, swings and looks around now and then (check the server's rules)
- **Waypoints** per server and dimension, shown over the world with their distance (a death point is added for you),
  and a **TNT countdown** over lit TNT
- **Nick hider** (your name shows as something else on your screen), **time changer**, **glint color**,
  **shiny potions**, **stretched resolution** (4:3, 5:4, 16:10 or 3:2, with a strength slider and an option to stretch the HUD too), **hand position** (move, turn, resize each hand) and **hide plants**
- **Quick commands**: up to four keys that send a command like `/home`
- **Titles**, **action bar** and **boss bars**: resize, move or hide each one; **compact tab list** with ping as numbers;
  **shulker preview**; **Better F3**; **MC Tiers** next to names; **smooth hotbar**; **borderless fullscreen**
- **Peregrine capes and badges**: pick your cape (Falcon, Violet, Ember, Starry night, Pumpkin, Frost) under
  Cosmetics. Everyone playing with Peregrine sees the falcon by each other's names and each other's capes,
  automatically (switch it off in Settings). Special badges (dev, staff, supporter, early) come from
  [`cosmetics.json`](cosmetics.json); get a player's ID with **Copy ID** on the launcher's Accounts page
- **Item switch**: a smoother, quicker or snappier hand when you change items
- **Smooth inventory** (on by default): inventories and chests grow in and shrink away, the slot highlight glides, and items
  you swap with the number keys fly to their new slot. Optional **see-through inventory**: dark glass with grey slots instead
  of the texture (inventory, chests, barrels, shulker boxes, dispensers and hoppers)
- **Motion blur** (off by default): a soft trail when you turn, with a strength slider (every version except 1.21.2 to 1.21.5)
- **Block place animation** (on by default): blocks you place grow into place from the middle, on every version
- **Knives** (26.1, beta): your sword becomes a knife held in your own arm, shooter style: karambit, butterfly knife,
  bayonet, combat knife, nomad, skeleton knife or push dagger, in 12 finishes or your own colors. A flourish when you pull
  it out, slashes that switch sides, uppercuts, an overhead chop every third hit, stabs and lunges on crits, four inspects
  (F) and little fidgets when you stand still. Move, turn and resize the knife in your hand, or hide your arm
- **Zero delay** (26.1, beta): end crystals disappear the moment you hit them and respawn anchors the moment you blow
  them up, so the next one goes down right away (they come back if the server says no). Optional instant clicks and hotbar
  keys (some anti-cheats flag these) and less input lag when your graphics card is the limit. Minecraft's miss delay is kept
- **Auto reconnect** (26.1): kicked for being idle, a server restart or a dropped connection? You're put back in by
  yourself after a few seconds, each later try waiting twice as long (up to 5 minutes). A button on the disconnected screen
  shows the countdown and stops it. Never after a ban or a login somewhere else
- **Area miner** (26.1, singleplayer only): mark two corners, stand on a top corner and turn it on: it clears the box
  between them layer by layer, with a normal pickaxe (1x1) or a tool that mines 3x3. It fills in lava and water it
  uncovers, lays blocks from your off hand where the ground is missing, picks the best tool from your hotbar, eats when
  hungry, and stops by itself when your tool is nearly broken, your inventory is full or something goes wrong
- **Clips** (26.1), like Medal: an always-on replay buffer that records the game (HUD and chat included, and the game's
  sound, on Linux and Windows) using your graphics card's video encoder when it can. F8 saves the last 30 seconds; its settings save
  the last 1, 2, 5, 10 or 30 minutes, an hour, the whole day or everything since the game started, keep up to 24 hours
  (or the whole session; 30 minutes and at most 10 GB of disk to start with), your microphone mixed in, pick 720p/1080p/window size at 30 or 60 FPS, and clip by themselves when you die or get a
  kill. On Windows the game's sound comes from a "Stereo Mix" recording device (switch it on under Sound settings →
  Recording devices if it's hidden); without one, clips record your microphone and the picture. The launcher's **Clips** page shows your clips and every instance's screenshots: watch, trim, rename, delete,
  copy screenshots. It sets up ffmpeg (which does the recording) for you
- **3D menu** (26.1): Peregrine's menu and the pause menu on a floating glass panel: it tilts toward your mouse, or
  stays put in the world where you opened it while you walk and look around (your crosshair points and clicks). Alt +
  drag moves the panel (in the world: hold Alt and look where you want it), Ctrl + scroll resizes it. Drag the pause
  menu's buttons onto each other to rearrange them
- **Click sounds** (26.1): a soft, deep creamy-keyboard sound for every key you press (and a lighter one as it comes
  back up), a deeper spacebar, chunkier big keys, and muted mouse clicks. Pick your own sound for letters, numbers,
  space, big keys, other keys and each mouse button under Settings → Click sounds in the launcher
- **HD look** (26.1): a crisper picture: sharpening that adapts to each spot (no halos on edges), local clarity and
  vibrance, with a slider for each. Applied to the world only, so text and the HUD stay clean
- **Frame generation** (26.1, beta, off by default): shows 2x, 3x or 4x the frames the game draws. Between real frames
  the last one is shown again, turned to where your view is heading, evenly spaced, while your HUD and hand stay put,
  so turning looks smoother when your FPS is below your screen's refresh rate. Fast flicks can blur at the edges. It
  changes how frames reach the screen, so switching it on or off takes effect the next time the game starts
- **Skeleton look** (26.1): every player, you included in third person, drawn as a realistic 3D human skeleton in real human
  proportions (a life-size skull on a visible neck, long arms reaching mid-thigh; skull with sockets, teeth and jaw, a curved spine, twelve pairs of ribs, shoulder blades, pelvis, hands and feet) that moves
  exactly like the player does, and your first-person arm as bone. Held items stay in their hands; armor optional. Only
  on your screen, with less detail for players further away so it stays smooth
- **Pickaxe look** (26.1): your pickaxe drawn as a glowing star wand with drifting sparkles, or a peppermint axe with a
  candy-cane handle and a round peppermint blade (original designs), in first and third person. It still mines like the
  pickaxe it is, and only you see it
- **Benchmark** (26.1, beta): a one-minute flight round where you stand (only the camera moves, so it's fine on servers)
  that measures average FPS, 1% and 0.1% lows, stutters and memory clean-ups, and keeps every run in
  `peregrine-benchmarks.txt` so you can compare settings and mods
- **Performance boost** (26.1, on by default): **world resolution** (draw the world at 85, 75, 66 or 50% and scale it up
  smoothly, while your hand, HUD and menus stay sharp: a big FPS gain on weaker graphics), fewer frames while the game
  isn't the window you're using, a cap on particles so explosions and crystal fights stay smooth, and chests, signs and
  banners drawn up to 32 blocks (you choose)
- **Crosshair hit timing**: the custom crosshair turns your ready color just before your next hit lands at full strength,
  early by your reaction time. Take the reaction test from its settings to measure yours
- **Viewmodel effects** (26.1, beta): your hand and what it holds see-through like glass, as a hologram or glowing, with
  afterimages when you swing (everything you hold, swords only, or swords and axes). First person only
- **Rainbow block outline**, a little thicker, on by default
- **Music activity**: the song you're playing on Spotify, YouTube or any music app, with its cover, artist and time
  left (Linux and Windows; Spotify and Music on macOS)
- **Armor status**: top to bottom or left to right, with durability as a number, a percentage, a bar, a bar and number, or hidden
- More HUD items: **cooldowns**, an **item counter** for the items you pick and a **profile** with your head
- **Keep packs out of menus** (on by default): resource packs you add change blocks, items, mobs and the HUD while
  you play, but not the title screen, buttons, menu backgrounds, fonts or splash texts
- **Edit HUD** like Lunar: drag items (they snap to the screen and to each other), resize from the corner or with the
  scroll wheel without them jumping at the screen edge, right-click for colors and **RGB text** (a rainbow that flows
  letter by letter, at the speed you pick). Esc or Enter saves; right-click empty space for Reset all
- One-line items (FPS, CPS, Ping...) can read `FPS 120`, `120`, `FPS: 120` or `[FPS: 120]`; Coordinates can be stacked or on one line, with each part switchable
- **Your own name tag** in third person, shown as `(Peregrine logo) | YourName`
- **Server**: the server's icon, then its name (or address)
- Every HUD item can have a **text outline**, a **border**, **rounded corners**, and on FPS, ping and memory
  **color-coded values**; keystrokes fade smoothly and can show sneak
- Resize the server's **scoreboard** and the **chat** (size only)
- **Inventory tweaks**: hold Shift and drag over items to move them all; scroll over an item to move one at a time
- Your client settings, and Minecraft's own (FOV, controls, sound, chat...), follow you to every instance and version
- A Peregrine main menu in place of Minecraft's title screen: your name and head, buttons with icons, Realms,
  Language and Accessibility, and a **Jump back in** card for the last server you played
- A Peregrine pause menu: a glass card with your head, the server and your ping, a big Resume, tiles for Modules,
  Options, the Locker and the rest of Minecraft's menu, and Leave
- A **Settings** tab in the in-game menu (Right Shift): the menu's background (solid, see-through or none), the main and pause
  menus, and quick switches for stretched resolution, the block place animation, the rainbow outline and capes
- **Zoom** up to 50x: hold the key, then scroll to zoom further in or out; the mouse slows down to match
- Works on every Minecraft version from 1.21 to 26.3, added to Fabric instances automatically (turn it off in Settings)

**Makes playing easier**
- Separate **instances**, each with its own version, mods, worlds, color and memory
- **Modpacks**: browse and install Fabric modpacks from Modrinth in one click
- **Add mods** from Modrinth right inside each instance, with required libraries handled for you
- **Mods** and **Resource packs** pages: browse Modrinth by category (optimization, utility, PvP, ...) and add to any instance
- Change an instance's version and your mods come along; new instances can bring over settings, packs and mods from another
- Turn mods, resource packs and shaders on or off
- **Microsoft login** with multiple accounts and your skin's face in the header
- **Customizable look**: Dusk, Midnight or Light theme, and any accent color
- Shows what you're playing on **Discord**: `Playing Java 1.21.11` and where (the menus, singleplayer, or the server's name), with the Peregrine logo and a link
- **System tray**: when you press Play the launcher tucks into the tray and comes back when the game closes. Click the tray icon to
  open it, or right-click for Play (your last instance) and **Quit**. Closing the window keeps it in the tray (change both in Settings)
- **Fit my screen** fills your screen but leaves the taskbar usable
- Opens instantly, works offline for anything already downloaded, and updates itself. When a new Peregrine is
  out, a card slides in on the main menu and in game so you know to restart the launcher

You need your own copy of Minecraft: Java Edition. Sign in with the Microsoft
account that owns it.

## Install

**Windows**

1. Download `Peregrine-Setup.exe` from the
   [latest release](https://github.com/retakesrunsyou/light-client/releases/latest) and run it.
   If Windows says it protected your PC, click **More info**, then **Run anyway** (the app isn't signed yet).
2. Open **Peregrine Launcher** from the desktop shortcut or the Start menu. No admin rights needed.

**Linux** (64-bit Intel or AMD)

1. Download `Light-Client-Linux-Setup` from the
   [latest release](https://github.com/retakesrunsyou/light-client/releases/latest).
2. Allow the file to execute in its Properties, or run `chmod +x Light-Client-Linux-Setup`. Open it to choose the install folder and shortcuts.

For a portable copy, run `Light-Client-x86_64.AppImage` directly.

Or with the installer script: download `peregrine-launcher.zip`, unzip it, open a terminal in the folder and run
`bash install.sh`. On Ubuntu, Mint or Debian it may ask you to install a couple of packages first and prints the exact command.

## Updating

Peregrine tells you when a new version is out. Click **Update now** and it
installs and restarts. Your instances, worlds, accounts and settings are kept.

## Troubleshooting

| Problem | Fix |
|---|---|
| Installer asks for `python3-venv` or `libxcb-cursor0` | Run the `sudo apt install …` line it prints, then run `bash install.sh` again |
| `Permission denied` | Run `bash install.sh` instead of `./install.sh` |
| AppImage won't open | Install `libfuse2` (`sudo apt install libfuse2`), or run it with `--appimage-extract-and-run` |
| `peregrine: command not found` | Log out and back in once, or open it from the app menu |
| Something else | [Open an issue](https://github.com/retakesrunsyou/light-client/issues) with the last lines the installer printed |

## Where your stuff lives

| What | Linux | Windows |
|---|---|---|
| Instances, worlds, game files, Java | `~/.local/share/peregrine/` | `%LOCALAPPDATA%\Peregrine\` |
| Settings and accounts | `~/.config/peregrine/` | `%APPDATA%\Peregrine\` |

To uninstall on Windows use **Apps > Installed apps > Peregrine Launcher**. On Linux delete the AppImage (or
`~/.local/bin/peregrine`), `~/.local/share/applications/peregrine.desktop` and the two folders above.

---

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.

## Credits for the custom skies

- Star and Milky Way maps: NASA/Goddard Space Flight Center Scientific Visualization Studio, *Deep Star Maps 2020*. Gaia DR2: ESA/Gaia/DPAC. Also Hipparcos-2, Tycho-2 and the Yale Bright Star Catalog.
- The Moon: NASA's Scientific Visualization Studio, *CGI Moon Kit* (Ernie Wright, Noah Petro), from the Lunar Reconnaissance Orbiter's camera (LROC) and laser altimeter (LOLA).
- The black hole is Peregrine's own ray-traced simulation (`tools/blackhole_raytrace.py`); the aurora, meteors and clouds are drawn by `tools/make_sky_art.py`.
