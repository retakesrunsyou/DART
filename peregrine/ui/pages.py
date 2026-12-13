"""Pages: Home (instances), Content, Settings and Accounts. Modpacks lives in browse.py."""

import os

from PySide6.QtCore import QAbstractAnimation, QEvent, QObject, QSize, Qt, QUrl, Signal
from PySide6.QtGui import QDesktopServices
from PySide6.QtWidgets import (
    QColorDialog, QComboBox, QFileDialog, QFrame, QGridLayout, QHBoxLayout,
    QLabel, QLineEdit, QPushButton, QScrollArea, QSlider,
    QStackedWidget, QVBoxLayout, QWidget,
)

from .. import display
from .. import CLIENT_ID, DISCORD_APP_ID, UPDATE_REPO, VERSION, auth, config, game, instances
from .theme import ACCENTS, THEME_NAMES, Theme, avatar_pixmap, icon, icon_pixmap, logo_pixmap, on_color, tint
from .widgets import Segmented, Toggle


class _SmoothWheel(QObject):
    """Mouse-wheel scrolling that glides instead of jumping a notch at a time.
    Touchpads (which already scroll smoothly, pixel by pixel) are left alone."""

    def __init__(self, area):
        super().__init__(area)
        self.area = area
        self.target = None
        from PySide6.QtCore import QEasingCurve, QVariantAnimation
        self.anim = QVariantAnimation(self, duration=260, easingCurve=QEasingCurve.OutCubic)
        self.anim.valueChanged.connect(lambda v: self.area.verticalScrollBar().setValue(round(float(v))))

    def eventFilter(self, obj, e):
        if e.type() != QEvent.Wheel or not e.pixelDelta().isNull() or e.modifiers():
            return False
        from .modern import animations_on
        bar = self.area.verticalScrollBar()
        dy = e.angleDelta().y()
        if not dy or bar.maximum() <= 0 or not animations_on():
            return False
        start = bar.value()
        base = self.target if (self.target is not None and self.anim.state() == QAbstractAnimation.Running) else start
        self.target = max(bar.minimum(), min(bar.maximum(), base - dy / 120 * 110))
        self.anim.stop()
        self.anim.setStartValue(float(start))
        self.anim.setEndValue(float(self.target))
        self.anim.start()
        return True


def scroll(content: QWidget) -> QScrollArea:
    area = QScrollArea()
    area.setWidgetResizable(True)
    area.setFrameShape(QFrame.NoFrame)
    area.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
    content.setObjectName("scrollBody")
    area.setWidget(content)
    area._smooth = _SmoothWheel(area)
    area.viewport().installEventFilter(area._smooth)
    return area


def clear(layout) -> None:
    while layout.count():
        item = layout.takeAt(0)
        if item.widget():
            item.widget().hide()  # gone at once, not when Qt gets round to deleting it
            item.widget().deleteLater()
        elif item.layout():
            clear(item.layout())
            item.layout().deleteLater()


def icon_button(name: str, tip: str, color: str = None) -> QPushButton:
    b = QPushButton(objectName="icon")
    b.setIcon(icon(name, color, 18))
    b.setIconSize(QSize(18, 18))
    b.setToolTip(tip)
    b.setCursor(Qt.PointingHandCursor)
    return b


def page_header(title: str, sub: str = "", back=None, chip: str = None) -> QHBoxLayout:
    """A page's top: a small chip ('● HOME'), a big heavy title and a line under it."""
    from .modern import big_title, ResponsiveRow
    row = ResponsiveRow()
    if back:
        b = icon_button("back", "Back", Theme.p["text"])
        b.setIconSize(QSize(22, 22))
        b.clicked.connect(back)
        row.addWidget(b, 0, Qt.AlignTop)
        row.addSpacing(6)
    col = QVBoxLayout()
    col.setSpacing(10)
    col.addWidget(big_title(title))
    if sub:
        s = QLabel(sub, objectName="muted")
        s.setWordWrap(True)
        col.addWidget(s)
    row.addLayout(col, 1)
    return row


def last_played(when) -> str:
    """'Played 5 minutes ago', 'Played yesterday', 'Never played'."""
    import time
    if not when:
        return "Never played"
    ago = max(0, time.time() - float(when))
    if ago < 90:
        return "Played just now"
    for size, unit in ((86400 * 30, "month"), (86400 * 7, "week"), (86400, "day"), (3600, "hour"), (60, "minute")):
        if ago >= size:
            n = int(ago // size)
            if unit == "day" and n == 1:
                return "Played yesterday"
            return f"Played {n} {unit}{'s' if n > 1 else ''} ago"
    return "Played just now"


def empty_state(icon_name: str, title: str, text: str) -> QWidget:
    """A centred icon, heading and line of help, for pages with nothing on them yet."""
    box = QWidget()
    col = QVBoxLayout(box)
    col.setContentsMargins(0, 36, 0, 0)
    col.setSpacing(8)
    tile = QLabel(objectName="emptyIcon")
    tile.setFixedSize(56, 56)
    tile.setAlignment(Qt.AlignCenter)
    tile.setPixmap(icon_pixmap(icon_name, Theme.accent, 26))
    col.addWidget(tile, 0, Qt.AlignHCenter)
    col.addSpacing(4)
    head = QLabel(title, objectName="h2")
    head.setAlignment(Qt.AlignCenter)
    col.addWidget(head)
    body = QLabel(text, objectName="muted")
    body.setAlignment(Qt.AlignCenter)
    body.setWordWrap(True)
    col.addWidget(body)
    return box


# Files the launcher adds itself, shown with friendly names in Content.
BUILT_IN = {
    "peregrine-client-": ("DART Client", "Built in", "The Right Shift menu, HUD and DART Client main menu"),
    "fabric-api": ("Fabric API", "Required", "Needed by DART Client and most Fabric mods"),
}


KNOWN_MODS = {
    "sodium": "Sodium", "lithium": "Lithium", "ferritecore": "FerriteCore", "entityculling": "Entity Culling",
    "immediatelyfast": "ImmediatelyFast", "modernfix": "ModernFix", "dynamicfps": "Dynamic FPS",
    "moreculling": "More Culling",
    "iris": "Iris Shaders", "modmenu": "Mod Menu", "clothconfig": "Cloth Config", "sodiumextra": "Sodium Extra",
    "indium": "Indium", "lambdynamiclights": "LambDynamicLights", "continuity": "Continuity",
    "appleskin": "AppleSkin", "xaerominimap": "Xaero's Minimap", "xaerosminimap": "Xaero's Minimap",
    "journeymap": "JourneyMap", "jei": "Just Enough Items", "rei": "Roughly Enough Items",
    "zoomify": "Zoomify", "betterf3": "BetterF3", "fabricapi": "Fabric API", "c2me": "C2ME",
    "krypton": "Krypton", "noisium": "Noisium",
}


def pretty_mod_name(filename: str) -> str:
    """'sodium-fabric-0.8.13+mc1.21.1.jar' -> 'Sodium'."""
    import re
    base = re.sub(r"\.(jar|zip)(\.disabled)?$", "", filename)
    parts = re.split(r"[-_ ]", base)
    words = []
    for part in parts:
        if re.match(r"^v?\d", part) or part.lower() in ("fabric", "mc", "neoforge", "forge", "quilt"):
            if words:
                break
            continue
        words.append(part)
    key = "".join(words).lower()
    if key in KNOWN_MODS:
        return KNOWN_MODS[key]
    return " ".join(w[:1].upper() + w[1:] for w in words) or base


def screen_resolution() -> tuple:
    """The main monitor's real resolution in pixels (not scaled), or (0, 0) if unknown."""
    from PySide6.QtGui import QGuiApplication
    screen = QGuiApplication.primaryScreen()
    if screen is None:
        return 0, 0
    size, ratio = screen.size(), screen.devicePixelRatio()
    return round(size.width() * ratio), round(size.height() * ratio)


TITLE_BAR = 40  # room for the game window's own title bar (logical pixels)


def work_area() -> tuple:
    """The part of the main monitor a normal window may use, in real pixels: the screen
    minus panels and taskbars, minus the window's title bar. A game window this size
    fills the screen but leaves the taskbar, the Super/Windows key and other apps usable."""
    from PySide6.QtGui import QGuiApplication
    screen = QGuiApplication.primaryScreen()
    if screen is None:
        return 0, 0
    area, ratio = screen.availableGeometry(), screen.devicePixelRatio()
    w, h = area.width(), area.height() - TITLE_BAR
    if w <= 0 or h <= 0:
        return screen_resolution()
    return round(w * ratio), round(h * ratio)


def sync_screen_size() -> None:
    """With "Fit my screen" chosen, keep the saved size matching the monitor's usable
    area (it may have changed since last time)."""
    cfg = config.load()
    if cfg.get("window_mode", "screen") != "screen":
        return
    w, h = work_area()
    if w and h and (cfg.get("width"), cfg.get("height")) != (w, h):
        cfg.update(width=w, height=h)
        config.save(cfg)


# ================================================================== home

class InstanceCard(QFrame):
    play = Signal(object)
    content = Signal(object)
    settings = Signal(object)
    delete = Signal(object)

    def __init__(self, inst, state: str = ""):
        super().__init__(objectName="card")
        self.inst = inst
        color = inst.color
        # The signature touch: each instance's own color as a stripe down the left edge.
        self.setStyleSheet(f"#card {{ border-left: 3px solid {color}; }}")
        self.setMinimumWidth(300)

        v = QVBoxLayout(self)
        v.setContentsMargins(18, 16, 16, 16)
        v.setSpacing(12)

        top = QHBoxLayout()
        top.setSpacing(12)
        tile = QLabel()
        tile.setFixedSize(42, 42)
        tile.setAlignment(Qt.AlignCenter)
        if inst.icon:
            from PySide6.QtGui import QPixmap
            tile.setPixmap(QPixmap(str(inst.icon)).scaled(42, 42, Qt.KeepAspectRatio,
                                                         Qt.SmoothTransformation))
        else:
            tile.setPixmap(icon_pixmap("folder", color, 20))
        tile.setStyleSheet(f"background: {tint(color, 0.16)}; border-radius: 7px;")
        top.addWidget(tile)
        names = QVBoxLayout()
        names.setSpacing(2)
        names.addWidget(QLabel(inst.name, objectName="h2"))
        names.addWidget(QLabel(inst.subtitle(), objectName="faint"))
        if inst.performance or inst.data.get("modpack"):
            badges = QHBoxLayout()
            badges.setSpacing(6)
            badges.setContentsMargins(0, 3, 0, 0)
            if inst.performance:
                badge = QLabel("Performance", objectName="badge")
                badge.setToolTip("Speed-up mods for this version and fast settings, kept up to date")
                badges.addWidget(badge)
            if inst.data.get("modpack"):
                badges.addWidget(QLabel("Modpack", objectName="badge"))
            badges.addStretch()
            names.addLayout(badges)
        top.addLayout(names, 1)
        gear = icon_button("settings", "Instance settings")
        gear.clicked.connect(lambda: self.settings.emit(inst))
        trash = icon_button("trash", "Delete instance", Theme.p["danger"])
        trash.clicked.connect(lambda: self.delete.emit(inst))
        top.addWidget(gear, 0, Qt.AlignTop)
        top.addWidget(trash, 0, Qt.AlignTop)
        v.addLayout(top)

        desc = inst.data.get("description") or "No description yet."
        d = QLabel(desc, objectName="muted" if inst.data.get("description") else "faint")
        d.setWordWrap(True)
        v.addWidget(d)
        played = QHBoxLayout()
        played.setSpacing(6)
        clock = QLabel()
        clock.setPixmap(icon_pixmap("clock", Theme.p["faint"], 14))
        played.addWidget(clock)
        played.addWidget(QLabel(last_played(inst.data.get("last_played")), objectName="faint"))
        played.addStretch()
        v.addLayout(played)
        v.addStretch()

        content = QPushButton("Content", objectName="outline")
        content.setCursor(Qt.PointingHandCursor)
        content.clicked.connect(lambda: self.content.emit(inst))
        play = QPushButton({"busy": "Getting ready…", "running": "Playing"}.get(state, "Play"),
                           objectName="accent")
        play.setCursor(Qt.PointingHandCursor)
        play.setMinimumHeight(38)
        if state == "":
            play.setIcon(icon("play", on_color(Theme.accent), 16))
        play.setEnabled(state == "")
        play.clicked.connect(lambda: self.play.emit(inst))
        trash.setEnabled(state == "")
        v.addWidget(content)
        v.addWidget(play)


class HomePage(QWidget):
    play = Signal(object)
    open_content = Signal(object)
    new_instance = Signal()
    changed = Signal()

    def __init__(self):
        super().__init__(objectName="page")
        self.states = {}
        v = QVBoxLayout(self)
        v.setContentsMargins(56, 30, 56, 20)
        v.setSpacing(20)
        self.header = QHBoxLayout()
        v.addLayout(self.header)

        body = QWidget()
        self.grid = QGridLayout(body)
        self.grid.setContentsMargins(0, 0, 4, 0)
        self.grid.setSpacing(16)
        v.addWidget(scroll(body), 1)
        self.columns = 2
        self.refresh()

    def set_state(self, inst_folder, state: str):
        if state:
            self.states[str(inst_folder)] = state
        else:
            self.states.pop(str(inst_folder), None)
        self.refresh()

    def refresh(self):
        clear(self.header)
        items = instances.all_instances()
        count = {0: "No instances yet", 1: "1 instance"}.get(len(items), f"{len(items)} instances")
        self.header.addLayout(page_header("Instances", count, chip="Home"))
        from .modern import PillButton
        new = PillButton("New instance", "s_plus", "primary")
        new.clicked.connect(self.new_instance.emit)
        self.header.addWidget(new, 0, Qt.AlignBottom)

        clear(self.grid)
        for r in range(self.grid.rowCount()):
            self.grid.setRowStretch(r, 0)  # undo the stretch the empty screen used
        if not items:
            # A friendly first-run screen instead of a bare line of text.
            box = QWidget()
            col = QVBoxLayout(box)
            col.setSpacing(10)
            col.addStretch()
            mark = QLabel()
            mark.setPixmap(logo_pixmap(64))
            mark.setAlignment(Qt.AlignCenter)
            col.addWidget(mark)
            col.addSpacing(6)
            head = QLabel("Let's get you playing", objectName="h2")
            head.setAlignment(Qt.AlignCenter)
            col.addWidget(head)
            text = QLabel("Make an instance: pick a Minecraft version, and DART Client sets up\n"
                          "Fabric, performance mods and the in-game menu for you.", objectName="muted")
            text.setAlignment(Qt.AlignCenter)
            col.addWidget(text)
            col.addSpacing(6)
            start = QPushButton("  Create your first instance", objectName="accent")
            start.setIcon(icon("plus", on_color(Theme.accent), 16))
            start.setCursor(Qt.PointingHandCursor)
            start.clicked.connect(self.new_instance.emit)
            col.addWidget(start, 0, Qt.AlignHCenter)
            col.addStretch(2)
            self.grid.addWidget(box, 0, 0)
            self.grid.setRowStretch(0, 1)
            return
        for i, inst in enumerate(items):
            card = InstanceCard(inst, self.states.get(str(inst.folder), ""))
            card.play.connect(self.play.emit)
            card.content.connect(self.open_content.emit)
            card.settings.connect(self.edit)
            card.delete.connect(self.remove)
            self.grid.addWidget(card, i // self.columns, i % self.columns)
        for c in range(self.columns):
            self.grid.setColumnStretch(c, 1)
        self.grid.setRowStretch(len(items) // self.columns + 1, 1)

    def animate_in(self):
        """Cards rise into place one after another when Home opens."""
        from PySide6.QtCore import QEasingCurve, QPropertyAnimation, QTimer
        from PySide6.QtWidgets import QGraphicsOpacityEffect
        if not config.load().get("animations", True):
            return
        cards = [self.grid.itemAt(i).widget() for i in range(self.grid.count())]
        self._anims = []
        for n, card in enumerate(c for c in cards if isinstance(c, InstanceCard)):
            effect = QGraphicsOpacityEffect(card)
            effect.setOpacity(0.0)
            card.setGraphicsEffect(effect)
            anim = QPropertyAnimation(effect, b"opacity", card)
            anim.setDuration(260)
            anim.setStartValue(0.0)
            anim.setEndValue(1.0)
            anim.setEasingCurve(QEasingCurve.OutCubic)
            anim.finished.connect(lambda c=card: c.setGraphicsEffect(None))
            self._anims.append(anim)
            QTimer.singleShot(40 + n * 55, anim.start)

    def resizeEvent(self, e):
        cols = max(1, min(3, (self.width() - 64) // 340))
        if cols != self.columns:
            self.columns = cols
            self.refresh()
        super().resizeEvent(e)

    def edit(self, inst):
        from .dialogs import InstanceSettingsDialog
        dlg = InstanceSettingsDialog(self, inst)
        if dlg.exec():
            dlg.save()
            self.refresh()

    def remove(self, inst):
        from .sheet import ask
        if ask(self, f"Delete {inst.name}?",
               "This deletes the instance and all of its worlds, mods and settings. It can't be undone.",
               "Delete", kind="danger"):
            inst.delete()
            self.refresh()


# =============================================================== content

class ContentPage(QWidget):
    back = Signal()
    install_fps = Signal(object)
    browse = Signal(object)
    recommended = Signal(object)
    find_shaders = Signal()

    KINDS = [("mods", "Mods"), ("resourcepacks", "Resource packs"), ("shaderpacks", "Shaders")]

    def __init__(self):
        super().__init__(objectName="page")
        self.inst, self.kind = None, "mods"
        v = QVBoxLayout(self)
        v.setContentsMargins(56, 30, 56, 20)
        v.setSpacing(16)
        self.header = QHBoxLayout()
        v.addLayout(self.header)

        tabs = QHBoxLayout()
        tabs.setSpacing(20)
        self.tabs = {}
        for kind, label in self.KINDS:
            b = QPushButton(label, objectName="tab", checkable=True)
            b.clicked.connect(lambda _=False, k=kind: self.show_kind(k))
            self.tabs[kind] = b
            tabs.addWidget(b)
        tabs.addStretch()
        self.actions = QHBoxLayout()
        tabs.addLayout(self.actions)
        v.addLayout(tabs)

        body = QWidget()
        self.list = QVBoxLayout(body)
        self.list.setContentsMargins(0, 0, 4, 0)
        self.list.setSpacing(8)
        v.addWidget(scroll(body), 1)

    def open(self, inst):
        self.inst = inst
        self.show_kind("mods")

    def show_kind(self, kind):
        self.kind = kind
        for k, b in self.tabs.items():
            b.setChecked(k == kind)
            if k == "mods":
                b.setVisible(self.inst.data["loader"] != "vanilla")
        if kind == "mods" and self.inst.data["loader"] == "vanilla":
            return self.show_kind("resourcepacks")
        self.refresh()

    def refresh(self):
        inst = self.inst
        clear(self.header)
        self.header.addLayout(page_header(inst.name, inst.subtitle(), back=self.back.emit, chip="Instance"))

        clear(self.actions)
        if self.kind == "mods" and inst.data["loader"] == "fabric":
            add = QPushButton("  Add mods", objectName="accent")
            add.setIcon(icon("plus", on_color(Theme.accent), 16))
            add.clicked.connect(lambda: self.browse.emit(inst))
            self.actions.addWidget(add)
        if self.kind == "mods" and inst.data["loader"] == "fabric":
            rec = QPushButton("  Recommended", objectName="outline")
            rec.setToolTip("3D skin layers, dynamic lights and cape physics, in one click")
            rec.setIcon(icon("bolt", Theme.accent, 16))
            rec.clicked.connect(lambda: self.recommended.emit(inst))
            self.actions.addWidget(rec)
        if self.kind == "shaderpacks" and inst.data["loader"] == "fabric":
            from .. import recommended as _rec
            label = QLabel("Shaders", objectName="muted")
            self.actions.addWidget(label)
            sw = Toggle(_rec.shaders_on(inst))
            sw.setToolTip("Turn shaders on or off for this instance (Iris)")
            sw.toggled.connect(lambda on: _rec.set_shaders(inst, on))
            self.actions.addWidget(sw)
            get = QPushButton("  Get shaders", objectName="accent")
            get.setIcon(icon("plus", on_color(Theme.accent), 16))
            get.clicked.connect(self.find_shaders.emit)
            self.actions.addWidget(get)
        if self.kind == "mods" and inst.data["loader"] == "fabric" and not inst.performance:
            fps = QPushButton("  Performance mode", objectName="outline")
            fps.setToolTip("Adds speed-up mods matched to this version and keeps them up to date")
            fps.setIcon(icon("bolt", Theme.accent, 16))
            fps.clicked.connect(lambda: self.install_fps.emit(inst))
            self.actions.addWidget(fps)
        opener = QPushButton("  Open folder", objectName="outline")
        opener.setIcon(icon("folder", Theme.accent, 16))
        opener.setToolTip(f"Open this instance's {dict(self.KINDS)[self.kind].lower()} folder")
        opener.clicked.connect(lambda: self.open_folder(None))
        self.actions.addWidget(opener)
        folder = QPushButton("  More folders", objectName="outline")
        folder.setIcon(icon("folder", Theme.accent, 16))
        folder.setToolTip("Open one of this instance's other folders")
        from PySide6.QtWidgets import QMenu
        from .theme import round_menu
        menu = round_menu(QMenu(folder))
        menu.setObjectName("trayMenu")
        for label, sub in self.FOLDERS:
            menu.addAction(label, lambda s=sub: self.open_folder(s))
        folder.setMenu(menu)
        self.actions.addWidget(folder)
        for i in range(self.actions.count()):  # never squash a button's label
            w = self.actions.itemAt(i).widget()
            if isinstance(w, QPushButton):
                w.setMinimumWidth(w.sizeHint().width())

        clear(self.list)
        items = inst.content(self.kind)
        if not items:
            label = dict(self.KINDS)[self.kind].lower()
            icon_name = {"mods": "cube", "resourcepacks": "image", "shaderpacks": "sun"}[self.kind]
            how = ("Use Add mods, or drop .jar files into the folder."
                   if self.kind == "mods" else "Drop .zip files into the folder, then come back here.")
            self.list.addWidget(empty_state(icon_name, f"No {label} yet", how))
        for path, enabled in items:
            self.list.addWidget(self._row(path, enabled))
        self.list.addStretch()

    def _row(self, path, enabled):
        row = QFrame(objectName="row")
        h = QHBoxLayout(row)
        h.setContentsMargins(14, 8, 8, 8)
        check = Toggle(enabled)
        check.setToolTip("Turn on or off")
        check.toggled.connect(lambda on, p=path: self._toggle(p, on))
        filename = path.name.removesuffix(".disabled")
        built_in = next((v for k, v in BUILT_IN.items() if filename.lower().startswith(k)), None)
        texts = QVBoxLayout()
        texts.setSpacing(1)
        top = QHBoxLayout()
        top.setSpacing(8)
        title = QLabel(built_in[0] if built_in else
                       (pretty_mod_name(filename) if self.kind == "mods" else filename.rsplit(".", 1)[0]))
        title.setStyleSheet("font-weight: 600;" if enabled else "")
        if not enabled:
            title.setObjectName("faint")
        top.addWidget(title)
        if built_in:
            top.addWidget(QLabel(built_in[1], objectName="badge"))
        top.addStretch()
        texts.addLayout(top)
        detail = QLabel(built_in[2] if built_in else filename, objectName="faint")
        detail.setTextInteractionFlags(Qt.TextSelectableByMouse)
        detail.setToolTip(filename)
        texts.addWidget(detail)
        size = path.stat().st_size if path.is_file() else 0
        h.addWidget(check)
        h.addSpacing(6)
        h.addLayout(texts, 1)
        if size:
            h.addWidget(QLabel(f"{size / 1_048_576:.1f} MB", objectName="faint"))
        trash = icon_button("trash", "Remove", Theme.p["danger"])
        trash.clicked.connect(lambda _=False, p=path: self.remove(p))
        h.addWidget(trash)
        return row

    def _toggle(self, path, on):
        try:
            self.inst.set_enabled(path, on)
        except OSError as e:
            from .sheet import tell
            tell(self, "Couldn't change that file", str(e), "error")
        # refresh after the slide animation so it doesn't jump
        from PySide6.QtCore import QTimer
        QTimer.singleShot(160, self.refresh)

    def remove(self, path):
        from .sheet import ask
        if ask(self, f"Remove {path.name}?", "It's deleted from this instance's folder.", "Remove", kind="danger"):
            if path.is_dir():
                import shutil
                shutil.rmtree(path)
            else:
                path.unlink()
            self.refresh()

    # (menu label, folder inside the game folder; None = this page's own folder, "" = the game folder)
    FOLDERS = [("This list's folder", None), ("Schematics", "schematics"), ("Screenshots", "screenshots"),
               ("Worlds", "saves"), ("Resource packs", "resourcepacks"), ("Shaders", "shaderpacks"),
               ("Mods", "mods"), ("Mod settings", "config"), ("Game folder", "")]

    def open_folder(self, sub=None):
        folder = self.inst.game_dir / (self.kind if sub is None else sub)
        folder.mkdir(parents=True, exist_ok=True)
        QDesktopServices.openUrl(QUrl.fromLocalFile(str(folder)))


# ============================================================== settings

class Section(QFrame):
    """A titled group of settings rows."""

    def __init__(self, title: str, sub: str = ""):
        super().__init__(objectName="card")
        self.v = QVBoxLayout(self)
        self.v.setContentsMargins(22, 18, 22, 18)
        self.v.setSpacing(14)
        self.v.addWidget(QLabel(title, objectName="h2"))
        if sub:
            s = QLabel(sub, objectName="muted")
            s.setWordWrap(True)
            self.v.addWidget(s)

    def row(self, label: str, widget, hint: str = ""):
        h = QHBoxLayout()
        col = QVBoxLayout()
        col.setSpacing(2)
        col.addWidget(QLabel(label))
        if hint:
            t = QLabel(hint, objectName="faint")
            t.setWordWrap(True)
            col.addWidget(t)
        h.addLayout(col, 1)
        if isinstance(widget, QWidget):
            h.addWidget(widget)
        else:
            h.addLayout(widget)
        self.v.addLayout(h)


class SettingsPage(QWidget):
    appearance_changed = Signal()
    check_updates = Signal()
    discord_changed = Signal()

    def __init__(self):
        super().__init__(objectName="page")
        outer = QVBoxLayout(self)
        outer.setContentsMargins(56, 30, 56, 20)
        outer.setSpacing(20)
        outer.addLayout(page_header("Settings", "Changes save as you make them.", chip="Launcher"))
        # one tab per kind of setting, so nothing is more than a click away
        self.tab_row = QHBoxLayout()
        self.tab_row.setSpacing(18)
        outer.addLayout(self.tab_row)
        self.stack = QStackedWidget()
        outer.addWidget(self.stack, 1)
        self.tab = 0
        self.build()

    def _window_sizes(self, cfg) -> QComboBox:
        """A menu of sizes: fit the screen (detected), every common size that fits, or
        Minecraft's own default."""
        sw, sh = screen_resolution()
        fw, fh = work_area()
        box = QComboBox()
        box.setMinimumWidth(300)
        box.setMaxVisibleItems(14)
        box.addItem(f"Fit my screen   ·   {fw} × {fh}" if fw else "Fit my screen", ("screen", fw, fh))
        for w, h, nick in display.presets_for(sw or 7680, sh or 4320):
            box.addItem(display.label(w, h, nick), ("size", w, h))
        dw, dh = display.MINECRAFT_DEFAULT
        box.addItem(f"Minecraft's default   ·   {dw} × {dh}", ("default", 0, 0))
        mode, cw, ch = cfg.get("window_mode", "screen"), cfg.get("width", 0), cfg.get("height", 0)
        pick = 0
        for i in range(box.count()):
            m, w, h = box.itemData(i)
            if m == mode and (m != "size" or (w, h) == (cw, ch)):
                pick = i
                break
        else:
            if mode == "size" and cw and ch:  # a size typed in before: keep it on the list
                box.addItem(display.label(cw, ch), ("size", cw, ch))
                pick = box.count() - 1
        box.setCurrentIndex(pick)

        def chosen(i):
            m, w, h = box.itemData(i)
            c = config.load()
            c.update(window_mode=m, width=w, height=h)
            config.save(c)
        box.currentIndexChanged.connect(chosen)
        return box

    def _click_sound_row(self, kind):
        from .. import click_sounds
        from .sheet import tell
        row = QHBoxLayout()
        name = QLabel("", objectName="faint")
        pick = QPushButton("Choose…")
        reset = QPushButton("Default")

        def show():
            cur = click_sounds.current(kind)
            name.setText("Your own" if cur else "Default")
            reset.setEnabled(cur is not None)

        def choose():
            path, _ = QFileDialog.getOpenFileName(self, "Choose a sound", "", click_sounds.FILTER)
            if not path:
                return
            try:
                click_sounds.set_sound(kind, path)
            except Exception as e:
                tell(self, "Couldn't use that sound", str(e), "error")
            show()

        def clear():
            click_sounds.clear(kind)
            show()

        pick.clicked.connect(choose)
        reset.clicked.connect(clear)
        row.addWidget(name)
        row.addWidget(pick)
        row.addWidget(reset)
        show()
        return row

    def save(self, key, value):
        cfg = config.load()
        cfg[key] = value
        config.save(cfg)

    TABS = ("Appearance", "Game", "Performance", "Java", "Sounds", "Launcher", "Updates")

    def _page(self, name):
        """The column a tab's sections go in."""
        body = QWidget()
        col = QVBoxLayout(body)
        col.setContentsMargins(0, 4, 4, 0)
        col.setSpacing(16)
        self._pages[name] = col
        self.stack.addWidget(scroll(body))
        return col

    def show_tab(self, i):
        self.tab = i
        self.stack.setCurrentIndex(i)
        for j, b in enumerate(self._tab_buttons):
            b.setChecked(j == i)

    def build(self):
        clear(self.tab_row)
        while self.stack.count():
            w = self.stack.widget(0)
            self.stack.removeWidget(w)
            w.deleteLater()
        self._pages = {}
        self._tab_buttons = []
        for i, name in enumerate(self.TABS):
            b = QPushButton(name, objectName="tab", checkable=True)
            b.setCursor(Qt.PointingHandCursor)
            b.clicked.connect(lambda _=False, i=i: self.show_tab(i))
            self.tab_row.addWidget(b)
            self._tab_buttons.append(b)
            self._page(name)
        self.tab_row.addStretch()
        cfg = config.load()

        # ---- appearance
        look = Section("Appearance")
        themes = Segmented(list(THEME_NAMES.items()), cfg["theme"])
        themes.changed.connect(lambda k: (self.save("theme", k), self.appearance_changed.emit()))
        look.row("Theme", themes)

        swatches = QHBoxLayout()
        swatches.setSpacing(8)
        for label, color in ACCENTS.items():
            b = QPushButton(objectName="swatch")
            b.setToolTip(label)
            ring = Theme.p["text"] if color.lower() == cfg["accent"].lower() else "transparent"
            b.setStyleSheet(f"QPushButton {{ background: {color}; border: 2px solid {ring}; }}")
            b.setCursor(Qt.PointingHandCursor)
            b.clicked.connect(lambda _=False, c=color: self.set_accent(c))
            swatches.addWidget(b)
        custom = QPushButton("Custom…")
        custom.clicked.connect(self.custom_accent)
        swatches.addWidget(custom)
        look.row("Accent color", swatches)
        anim = self._check(cfg, "animations")
        anim.toggled.connect(lambda _: self.appearance_changed.emit())
        look.row("Animations", anim, "Buttons and pages move smoothly. Switch off for a calmer, snappier launcher.")
        seasonal = self._check(cfg, "seasonal")
        seasonal.toggled.connect(lambda _: self.appearance_changed.emit())
        look.row("Holiday themes", seasonal, "Christmas, New Year, Valentine's, Easter, Halloween and Thanksgiving "
                                             "colours and decorations, from the 1st of each holiday's month.")
        start = Segmented([("recent", "Home"), ("library", "Library"), ("home", "Instances")],
                          cfg.get("start_page", "recent") if cfg.get("start_page") in ("recent", "library", "home") else "recent")

        def set_start(key):
            c = config.load()
            c["start_page"] = key
            config.save(c)
        start.changed.connect(set_start)
        look.row("Start page", start, "What the launcher opens on.")
        self._pages["Appearance"].addWidget(look)

        # ---- game
        gamesec = Section("Game")
        mem = QHBoxLayout()
        slider = QSlider(Qt.Horizontal, minimum=4, maximum=11)  # in half-GB steps, 2 to 5.5 GB
        slider.setFixedWidth(220)
        slider.setValue(max(4, min(11, round(cfg["max_memory_mb"] / 512))))
        mem_label = QLabel(f"{slider.value() / 2:g} GB")
        mem_label.setFixedWidth(52)
        slider.valueChanged.connect(lambda v: mem_label.setText(f"{v / 2:g} GB"))
        slider.sliderReleased.connect(lambda: self.save("max_memory_mb", slider.value() * 512))
        slider.valueChanged.connect(lambda v: None if slider.isSliderDown()
                                    else self.save("max_memory_mb", v * 512))
        mem.addWidget(slider)
        mem.addWidget(mem_label)
        gamesec.row("Memory", mem, "5 GB suits almost everything. Past 5.5 GB Minecraft gets slower, not faster, so that's the most it gets.")

        gamesec.row("Window size", self._window_sizes(cfg),
                    "Fit my screen fills your monitor but leaves the taskbar and other apps usable.")
        gamesec.row("Start in fullscreen", self._check(cfg, "fullscreen"))
        gamesec.row("Same game settings everywhere", self._check(cfg, "share_game_settings"),
                    "FOV, controls, sound, chat and video settings follow you to every instance "
                    "and version. Resource packs stay with each instance.")
        if not game.WINDOWS:
            gamesec.row("Use GameMode", self._check(cfg, "use_gamemode"),
                        "Boosts performance while playing, if Feral GameMode is installed.")
        gamesec.row("DART Client extras", self._check(cfg, "extras"),
                    "AppleSkin, Enchantment Descriptions, Not Enough Animations, Continuity, "
                    "Simple Voice Chat and Iris on every Fabric instance, kept up to date, with a "
                    "shader pack ready to switch on in Content. Turn any of them off in Content.")
        self._pages["Game"].addWidget(gamesec)

        # ---- performance
        perf = Section("Performance", "These make the game itself run faster. Defaults suit most PCs.")
        perf.row("Performance mode", self._check(cfg, "performance_first"),
                 "Every instance gets Sodium and other speed-up mods picked for its exact "
                 "Minecraft version, kept up to date, plus fast game settings the first time. "
                 "Turn it off for one instance in its settings.")
        gc = Segmented([("auto", "Balanced"), ("zgc", "Low pause")], cfg["gc"])
        gc.changed.connect(lambda k: self.save("gc", k))
        perf.row("Memory cleanup", gc,
                 "Low pause uses ZGC on Minecraft 1.20.5 and newer. It can reduce hitches while "
                 "exploring, but needs more memory. Instance settings take priority.")
        perf.row("Graphics driver boost", self._check(cfg, "driver_boost"),
                 "Runs the graphics driver on its own CPU thread. Often a big FPS gain on AMD and Intel.")
        if not game.WINDOWS:  # Windows picks the GPU in its own graphics settings
            perf.row("Use the dedicated GPU", self._check(cfg, "dedicated_gpu"),
                     "For laptops with two graphics chips." +
                     (" NVIDIA detected." if game.has_nvidia() else ""))
        perf.row("Faster game startup", self._check(cfg, "fast_start"),
                 "Java remembers what it loaded last time so later launches start quicker. "
                 "Minecraft 1.20.5 and newer.")
        perf.row("Smaller Java objects", self._check(cfg, "compact_objects"),
                 "On Java 25 (Minecraft 26.1 and newer) every object takes less memory: "
                 "more fits in the CPU's cache and memory cleanup pauses less.")
        if game.WINDOWS:
            perf.row("Give the game priority", self._check(cfg, "game_priority"),
                     "Windows gives Minecraft the CPU before background apps, for steadier FPS.")
        self._pages["Performance"].addWidget(perf)

        # ---- java
        java = Section("Java")
        jrow = QHBoxLayout()
        path = QLineEdit(cfg["java_path"], placeholderText="Automatic")
        path.setMinimumWidth(240)
        path.editingFinished.connect(lambda: self.save("java_path", path.text().strip()))
        browse = QPushButton("Browse")
        browse.clicked.connect(lambda: self.pick_java(path))
        jrow.addWidget(path)
        jrow.addWidget(browse)
        java.row("Java executable", jrow, "Leave empty and DART Client downloads the right Java for each version.")
        extra = QLineEdit(cfg["extra_jvm_args"], placeholderText="None")
        extra.setMinimumWidth(240)
        extra.editingFinished.connect(lambda: self.save("extra_jvm_args", extra.text().strip()))
        java.row("Extra Java arguments", extra)
        self._pages["Java"].addWidget(java)

        # ---- launcher
        sounds = Section("Click sounds", "Your own sounds for the in-game Click sounds (turn them on in the game's "
                                         "menu). Short sounds work best; anything left at Default uses DART Client's.")
        from .. import click_sounds
        for kind, label in click_sounds.KINDS:
            sounds.row(label, self._click_sound_row(kind))
        self._pages["Sounds"].addWidget(sounds)

        launcher = Section("Launcher")
        on_launch = QComboBox()
        for key, label in [("keep", "Keep the launcher open"), ("minimize", "Minimize the launcher"),
                           ("tray", "Tuck it into the system tray")]:
            on_launch.addItem(label, key)
        on_launch.setCurrentIndex(max(0, on_launch.findData(cfg["on_launch"])))
        on_launch.currentIndexChanged.connect(lambda i: self.save("on_launch", on_launch.itemData(i)))
        launcher.row("When the game starts", on_launch)
        launcher.row("Closing the window keeps it in the tray", self._check(cfg, "close_to_tray"),
                     "DART Client stays in the system tray, one click away. Right-click the tray icon to quit.")
        launcher.row("Show the console when playing", self._check(cfg, "open_console"))
        launcher.row("Show snapshot versions", self._check(cfg, "show_snapshots"))
        if DISCORD_APP_ID:
            discord_toggle = self._check(cfg, "discord")
            discord_toggle.toggled.connect(lambda _: self.discord_changed.emit())
            launcher.row("Show what you're playing on Discord", discord_toggle,
                         "Shares your game mode and public server address. Server icons come from mcstatus.io.")
        from .. import profiles as _profiles
        if _profiles.available():
            badge_toggle = self._check(cfg, "show_badge")
            badge_toggle.toggled.connect(self._badge_changed)
            launcher.row("Show my DART Client badge to others", badge_toggle,
                         "Other DART Client players see the DART Client badge by your name and the cape you picked in game.")
        launcher.row("In-game menu (Right Shift)", self._check(cfg, "ingame_menu"),
                     "Adds DART Client to Fabric instances: HUD, zoom, toggle sprint and more.")
        self._pages["Launcher"].addWidget(launcher)

        # ---- login (only shown when no client ID is built into this release)
        if CLIENT_ID:
            login = None
        else:
            login = Section("Microsoft login",
                            "DART Client needs its own Azure app client ID, approved by Mojang, "
                            "before Microsoft accounts can sign in. See DEVELOPING.md for steps.")
            cid = QLineEdit(cfg["client_id"], placeholderText="Client ID")
            cid.setMinimumWidth(300)
            cid.editingFinished.connect(lambda: self.save("client_id", cid.text().strip()))
            login.row("Client ID", cid)
            self._pages["Launcher"].addWidget(login)

        # ---- updates
        updates = Section("Updates", f"You're on DART Client {VERSION}.")
        updates.row("Check for updates when DART Client starts", self._check(cfg, "check_updates"))
        check_now = QPushButton("Check now")
        check_now.setEnabled(bool(UPDATE_REPO))
        if not UPDATE_REPO:
            check_now.setToolTip("Set UPDATE_REPO in peregrine/__init__.py to turn updates on.")
        check_now.clicked.connect(self.check_updates.emit)
        news_btn = QPushButton("What's new")
        news_btn.clicked.connect(lambda: __import__("peregrine.ui.whats_new", fromlist=["x"]).WhatsNewDialog(self.window()).open())
        updates.row("What changed in this version", news_btn)
        updates.row("Look for a new version", check_now)
        self._pages["Updates"].addWidget(updates)
        for col in self._pages.values():
            col.addStretch()
        self.show_tab(min(self.tab, len(self.TABS) - 1))

    def _badge_changed(self, on):
        from .. import auth, profiles
        from . import workers
        account = auth.active_account()
        if not account or account.get("type") != "msa":
            return
        work = (lambda: profiles.announce(account, force=True)) if on else (lambda: profiles.hide(account))
        workers.run(work, failed=lambda m: print(f"[DART Client] badge: {m}"))

    def _check(self, cfg, key) -> Toggle:
        c = Toggle(bool(cfg[key]))
        c.toggled.connect(lambda on: self.save(key, on))
        return c

    def set_accent(self, color):
        self.save("accent", color)
        self.appearance_changed.emit()

    def custom_accent(self):
        c = QColorDialog.getColor(Theme.accent, self, "Accent color")
        if c.isValid():
            self.set_accent(c.name())

    def pick_java(self, field):
        p, _ = QFileDialog.getOpenFileName(self, "Choose a java executable")
        if p:
            field.setText(p)
            self.save("java_path", p)


# ============================================================== accounts

class AccountsPage(QWidget):
    changed = Signal()
    add_microsoft = Signal()

    def __init__(self, skins: dict):
        super().__init__(objectName="page")
        self.skins = skins  # uuid -> skin path, filled in by the window
        v = QVBoxLayout(self)
        v.setContentsMargins(56, 30, 56, 20)
        v.setSpacing(20)
        head = page_header("Accounts", "Switch between Minecraft accounts.", chip="Profile")
        from .modern import PillButton
        add = PillButton("Add Microsoft account", "s_plus", "primary")
        add.clicked.connect(self.add_microsoft.emit)
        head.addWidget(add, 0, Qt.AlignBottom)
        if os.environ.get("PEREGRINE_DEV") == "1":
            dev = QPushButton("Add offline test account")
            dev.clicked.connect(self.add_offline)
            head.addWidget(dev, 0, Qt.AlignTop)
        v.addLayout(head)
        body = QWidget()
        self.list = QVBoxLayout(body)
        self.list.setContentsMargins(0, 0, 4, 0)
        self.list.setSpacing(10)
        v.addWidget(scroll(body), 1)
        self.refresh()

    def refresh(self):
        clear(self.list)
        data = auth.load_accounts()
        if not data["accounts"]:
            self.list.addWidget(QLabel("Add the Microsoft account that owns Minecraft: Java Edition.",
                                       objectName="muted"))
        for a in data["accounts"]:
            row = QFrame(objectName="row")
            h = QHBoxLayout(row)
            h.setContentsMargins(14, 12, 12, 12)
            h.setSpacing(12)
            face = QLabel()
            face.setPixmap(avatar_pixmap(self.skins.get(a["uuid"]), a["name"], 40))
            h.addWidget(face)
            col = QVBoxLayout()
            col.setSpacing(2)
            col.addWidget(QLabel(a["name"], objectName="h2"))
            kind = "Microsoft account" if a.get("type") == "msa" else "Offline test account"
            col.addWidget(QLabel(kind, objectName="faint"))
            h.addLayout(col, 1)
            if a["uuid"] == data["active"]:
                active = QLabel("  In use")
                active.setStyleSheet(f"color: {Theme.accent}; font-weight: 600;")
                h.addWidget(active)
            else:
                use = QPushButton("Use")
                use.clicked.connect(lambda _=False, u=a["uuid"]: self.use(u))
                h.addWidget(use)
            if a.get("type") == "msa":
                copy = QPushButton("Copy ID")
                copy.setToolTip("Your Minecraft ID, for the DART Client cosmetics list (capes and badges others see)")
                copy.clicked.connect(lambda _=False, u=a["uuid"], b=copy: self.copy_id(u, b))
                h.addWidget(copy)
            trash = icon_button("trash", "Remove account", Theme.p["danger"])
            trash.clicked.connect(lambda _=False, acc=a: self.remove(acc))
            h.addWidget(trash)
            self.list.addWidget(row)
        self.list.addStretch()

    def copy_id(self, uuid, button):
        from PySide6.QtCore import QTimer
        from PySide6.QtGui import QGuiApplication
        QGuiApplication.clipboard().setText(uuid.replace("-", ""))
        button.setText("Copied")
        def back():
            try:
                button.setText("Copy ID")
            except RuntimeError:  # the list was redrawn meanwhile
                pass
        QTimer.singleShot(1500, back)

    def use(self, uuid):
        data = auth.load_accounts()
        data["active"] = uuid
        auth.save_accounts(data)
        self.changed.emit()

    def remove(self, account):
        from .sheet import ask
        if ask(self, f"Remove {account['name']}?", "You can sign in again any time.", "Remove", kind="danger"):
            auth.remove_account(account["uuid"])
            self.changed.emit()

    def add_offline(self):
        from .sheet import get_text
        name, ok = get_text(self, "Offline test account", "Pick a username for offline play.", "Username",
                            ok="Add")
        if ok and name.strip():
            auth.add_account(auth.offline_account(name.strip()))
            self.changed.emit()
