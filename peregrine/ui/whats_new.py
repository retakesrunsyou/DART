"""What's new: the latest changes, shown once after the launcher updates (and from Settings → Updates)."""
from PySide6.QtWidgets import QFrame, QHBoxLayout, QLabel, QScrollArea, QVBoxLayout, QWidget

from .. import VERSION, config
from .sheet import Sheet
from .theme import Theme

# Newest first: (version, title, what it does). Keep in step with the game's What's new page.
NOTES = [
    ("6.3.1", "Frame times", "The Library shows average FPS and 1% lows from individual frames. Hover over either number to see the slow frame counts."),
    ("6.3.1", "Rendering", "The HUD reuses labels and texture information. Custom FOV is available on every supported version."),
    ("6.3.1", "Launcher previews", "Clips loads previews as you scroll. The Locker keeps your selection when you resize the window."),
    ("6.3.0", "A new start screen", "The menu centers itself when you switch to fullscreen. Buttons press down under your cursor. Drag off a button before letting go to cancel."),
    ("6.3.0", "Make it fit", "Choose Edit, then drag a corner or scroll to resize any part of the title screen. Right-click to reset a single piece. Reset brings the whole menu back to the middle."),
    ("6.3.0", "Frame times", "Compare average FPS, 1% lows and stutters in the same scene. You can also try the experimental GPU batching options on supported versions."),
    ("6.2.0", "Hand glow", "Hand aura now lights the exact outline of both hands and whatever they hold, main hand and off hand. Pick Soft, Outline, Energy or Neon, two colors, the glow size, an inner light and the animation speed. Particles round the hand are still there if you want them."),
    ("6.2.0", "Entity culling", "Mobs, dropped items, chests, signs and banners hidden behind walls aren't drawn anymore, for more frames in bases, caves and farms. Players are left alone unless you turn that on."),
    ("6.2.0", "Livelier particles", "Hit sparks start white hot and cool to their color, bounce and skid when they land, embers and hearts sway as they rise, and trails bend smoothly."),
    ("6.1.0", "Previews", "Every effect and HUD item now has a small live preview on its settings page, so you can see a style or color before you go back in game."),
    ("6.1.0", "Moving skies", "Painted skies move now, each in its own way: nebula gas flows and breathes, embers rise through Crimson void, comets cross Deep space and light rays turn over the sunset."),
    ("6.1.0", "Four new skies", "Ringed planet, Eclipse, Thunderstorm and Alien twilight, each with something alive in it: a planet with its own moon, a turning corona, lightning, and two moons."),
    ("6.1.0", "Effect presets", "Angel, Inferno, Frost and Void set every effect to one matching look in a single switch."),
    ("6.1.0", "DART Client jump rings", "A new jump ring style with the logo in a turning ring, on every jump and every landing."),
    ("6.1.0", "Softer glows", "Glows no longer show a hard edge, and the moon's glow fades out smoothly."),
    ("6.0.0", "Effects", "There's a new Effects tab with trails, jump rings, hit sparks, damage numbers, kill effects, halos, a target ring, a hand aura and drifting particles. Each one has its own styles and colors, and none of them cost anything while they're off."),
    ("6.0.0", "Painted skies", "Eight new skies made just for DART Client. A sky paints itself the first time you pick it, so the download stays small."),
    ("6.0.0", "Custom sky everywhere", "Custom skies now work on every version from 1.21 on."),
    ("5.0.5", "Checked on every version", "Every module was run and checked in game on each Minecraft version. The pie chart works everywhere again, and on 26.3 world scale, skeletons, clear water and still clouds work again."),
    ("5.0.4", "Capes on 1.21", "On 1.21 to 1.21.11, picking a cape in game and sharing your own cape now reach other players. Voice chat, the skin locker and calls work there too."),
    ("5.0.4", "Custom sky on 1.21.11", "Custom skies show up on 1.21.11 now instead of quietly turning themselves off."),
    ("5.0.3", "Fireworks fixed", "Fireworks no longer crash the game when Particles is thinning things out."),
    ("5.0.2", "Capes for everyone again", "Every cape shows for other players again. The newer capes were being sent as \"no cape\", and your own cape no longer disappears for others while a better copy is uploading."),
    ("5.0.2", "Easier to pick up", "Calls ring in a small window over everything, even the game, with a chime. Answer with Enter, decline with Esc."),
    ("5.0.2", "New call screen", "Faces light up when someone talks, with clear mute, screen share, audio and hang up buttons. A small call bar stays on screen while the launcher is hidden."),
    ("5.0.2", "Clearer voice", "Calls now sound fuller (HD voice) and your mic is cleaned up: background noise, hum and desk bumps are filtered out and your level stays steady. Pick your mic and switch noise suppression under Audio."),
    ("5.0.1", "Your cape for everyone", "Other players now get your own cape at up to 2048 x 1024 (moving ones 1024 x 512, up to 120 frames: 60 fps for two seconds)."),
    ("5.0.1", "Joining servers", "The launcher now looks up a server's real address first, so Play no longer ends on an unknown host screen."),
    ("5.0.1", "Light cape for others", "Other players see your Light cape again (needs the profiles service updated)."),
    ("5.0.0", "Friends in game", "The in-game menu now has the launcher's Friends: text and call your friends without leaving Minecraft. The launcher has to be running."),
    ("5.0.0", "Sleeker capes", "Still capes are now 2048 x 1024 with clean edges, and moving capes run at about 30 frames a second."),
    ("5.0.0", "Eight new capes", "Aurora, Fragments, Dawn, Mint, Rose, Midnight, Sunbeam and Obsidian."),
    ("5.0.0", "Light Fragments", "Earn fragments each day and buy capes with them in the Locker."),
    ("5.0.0", "Your own cape", "Moving capes of your own can now go up to 60 frames a second and 240 frames."),
    ("4.2.0", "Grey and white", "The launcher, installers, updaters and game now share one neutral grey and white look."),
    ("4.2.0", "Lexend", "A bolder, rounder typeface used by the launcher, game menus and HUD."),
    ("4.2.0", "Light cape", "A new grey cape with the logo, and every cape is now 1024 px and sharp."),
    ("4.2.0", "Stacked Esc menu", "The pause menu now matches the main menu, with the music card kept below."),
    ("4.2.0", "More module options", "Text case, refresh rate, CPS, ping, memory, clock and Fullbright fade controls."),
    ("4.1.0", "Resizable mod menu", "Drag any edge or corner of the in-game menu to resize it, with a highlight and matching pointer."),
    ("4.1.0", "New Light logo", "A monochrome split-beam mark across the launcher, installers and game."),
    ("4.1.0", "More module controls", "Rename modules, choose keybind notifications and use finer sliders."),
    ("4.1.0", "Safer installers", "Windows installs roll back on failure; Linux gets the same uninstall screen."),
    ("4.0.0", "Graphical Linux setup", "A standalone installer and graphical updates with download progress."),
    ("4.0.0", "Rearrange the main menu", "Click the wrench in the game's main menu to drag any button anywhere or hide it. Reset puts everything back."),
    ("4.0.0", "Light look", "A flat near-black launcher with a white accent, hairline borders and small corners. The old Light theme is now called Day."),
    ("4.0.0", "Launcher refresh", "A clearer navigation rail, simpler controls and a redesigned Home page."),
    ("4.0.0", "In-game menu", "Simpler panels and controls, with the same motion and shortcuts."),
    ("4.0.0", "Inter throughout", "Inter is used in the launcher, installer, Minecraft menus and lyrics."),
    ("4.0.0", "Pause menu input", "Clicks follow the visible buttons during animations and on supported 3D pause panels."),
    ("4.0.0", "Skeleton Look", "Skeleton player models and first-person arms now work on Minecraft 1.21 and 1.21.1."),
    ("3.0.0", "Everything on every version", "Knives, viewmodel effects, skeletons, pickaxe looks, clips, zero delay, "
              "the benchmark, area miner, smooth join, world scale, HD look, frame generation, the 3D menu and custom skies "
              "now work on far more versions than just 26.1. A few still need newer versions; the launcher only shows what "
              "your version can run."),
    ("3.0.0", "New font", "The launcher now uses Inter everywhere, with even-width numbers so stats don't jump around."),
    ("3.0.0", "Fixes", "Fog off no longer crashes 1.21.6 to 1.21.11, saturation no longer turns the screen black on 1.21.1, "
              "the taskbar shows the new DART Client icon, and on Windows the launcher gets out of the way when the game starts."),
    ("2.2.4", "More 1.7", "1.7 animations now has the old sneak (the camera only dips a little, straight away) and sword "
              "blocking: hold right click with a sword."),
    ("2.2.4", "No fog means no fog", "Fog off now clears the fog at the edge of your view too, not just the sky."),
    ("2.2.4", "Fly stop", "When you let go of the keys while flying you stop, instead of sliding on. On by default; "
              "turn it off in the Camera tab."),
    ("2.2.4", "More modules on older versions", "Auto reconnect, click sounds, chat tweaks and clean overlays now work on "
              "1.21.1 to 1.21.11 and 26.2+, not just 26.1."),
    ("2.2.3", "Pause menu on every version", "The pause menu buttons work again on 1.21.x and 26.2 and newer, not just 26.1."),
    ("2.2.2", "Pause menu clicks", "Buttons in the pause menu work again if the mouse moves a little while you click. "
              "To move a button, hold it for a moment and drag."),
    ("2.2.1", "Friends", "Add other DART Client players by their Minecraft name, chat, and call them with voice "
              "and screen sharing. Everything is encrypted so only the two of you can read or hear it."),
    ("2.2.1", "Tidier mod menu", "Modules in tabs (PvP, HUD, World and more), an Only on button, a count of what's on, "
              "and a scrollbar you can drag. Pick roomy or compact rows and turn animations off in Settings."),
    ("2.2.1", "Settings in tabs", "The launcher's settings are split into Appearance, Game, Performance and so on."),
    ("2.2.1", "New Lyrics", "Lyrics are now 3D words in the world: around you, overhead, or on the floor. Pick the font, colours and animations."),
    ("2.2.1", "Move the chat and scoreboard", "Drag and resize both in Edit HUD."),
    ("2.2.1", "GPU players", "Players are drawn on the GPU too (GPU mobs), skin layers included."),
    ("2.2.0", "DART Client", "New name, logo and main menu."),
    ("2.2.0", "GPU mobs", "Mobs drawn on the graphics card for more FPS (experimental)."),
    ("2.2.0", "Faster with lots of items", "Far items, XP, item frames and displays are skipped."),
    ("2.2.0", "DART presets", "One-click FPS presets: Potato, Balanced, Max FPS, Quality."),
    ("2.2.0", "Saturation", "Make the world more vivid or greyer."),
    ("2.2.0", "Lyrics", "Synced lyrics on screen or in 3D, with word-by-word fill."),
    ("2.2.0", "Dropdown menus", "Pick options from a list."),
    ("2.2.0", "Holiday themes", "Seasonal colors with snow, fireworks, hearts or leaves."),
    ("2.2.0", "Music in the pause menu", "Current song with cover art and controls."),
    ("2.2.0", "New skies", "Realistic stars, sun and moon, lighter on FPS."),
    ("2.2.0", "Server icons", "Real server icons in the HUD and pause menu."),
    ("2.2.0", "Cleaner launcher", "Minecraft-style buttons and a still background."),
    ("2.2.0", "Faster game start", "ModernFix added to the FPS pack."),
    ("2.2.0", "Santa hat and bunny slippers", "In the Locker."),
    ("2.2.0", "Screenshots and clips", "Saved to Pictures and Videos."),
    ("2.1.3", "Pie chart", "Minecraft's own profiler pie chart as a HUD item you can move and size."),
    ("2.1.3", "Sliders", "Dragging a slider follows your mouse again."),
    ("2.1.2", "Sharper shared capes", "Other players see your cape twice as sharp, with every frame."),
]


def notes_widget() -> QWidget:
    """The notes as cards, newest first, in a see-through scroll area."""
    body = QWidget()
    body.setObjectName("newsBody")
    body.setStyleSheet("QWidget#newsBody { background: transparent; }")
    col = QVBoxLayout(body)
    col.setContentsMargins(0, 0, 6, 0)
    col.setSpacing(8)
    last = None
    for version, title, text in NOTES:
        if version != last:
            last = version
            col.addWidget(QLabel(f"Version {version}", objectName="faint"))
        card = QFrame(objectName="card")
        h = QHBoxLayout(card)
        h.setContentsMargins(12, 10, 12, 10)
        h.setSpacing(10)
        dot = QLabel("\u25CF")
        dot.setStyleSheet(f"color: {Theme.accent}; background: transparent;")
        h.addWidget(dot, 0)
        words = QVBoxLayout()
        words.setSpacing(2)
        t1 = QLabel(title)
        t1.setStyleSheet("font-weight: 600; background: transparent;")
        d = QLabel(text, objectName="muted")
        d.setWordWrap(True)
        words.addWidget(t1)
        words.addWidget(d)
        h.addLayout(words, 1)
        col.addWidget(card)
    col.addStretch()
    scroll = QScrollArea()
    scroll.setWidgetResizable(True)
    scroll.setFrameShape(QFrame.NoFrame)
    scroll.setStyleSheet("QScrollArea { background: transparent; } QScrollArea > QWidget > QWidget { background: transparent; }")
    scroll.viewport().setAutoFillBackground(False)
    scroll.setWidget(body)
    return scroll


class WhatsNewDialog(Sheet):
    def __init__(self, parent):
        super().__init__(parent)
        self.setWindowTitle("What's new")
        v = QVBoxLayout(self)
        v.setContentsMargins(24, 22, 24, 20)
        v.setSpacing(10)
        v.addWidget(QLabel("What's new", objectName="sheetTitle"))
        v.addWidget(QLabel(f"DART Client {VERSION}", objectName="sheetText"))
        scroll = notes_widget()
        scroll.setMinimumSize(460, 360)
        v.addWidget(scroll, 1)
        from .modern import PillButton
        row = QHBoxLayout()
        row.addStretch()
        ok = PillButton("Got it", "check", "primary")
        ok.clicked.connect(self.accept)
        row.addWidget(ok)
        self.set_default(ok)
        v.addLayout(row)


def show_if_new(win) -> None:
    """Once after each update: the notes for this version."""
    cfg = config.load()
    seen = cfg.get("seen_news", "")
    if seen == VERSION:
        return
    cfg["seen_news"] = VERSION
    config.save(cfg)
    if not seen:
        from .. import paths
        try:
            had = any(paths.INSTANCES.iterdir())
        except OSError:
            had = False
        if not had:
            return   # a fresh install: nothing has changed for them yet
    WhatsNewDialog(win).open()
