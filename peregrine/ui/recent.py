"""Recent: the server you played last, big, with its live player count and a Play
button that takes you straight back in. Other recent servers sit underneath."""

import math
from pathlib import Path

from PySide6.QtCore import QPointF, QRectF, Qt, QTimer, Signal
from PySide6.QtGui import QColor, QFont, QImage, QImageReader, QLinearGradient, QPainter, QPainterPath, QPen, QPixmap
from PySide6.QtWidgets import (
    QAbstractItemView, QFrame, QGridLayout, QHBoxLayout, QLabel, QListWidget, QListWidgetItem,
    QSizePolicy, QVBoxLayout, QWidget,
)

from .. import config, instances, paths, servers
from . import workers
from .modern import (
    ONLINE, OFFLINE, Chip, CountUp, PillButton, big_title, count_text, fade_in, heavy_font,
    pixmap_from_png, rounded_pixmap, section_label,
)
from .pages import last_played
from .sheet import Sheet
from .theme import Theme, icon_pixmap

PING_EVERY_MS = 60_000


def featured_picture():
    """The featured server's picture shipped with the app (assets/featured/<address>.png/.jpg), or None."""
    import sys
    address = str(config.load().get("featured_server") or "").lower()
    if not address:
        return None
    base = Path(getattr(sys, "_MEIPASS", Path(__file__).resolve().parent.parent.parent))
    for ext in (".png", ".jpg", ".jpeg", ".webp"):
        p = base / "assets" / "featured" / (address + ext)
        if p.is_file():
            return p
    return None


def newest_screenshot(inst):
    """The latest screenshot taken in an instance (the page's backdrop), or None."""
    shots = paths.screenshot_files(inst.game_dir)
    return max(shots, key=lambda p: p.stat().st_mtime) if shots else None


class _HomeArtwork(QFrame):
    def __init__(self):
        super().__init__()
        self.backdrop = QImage()

    def paintEvent(self, _):
        p = QPainter(self)
        p.setRenderHints(QPainter.Antialiasing | QPainter.SmoothPixmapTransform)
        bounds = QRectF(self.rect()).adjusted(0.5, 0.5, -0.5, -0.5)
        outline = QPainterPath()
        outline.addRoundedRect(bounds, 7, 7)
        p.setClipPath(outline)
        surface = QColor(Theme.p["surface"])
        p.fillRect(bounds, surface)
        if not self.backdrop.isNull() and not bounds.isEmpty():
            image = self.backdrop
            scale = max(bounds.width() / image.width(), bounds.height() / image.height())
            width, height = image.width() * scale, image.height() * scale
            p.setOpacity(0.62 if Theme.name != "day" else 0.5)
            p.drawImage(QRectF(bounds.center().x() - width / 2, bounds.center().y() - height / 2,
                               width, height), image)
            p.setOpacity(1)
            shade = QLinearGradient(bounds.topLeft(), bounds.topRight())
            for stop, alpha in ((0.0, 1.0), (0.46, 0.94), (1.0, 0.25)):
                color = QColor(surface)
                color.setAlphaF(alpha)
                shade.setColorAt(stop, color)
            p.fillRect(bounds, shade)
        elif bounds.width() >= 420:
            self._draw_terrain(p, bounds)
        p.setClipping(False)
        p.setPen(QPen(QColor(Theme.p["border"]), 1))
        p.drawPath(outline)
        p.end()

    @staticmethod
    def _draw_terrain(p, bounds):
        """A small isometric landscape used until the instance has a screenshot."""
        spacing = min(bounds.width() * 0.023, bounds.height() * 0.095)
        origin = QPointF(bounds.left() + bounds.width() * 0.76, bounds.center().y() + 12)
        mesh = QPainterPath()
        points = []
        for row in range(11):
            line = []
            for column in range(11):
                x, z = column - 5, row - 5
                ridge = 2.4 * math.exp(-((x + 1.1) ** 2 + (z - 0.8) ** 2) / 11)
                ridge += 1.2 * math.exp(-((x - 3.1) ** 2 + (z + 2.6) ** 2) / 6)
                height = round(ridge * 2) / 2
                line.append(origin + QPointF((x - z) * spacing, (x + z) * spacing * 0.40 - height * spacing * 0.65))
            points.append(line)
        for row, line in enumerate(points):
            mesh.moveTo(line[0])
            for column, point in enumerate(line):
                mesh.lineTo(point)
                if row > 0:
                    mesh.lineTo(points[row - 1][column])
                    mesh.moveTo(point)
        ink = QColor(Theme.p["text"])
        ink.setAlpha(30 if Theme.name != "day" else 39)
        p.setPen(QPen(ink, 1))
        p.drawPath(mesh)


class _HomeLayoutEditor(Sheet):
    def __init__(self, parent, orders, labels):
        super().__init__(parent)
        self.setWindowTitle("Arrange Home")
        self.resize(450, 0)
        content = QVBoxLayout(self)
        content.setContentsMargins(20, 20, 20, 18)
        content.setSpacing(10)
        content.addWidget(QLabel("Arrange Home", objectName="sheetTitle"))
        content.addWidget(QLabel("Drag a section or use the move buttons."))
        self.lists = {}
        for key, title in (("page", "Page sections"), ("hero", "Play card")):
            content.addWidget(section_label(title))
            items = QListWidget()
            items.setAccessibleName(title)
            items.setDragDropMode(QAbstractItemView.InternalMove)
            items.setDefaultDropAction(Qt.MoveAction)
            self.lists[key] = items
            self._fill(key, orders[key], labels)
            items.setFixedHeight(32 * items.count() + 4)
            content.addWidget(items)
            controls = QHBoxLayout()
            for step, label in ((-1, "Move up"), (1, "Move down")):
                button = PillButton(label, kind="ghost")
                button.clicked.connect(lambda _, view=items, delta=step: self._move(view, delta))
                controls.addWidget(button)
            controls.addStretch()
            content.addLayout(controls)
        actions = QHBoxLayout()
        reset = PillButton("Reset layout", "refresh", "ghost")
        reset.clicked.connect(lambda: self._reset(labels))
        done = PillButton("Save layout", "check")
        done.clicked.connect(self.accept)
        actions.addWidget(reset)
        actions.addStretch()
        actions.addWidget(done)
        content.addLayout(actions)

    def _fill(self, key, order, labels):
        view = self.lists[key]
        view.clear()
        for name in order:
            item = QListWidgetItem(labels[key][name])
            item.setData(Qt.UserRole, name)
            view.addItem(item)
        view.setCurrentRow(0)

    def _reset(self, labels):
        for key in self.lists:
            self._fill(key, labels[key], labels)

    @staticmethod
    def _move(view, step):
        row = view.currentRow()
        target = row + step
        if row >= 0 and 0 <= target < view.count():
            view.insertItem(target, view.takeItem(row))
            view.setCurrentRow(target)

    def orders(self):
        return {key: [view.item(i).data(Qt.UserRole) for i in range(view.count())]
                for key, view in self.lists.items()}


class ServerCard(QFrame):
    """A small card for another recent server ('Jump back in')."""
    clicked = Signal(object)

    def __init__(self, entry: dict):
        super().__init__(objectName="glassCard")
        self.entry = entry
        self.setCursor(Qt.PointingHandCursor)
        self.setFocusPolicy(Qt.StrongFocus)
        self.setAccessibleName(servers.display_name(entry))
        self.setFixedHeight(68)
        self.setMinimumWidth(170)
        self.setMaximumWidth(280)
        h = QHBoxLayout(self)
        h.setContentsMargins(12, 10, 14, 10)
        h.setSpacing(12)
        self.icon = QLabel()
        self.icon.setFixedSize(44, 44)
        self.icon.setPixmap(server_icon(entry.get("icon"), 44))
        h.addWidget(self.icon)
        col = QVBoxLayout()
        col.setSpacing(1)
        name = QLabel(servers.display_name(entry), objectName="pillTitle")
        name.setTextFormat(Qt.PlainText)
        name.setSizePolicy(QSizePolicy.Ignored, QSizePolicy.Preferred)
        name.setToolTip(name.text())
        col.addWidget(name)
        self.sub = QLabel(entry["address"], objectName="pillSub")
        self.sub.setTextFormat(Qt.PlainText)
        self.sub.setSizePolicy(QSizePolicy.Ignored, QSizePolicy.Preferred)
        col.addWidget(self.sub)
        h.addLayout(col, 1)

    def set_status(self, st):
        try:
            if st:
                self.sub.setText(f"{count_text(st['online'])} playing")
                if st.get("favicon") and not self.entry.get("icon"):
                    self.icon.setPixmap(server_icon(st["favicon"], 44))
            else:
                self.sub.setText("Offline")
        except RuntimeError:
            pass

    def mouseReleaseEvent(self, e):
        if e.button() == Qt.LeftButton and self.rect().contains(e.position().toPoint()):
            self.clicked.emit(self.entry)
        super().mouseReleaseEvent(e)

    def keyPressEvent(self, e):
        if e.key() in (Qt.Key_Return, Qt.Key_Enter, Qt.Key_Space):
            self.clicked.emit(self.entry)
            e.accept()
        else:
            super().keyPressEvent(e)


def server_icon(png: bytes, size: int) -> QPixmap:
    pm = pixmap_from_png(png) if png else QPixmap()
    if pm.isNull():
        return icon_pixmap("package", Theme.p["muted"], size)
    return rounded_pixmap(pm, size)


class RecentPage(QWidget):
    join = Signal(object, str)        # instance, server address
    play = Signal(object)             # instance (no server)
    open_content = Signal(object)     # instance
    browse = Signal()
    new_instance = Signal()

    SECTION_LABELS = {
        "page": {"play": "Play card", "recent": "Recent servers"},
        "hero": {"title": "Title", "details": "Server details", "stats": "Activity", "actions": "Play buttons"},
    }

    def __init__(self):
        super().__init__(objectName="page")
        self.entries = []
        self.entry = None
        self.status = {}          # address -> status dict (or None when unreachable)
        self._backdrop_src = None
        self.busy = set()

        page = QVBoxLayout(self)
        page.setContentsMargins(32, 24, 32, 24)
        page.setSpacing(16)
        heading = QHBoxLayout()
        heading.addWidget(big_title("Home"), 1)
        mods = PillButton("Mods & packs", "s_layers", "ghost")
        mods.clicked.connect(self.browse.emit)
        arrange = PillButton("Arrange", "arrange", "ghost")
        arrange.setAccessibleName("Arrange Home")
        arrange.clicked.connect(self._arrange)
        heading.addWidget(mods)
        heading.addWidget(arrange)
        page.addLayout(heading)

        self.page_sections = QVBoxLayout()
        self.page_sections.setSpacing(20)
        page.addLayout(self.page_sections)
        self.hero = _HomeArtwork()
        self.hero_sections = QVBoxLayout(self.hero)
        self.hero_sections.setContentsMargins(24, 22, 24, 24)
        self.hero_sections.setSpacing(14)

        title = QWidget()
        title_layout = QVBoxLayout(title)
        title_layout.setContentsMargins(0, 0, 0, 0)
        title_layout.setSpacing(5)
        self.chip = Chip("Recent")
        title_layout.addWidget(self.chip)
        self.title = big_title("", hero=True)
        self.title.setTextFormat(Qt.PlainText)
        self.title.setWordWrap(True)
        self.title.setMaximumWidth(680)
        title_layout.addWidget(self.title)

        self.details = QWidget()
        details_layout = QVBoxLayout(self.details)
        details_layout.setContentsMargins(0, 0, 0, 0)
        details_layout.setSpacing(6)
        meta = QHBoxLayout()
        meta.setSpacing(10)
        self.icon = QLabel()
        self.icon.setFixedSize(30, 30)
        meta.addWidget(self.icon)
        self.meta = QLabel("", objectName="muted")
        self.meta.setTextFormat(Qt.PlainText)
        self.meta.setWordWrap(True)
        self.meta.setMaximumWidth(520)
        meta.addWidget(self.meta, 1)
        details_layout.addLayout(meta)

        self.text = QLabel("", objectName="heroText")
        self.text.setTextFormat(Qt.PlainText)
        self.text.setWordWrap(True)
        self.text.setMaximumWidth(560)
        self.text.setFont(heavy_font(14, QFont.Normal))
        details_layout.addWidget(self.text)

        self.activity = QWidget()
        stats = QHBoxLayout(self.activity)
        stats.setContentsMargins(0, 0, 0, 0)
        stats.setSpacing(24)
        players = QVBoxLayout()
        players.setSpacing(0)
        self.count = CountUp()
        players.addWidget(self.count)
        self.count_label = section_label("players online")
        players.addWidget(self.count_label)
        self.players_box = QWidget()
        self.players_box.setLayout(players)
        stats.addWidget(self.players_box)
        last = QVBoxLayout()
        last.setSpacing(0)
        self.last = QLabel("", objectName="heroStat")
        self.last.setFont(heavy_font(28, QFont.Black))
        last.addWidget(self.last)
        self.last_label = section_label("")
        last.addWidget(self.last_label)
        self.last_box = QWidget()
        self.last_box.setLayout(last)
        stats.addWidget(self.last_box)
        stats.addStretch()
        actions = QWidget()
        buttons = QHBoxLayout(actions)
        buttons.setContentsMargins(0, 0, 0, 0)
        buttons.setSpacing(8)
        self.play_btn = PillButton("Play", "s_play", "primary", big=True)
        self.play_btn.clicked.connect(self._play)
        buttons.addWidget(self.play_btn)
        self.second_btn = PillButton("Instance", "s_plus", "ghost", big=True)
        self.second_btn.clicked.connect(self._second)
        buttons.addWidget(self.second_btn)
        buttons.addStretch()

        self.more_section = QWidget()
        recent_layout = QVBoxLayout(self.more_section)
        recent_layout.setContentsMargins(0, 0, 0, 0)
        recent_layout.setSpacing(8)
        self.more_label = section_label("Recent servers")
        recent_layout.addWidget(self.more_label)
        self.more = QGridLayout()
        self.more.setSpacing(8)
        self.more.setAlignment(Qt.AlignTop | Qt.AlignLeft)
        recent_layout.addLayout(self.more)
        self.section_widgets = {
            "page": {"play": self.hero, "recent": self.more_section},
            "hero": {"title": title, "details": self.details, "stats": self.activity, "actions": actions},
        }
        self._apply_order(config.load().get("home_layout"))
        page.addStretch(1)

        self.timer = QTimer(self)
        self.timer.setInterval(PING_EVERY_MS)
        self.timer.timeout.connect(self.ping_all)

    def _apply_order(self, saved):
        self.home_order = {}
        saved = saved if isinstance(saved, dict) else {}
        for key, layout in (("page", self.page_sections), ("hero", self.hero_sections)):
            widgets = self.section_widgets[key]
            incoming = saved.get(key)
            incoming = incoming if isinstance(incoming, list) else []
            order = list(dict.fromkeys([name for name in incoming if isinstance(name, str) and name in widgets]
                                       + list(widgets)))
            self.home_order[key] = order
            for widget in widgets.values():
                layout.removeWidget(widget)
            for name in order:
                layout.addWidget(widgets[name])

    def _arrange(self):
        editor = _HomeLayoutEditor(self, self.home_order, self.SECTION_LABELS)
        if editor.exec() == Sheet.Accepted:
            order = editor.orders()
            config.save(dict(config.load(), home_layout=order))
            self._apply_order(order)

    # ------------------------------------------------------------ data

    def refresh(self):
        insts = instances.all_instances()
        try:
            self.entries = servers.recent_servers(insts)
        except Exception as e:  # never let a damaged file break the page
            print(f"[DART Client] couldn't read recent servers: {e}")
            self.entries = []
        # The featured server always leads: Home's Play button takes you straight into it.
        cfg = config.load()
        featured = str(cfg.get("featured_server") or "").strip()
        if featured and insts:
            seen = next((e for e in self.entries if e["address"].lower() == featured.lower()), None)
            last = max(insts, key=lambda i: i.data.get("last_played") or 0)
            entry = {"address": featured, "name": cfg.get("featured_name") or featured, "icon": seen and seen.get("icon"),
                     "last_played": seen["last_played"] if seen else 0, "inst": seen["inst"] if seen else last,
                     "featured": True}
            self.entries = [entry] + [e for e in self.entries if e is not seen]
            if self.entry is None or self.entry.get("featured"):
                self.entry = entry
        keep = self.entry["address"].lower() if self.entry else None
        pick = next((e for e in self.entries if e["address"].lower() == keep), None)
        self.show_entry(pick or (self.entries[0] if self.entries else None), animate=False)
        self.ping_all()

    def ping_all(self):
        for e in self.entries[:5]:
            self.ping(e["address"])

    def ping(self, address):
        if address in self.busy:
            return
        self.busy.add(address)

        def done(st, a=address):
            self.busy.discard(a)
            self.status[a] = st
            self._status_arrived(a)

        def failed(_msg, a=address):
            self.busy.discard(a)
            self.status[a] = None
            self._status_arrived(a)
        workers.run(servers.status, address, done=done, failed=failed)

    def _status_arrived(self, address):
        try:
            if self.entry and self.entry["address"] == address:
                self._show_status()
            for i in range(self.more.count()):
                w = self.more.itemAt(i).widget()
                if isinstance(w, ServerCard) and w.entry["address"] == address:
                    w.set_status(self.status.get(address))
        except RuntimeError:
            pass

    # ------------------------------------------------------------ view

    def show_entry(self, entry, animate=True):
        self.entry = entry
        insts = instances.all_instances()
        if entry is None:
            self._show_empty(insts)
        else:
            self.activity.show()
            self.chip.show()
            self.chip.set_text("Featured server" if entry.get("featured") else "Recent server")
            self.title.setText(entry["name"] if entry.get("featured") else servers.display_name(entry))
            self.icon.setPixmap(server_icon(entry.get("icon"), 30))
            self.icon.show()
            inst = entry["inst"]
            self.meta.setText(f"{entry['address']}   ·   {inst.name}")
            self.text.setText("Checking the server…")
            self.players_box.show()
            self.count.set_value(0)
            self.count.setText("–")
            self.last.setText(last_played(entry["last_played"]).replace("Played ", "").capitalize())
            self.last_label.setText("Last played here")
            self.last_box.show()
            self.play_btn.setText("Play")
            self.play_btn.icon_name = "s_play"
            self.second_btn.setText("Instance")
            self.second_btn.show()
            self.play_btn.updateGeometry()
            self._show_status()
            self._set_backdrop(inst, featured_picture() if entry.get("featured") else None)
        self._fill_more()
        if animate:
            for n, w in enumerate((self.chip, self.title, self.text, self.play_btn, self.second_btn)):
                fade_in(w, 280, 0, n * 45)

    def _show_empty(self, insts):
        self.chip.hide()
        self.icon.hide()
        self.players_box.hide()
        if insts:
            self.activity.show()
            last = max(insts, key=lambda i: i.data.get("last_played") or 0)
            self.title.setText(last.name)
            self.meta.setText(last.subtitle())
            self.text.clear()
            self.last.setText(last_played(last.data.get("last_played")).replace("Played ", "").capitalize())
            self.last_label.setText("Last played")
            self.last_box.show()
            self.play_btn.setText("Play")
            self.play_btn.icon_name = "s_play"
            self.second_btn.setText("Instance")
            self.second_btn.show()
            self._set_backdrop(last)
        else:
            self.activity.hide()
            self.title.setText("Create your first instance")
            self.meta.setText("")
            self.text.setText("Choose a Minecraft version to install Fabric and the in-game client.")
            self.last_box.hide()
            self.play_btn.setText("New instance")
            self.play_btn.icon_name = "s_plus"
            self.second_btn.hide()
            self._set_backdrop(None)

    def _show_status(self):
        e = self.entry
        if e is None:
            return
        if e["address"] not in self.status:
            self.chip.set_dot(Theme.p["faint"])
            return
        st = self.status[e["address"]]
        if st is None:
            self.chip.set_dot(OFFLINE)
            self.text.setText("The server didn't answer. It may be down, or your internet may be.")
            self.count.setText("–")
            self.count_label.setText("server offline")
        else:
            self.chip.set_dot(ONLINE)
            motd = st["motd"] or "A Minecraft server."
            self.text.setText(motd)
            self.count.set_value(st["online"])
            self.count_label.setText(f"of {count_text(st['max'])} online" if st["max"] else "players online")
            bits = [e["address"]]
            if st.get("version"):
                bits.append(st["version"])
            bits.append(f"{st['latency']} ms")
            bits.append(e["inst"].name)
            self.meta.setText("   ·   ".join(bits))
            if st.get("favicon") and not e.get("icon"):
                self.icon.setPixmap(server_icon(st["favicon"], 30))

    def _fill_more(self):
        from .pages import clear
        clear(self.more)
        others = [e for e in self.entries if e is not self.entry][:4]
        self.more_section.setVisible(bool(others))
        for i, e in enumerate(others):
            card = ServerCard(e)
            card.clicked.connect(lambda entry: self.show_entry(entry))
            card.set_status(self.status.get(e["address"])) if e["address"] in self.status else None
            self.more.addWidget(card, i // 2, i % 2)

    def _set_backdrop(self, inst, picture=None):
        shot = picture or (newest_screenshot(inst) if inst is not None else None)
        if shot == self._backdrop_src:
            return
        self._backdrop_src = shot
        self.hero.backdrop = QImage()
        if shot is not None:
            reader = QImageReader(str(shot))
            reader.setAutoTransform(True)
            size = reader.size()
            if size.isValid() and (size.width() > 1600 or size.height() > 1000):
                reader.setScaledSize(size.scaled(1600, 1000, Qt.KeepAspectRatio))
            self.hero.backdrop = reader.read()
        self.hero.update()

    def current_inst(self):
        if self.entry:
            return self.entry["inst"]
        insts = instances.all_instances()
        return max(insts, key=lambda i: i.data.get("last_played") or 0) if insts else None

    def _play(self):
        if self.entry:
            self.join.emit(self.entry["inst"], self.entry["address"])
            return
        inst = self.current_inst()
        if inst is None:
            self.new_instance.emit()
        else:
            self.play.emit(inst)

    def _second(self):
        inst = self.current_inst()
        if inst is not None:
            self.open_content.emit(inst)

    def showEvent(self, e):
        self.timer.start()
        super().showEvent(e)

    def hideEvent(self, e):
        self.timer.stop()
        super().hideEvent(e)
