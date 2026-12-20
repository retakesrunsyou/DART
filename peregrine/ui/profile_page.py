"""Library: one instance at a glance. Its details, quick actions (Play, Update all, Add mods)
and the optimization mods DART Client keeps on it, each with a switch."""

import re

from PySide6.QtCore import QPointF, QRectF, Qt, Signal
from PySide6.QtGui import QColor, QFont, QPainter, QPainterPath, QPen, QPixmap
from PySide6.QtWidgets import (
    QAbstractButton, QFrame, QHBoxLayout, QLabel, QMenu, QPushButton, QSizePolicy, QVBoxLayout, QWidget,
)

from .. import instances, modrinth, performance
from . import workers
from .pages import clear, last_played, scroll
from .theme import Theme, icon_pixmap, on_color, round_menu


def _version_of(filename: str, mc: str) -> str:
    """'sodium-fabric-0.6.13+mc1.21.1.jar' -> '0.6.13' (the mod's own version, not Minecraft's)."""
    name = re.sub(r"\.jar(\.disabled)?$", "", filename)
    name = re.sub(r"[+\-_]?mc\d+(\.\d+)+", "", name)   # "+mc1.21.1", "-mc1.21.1"
    name = name.replace(f"-{mc}-", "-").replace(f"-{mc}", "")
    for m in re.finditer(r"\d+(?:\.\d+)+(?:-(?:alpha|beta|rc|pre)[\w.]*)?", name):
        if m.group(0) != mc:
            return m.group(0)
    return ""


def _stats(inst):
    """What the game saved about its last session (average and 1% low FPS), or None."""
    import json
    try:
        s = json.loads((inst.game_dir / "peregrine-stats.json").read_text())
        if not isinstance(s, dict):
            return None
        avg, low = int(s.get("avg_fps", 0)), int(s.get("low_fps", -1))
        if avg <= 0 or low < 0:
            return None
        result = {"avg_fps": avg, "low_fps": low}
        details = [s.get(k) for k in ("frames", "measured_ms", "frames_25ms", "frames_50ms")]
        if all(type(n) is int for n in details):
            frames, elapsed, slow25, slow50 = details
            if frames > 0 and 0 < elapsed <= 2**63 and 0 <= slow50 <= slow25 <= frames:
                result.update(frames=frames, seconds=elapsed // 1000, slow25=slow25, slow50=slow50)
        return result
    except (OSError, ValueError, TypeError, OverflowError):
        return None


class Check(QAbstractButton):
    """A rounded accent checkbox."""

    def __init__(self, on: bool, parent=None):
        super().__init__(parent)
        self.setCheckable(True)
        self.setChecked(on)
        self.setCursor(Qt.PointingHandCursor)
        self.setFixedSize(24, 24)

    def paintEvent(self, _):
        p = QPainter(self)
        p.setRenderHint(QPainter.Antialiasing)
        r = QRectF(2, 2, 20, 20)
        path = QPainterPath()
        path.addRoundedRect(r, 5, 5)
        if self.isChecked():
            p.fillPath(path, QColor(Theme.accent))
            pen = QPen(QColor(on_color(Theme.accent)), 2.2)
            pen.setCapStyle(Qt.RoundCap)
            pen.setJoinStyle(Qt.RoundJoin)
            p.setPen(pen)
            p.drawPolyline([QPointF(7.5, 12.5), QPointF(10.8, 15.6), QPointF(16.8, 8.8)])
        else:
            p.setPen(QPen(QColor(Theme.p["faint"]), 1.6))
            p.drawPath(path)
        p.end()


class _Icon(QLabel):
    """A mod's icon in a rounded tile (its first letter until the real icon arrives)."""

    def __init__(self, name: str, size: int = 40):
        super().__init__()
        self.size_ = size
        self.setFixedSize(size, size)
        self.letter = name[:1].upper()
        self.pm = None

    def set_pixmap(self, pm: QPixmap):
        self.pm = pm
        self.update()

    def paintEvent(self, _):
        p = QPainter(self)
        p.setRenderHint(QPainter.Antialiasing)
        p.setRenderHint(QPainter.SmoothPixmapTransform)
        r = QRectF(0, 0, self.size_, self.size_)
        path = QPainterPath()
        path.addRoundedRect(r, 10, 10)
        p.fillPath(path, QColor(255, 255, 255, 16))
        if self.pm is not None and not self.pm.isNull():
            p.setClipPath(path)
            pad = 4
            p.drawPixmap(r.adjusted(pad, pad, -pad, -pad).toRect(), self.pm)
        else:
            f = QFont(self.font())
            f.setPixelSize(int(self.size_ * 0.45))
            f.setWeight(QFont.Bold)
            p.setFont(f)
            p.setPen(QColor(Theme.accent))
            p.drawText(r, Qt.AlignCenter, self.letter)
        p.end()


class _ModText(QLabel):
    """Keep long mod descriptions inside the row, with the full text on hover."""

    def __init__(self, text, name):
        super().__init__(text, objectName=name)
        self.setTextFormat(Qt.PlainText)
        self.full = text
        self.setAccessibleName(text)
        self.setSizePolicy(QSizePolicy.Ignored, QSizePolicy.Preferred)

    def resizeEvent(self, event):
        super().resizeEvent(event)
        shown = self.fontMetrics().elidedText(self.full, Qt.ElideRight, self.contentsRect().width())
        if shown != self.text():
            self.setText(shown)
            self.setToolTip(self.full if shown != self.full else "")


class ModRow(QFrame):
    toggled = Signal(str, bool)

    def __init__(self, slug: str, name: str, about: str, version: str, on: bool, installed: bool):
        super().__init__(objectName="modRow")
        self.slug = slug
        h = QHBoxLayout(self)
        h.setContentsMargins(12, 10, 14, 10)
        h.setSpacing(14)
        self.icon = _Icon(name)
        h.addWidget(self.icon)
        col = QVBoxLayout()
        col.setSpacing(2)
        col.addWidget(_ModText(name, "modName"))
        col.addWidget(_ModText(about[:1].upper() + about[1:], "modAbout"))
        h.addLayout(col, 1)
        ver = QLabel(version if installed else ("Pending" if on else "Off"), objectName="modVersion")
        self.version = ver
        h.addWidget(ver)
        self.setToolTip(f"{name} · {ver.text()}")
        self.check = Check(on)
        self.check.setAccessibleName(name)
        self.check.setToolTip("Use this mod in this instance")
        self.check.toggled.connect(lambda v: self.toggled.emit(self.slug, v))
        h.addWidget(self.check)

        def show(path, ic=self.icon):
            if path:
                try:
                    ic.set_pixmap(QPixmap(str(path)))
                except RuntimeError:
                    pass
        workers.run(modrinth.project_icon, slug, done=show)

    def resizeEvent(self, event):
        super().resizeEvent(event)
        width = event.size().width()
        self.version.setVisible(width >= 315 + self.version.sizeHint().width())
        self.icon.setVisible(width >= 230)


class LibraryPage(QWidget):
    play = Signal(object)
    update_all = Signal(object)
    add_mods = Signal(object)
    open_content = Signal(object)
    all_instances = Signal()

    def __init__(self):
        super().__init__(objectName="page")
        self.inst = None
        v = QVBoxLayout(self)
        v.setContentsMargins(32, 24, 32, 24)
        v.setSpacing(0)
        head = QHBoxLayout()
        head.setSpacing(12)
        self.title = QLabel(objectName="profileTitle")
        head.addWidget(self.title)
        head.addStretch(1)
        self.switch = QPushButton("Change instance", objectName="ghostSmall")
        self.switch.setCursor(Qt.PointingHandCursor)
        self.switch.setIcon(icon_pixmap_icon("library"))
        self.switch.clicked.connect(self.pick_instance)
        head.addWidget(self.switch, 0, Qt.AlignTop)
        v.addLayout(head)
        v.addSpacing(22)

        body = QHBoxLayout()
        body.setContentsMargins(0, 0, 0, 0)
        body.setSpacing(16)
        left = QVBoxLayout()
        left.setContentsMargins(0, 0, 0, 0)
        left.setSpacing(10)

        self.details = QFrame(objectName="card")
        d = QVBoxLayout(self.details)
        d.setContentsMargins(20, 18, 20, 18)
        d.setSpacing(12)
        d.addWidget(QLabel("Details", objectName="cardTitle"))
        self.rows = QVBoxLayout()
        self.rows.setSpacing(10)
        d.addLayout(self.rows)
        left.addWidget(self.details)

        left.addSpacing(6)
        self.play_btn = QPushButton("Play", objectName="bigAccent")
        self.play_btn.setCursor(Qt.PointingHandCursor)
        self.play_btn.setFixedHeight(42)
        self.play_btn.clicked.connect(lambda: self.inst and self.play.emit(self.inst))
        left.addWidget(self.play_btn)
        for text, sig in (("Update mods", self.update_all), ("Add mods", self.add_mods)):
            b = QPushButton(text, objectName="bigGhost")
            b.setCursor(Qt.PointingHandCursor)
            b.setFixedHeight(40)
            b.clicked.connect(lambda _=False, s=sig: self.inst and s.emit(self.inst))
            left.addWidget(b)
        left.addStretch(1)
        lw = QWidget()
        lw.setLayout(left)
        self.detail_scroll = scroll(lw)
        self.detail_scroll.setFixedWidth(248)
        body.addWidget(self.detail_scroll)

        self.mods_card = QFrame(objectName="card")
        m = QVBoxLayout(self.mods_card)
        m.setContentsMargins(20, 18, 20, 18)
        m.setSpacing(12)
        mh = QHBoxLayout()
        mh.addWidget(QLabel("Speed mods", objectName="cardTitle"))
        mh.addStretch(1)
        self.suite = QPushButton("All mods  ", objectName="chipBtn")
        self.suite.setCursor(Qt.PointingHandCursor)
        self.suite.setLayoutDirection(Qt.RightToLeft)
        self.suite.setIcon(icon_pixmap_icon("s_gear"))
        self.suite.setToolTip("All of this instance's mods")
        self.suite.clicked.connect(lambda: self.inst and self.open_content.emit(self.inst))
        mh.addWidget(self.suite)
        m.addLayout(mh)
        self.list_body = QWidget()
        self.list = QVBoxLayout(self.list_body)
        self.list.setContentsMargins(0, 0, 4, 0)
        self.list.setSpacing(8)
        m.addWidget(scroll(self.list_body), 1)
        self.mods_card.setMinimumWidth(260)
        self.mods_card.setMinimumHeight(220)
        body.addWidget(self.mods_card, 1)
        self.body_w = QWidget()
        self.body_w.setLayout(body)
        v.addWidget(self.body_w, 1)
        # nothing to show yet: one clear way forward instead of empty cards
        from .pages import empty_state
        self.empty = QWidget()
        ev = QVBoxLayout(self.empty)
        ev.addWidget(empty_state("library", "Nothing here yet",
                                 "Make an instance first. Its details and speed mods show up here."))
        go = QPushButton("Go to Instances", objectName="bigAccent")
        go.setCursor(Qt.PointingHandCursor)
        go.setFixedSize(200, 40)
        go.clicked.connect(self.all_instances.emit)
        ev.addWidget(go, 0, Qt.AlignHCenter)
        ev.addStretch(1)
        v.addWidget(self.empty, 1)
        self.empty.hide()

    def resizeEvent(self, event):
        super().resizeEvent(event)
        compact = event.size().height() < 575
        self.rows.setSpacing(4 if compact else 10)
        self.details.layout().setSpacing(6 if compact else 12)
        x, y = (16, 10) if compact else (20, 18)
        self.details.layout().setContentsMargins(x, y, x, y)

    # ------------------------------------------------------------------ data

    def show_instance(self, inst):
        self.inst = inst
        self.refresh()

    def refresh(self):
        insts = instances.all_instances()
        if self.inst is not None:
            self.inst = next((i for i in insts if i.folder == self.inst.folder), None)
        if self.inst is None:
            self.inst = max(insts, key=lambda i: i.data.get("last_played") or 0, default=None)
        inst = self.inst
        clear(self.rows)
        clear(self.list)
        self.switch.setVisible(len(insts) > 1)
        if inst is None:
            self.title.setText("Library")
            self.body_w.hide()
            self.empty.show()
            return
        self.empty.hide()
        self.body_w.show()
        self.play_btn.setEnabled(True)
        self.title.setText(inst.name)
        data = inst.data
        loader = data.get("loader", "vanilla")
        loader_text = "Vanilla" if loader == "vanilla" else f"{loader.capitalize()} {data.get('loader_version') or ''}".strip()
        on = data.get("performance", True) and loader == "fabric"
        tracked = data.get("perf_files") or {}
        off = set(data.get("perf_off") or [])
        discovered = [m for m in data.get("perf_auto") or [] if isinstance(m, dict) and m.get("slug")]
        discovered_by_slug = {m["slug"]: m for m in discovered}
        mods = inst.game_dir / "mods"
        mc = data.get("mc_version", "")
        entries = list(performance.MODS)
        for slug, info in discovered_by_slug.items():
            if slug not in performance.BASE_SLUGS:
                entries.append((slug, info.get("title") or slug,
                                info.get("description") or f"Selected for {info.get('feature', 'this device')}"))

        # Use one snapshot for the count and the switches. A filename in the
        # instance config can refer to a deleted or disabled mod.
        mod_rows = []
        active = selected = 0
        for slug, name, about in entries:
            fn = tracked.get(slug)
            disabled = bool(fn) and (mods / (fn + ".disabled")).is_file()
            installed = disabled or (bool(fn) and (mods / fn).is_file())
            enabled = on and slug not in off and not disabled
            if enabled:
                selected += 1
                if installed:
                    active += 1
            mod_rows.append((slug, name, about, _version_of(fn, mc) if fn else "", enabled, installed))
        if not selected:
            perf, color = "Off", Theme.p["muted"]
        elif active == selected:
            perf, color = f"{active} enabled", Theme.p["text"]
        else:
            perf, color = f"{active} ready · {selected - active} pending", Theme.p["text"]

        def field(label, value, col=None, hint=""):
            box = QVBoxLayout()
            box.setSpacing(1)
            caption = QLabel(label, objectName="detailLabel")
            val = QLabel(value, objectName="detailValue")
            val.setWordWrap(True)
            val.setAccessibleName(f"{label} {value}")
            if hint:
                caption.setToolTip(hint)
                val.setToolTip(hint)
                val.setAccessibleDescription(hint)
            if col:
                val.setStyleSheet(f"color: {col};")
            box.addWidget(caption)
            box.addWidget(val)
            return box

        self.rows.addLayout(field("Minecraft", data.get("mc_version", "?")))
        self.rows.addLayout(field("Loader", loader_text))
        hint = "Pending mods are checked for compatibility on the next launch." if active < selected else ""
        self.rows.addLayout(field("Speed mods", perf, color, hint))
        self.rows.addLayout(field("Last played", last_played(data.get("last_played")).replace("Played ", "").capitalize()))
        stats = _stats(inst)
        if stats:
            if "frames" in stats:
                metric = "1% low"
                minutes, seconds = divmod(stats["seconds"], 60)
                detail = (
                    "1% low uses the average duration of the slowest 1% of frames.\n"
                    f"{stats['frames']:,} frames measured over {minutes}m {seconds:02d}s\n"
                    f"{stats['slow25']:,} took at least 25 ms, including {stats['slow50']:,} at 50 ms or longer."
                )
            else:
                metric = "Sampled low"
                detail = "An older game build sampled FPS once a second. Play on the new build to see the 1% low and slow frame counts."
            session = QHBoxLayout()
            session.setSpacing(8)
            session.addLayout(field("Average FPS", str(stats["avg_fps"]), hint=detail), 1)
            session.addLayout(field(metric, str(stats["low_fps"]), hint=detail), 1)
            self.rows.addLayout(session)

        if loader != "fabric":
            note = QLabel("Speed mods need Fabric. DART Client moves this instance to Fabric when you press Play "
                          "with Performance mode on.", objectName="muted")
            note.setWordWrap(True)
            self.list.addWidget(note)
        for entry in mod_rows:
            row = ModRow(*entry)
            row.toggled.connect(self.set_mod)
            self.list.addWidget(row)
        self.list.addStretch(1)

    def set_mod(self, slug: str, on: bool):
        """Switch one optimization mod for this instance (the file is kept, just switched off)."""
        inst = self.inst
        if inst is None:
            return
        off = set(inst.data.get("perf_off") or [])
        fn = (inst.data.get("perf_files") or {}).get(slug)
        mods = inst.game_dir / "mods"
        try:
            if on:
                off.discard(slug)
                if fn and (mods / (fn + ".disabled")).exists():
                    (mods / (fn + ".disabled")).rename(mods / fn)
                updates = {"perf_off": sorted(off), "perf_checked": 0}
                if not inst.data.get("performance", True):
                    updates["performance"] = True
                inst.update(**updates)
            else:
                off.add(slug)
                if fn and (mods / fn).exists():
                    (mods / fn).rename(mods / (fn + ".disabled"))
                inst.update(perf_off=sorted(off))
        except OSError as e:
            print(f"[DART Client] couldn't switch {slug}: {e}")
        self.refresh()

    def pick_instance(self):
        menu = round_menu(QMenu(self))
        for inst in sorted(instances.all_instances(), key=lambda i: -i.data.get("last_played", 0)):
            act = menu.addAction(f"{inst.name}   ·   {inst.data.get('mc_version', '')}")
            act.triggered.connect(lambda _=False, i=inst: self.show_instance(i))
        menu.addSeparator()
        menu.addAction("All instances…").triggered.connect(self.all_instances.emit)
        menu.exec(self.switch.mapToGlobal(self.switch.rect().bottomLeft()))


def icon_pixmap_icon(name: str):
    from PySide6.QtGui import QIcon
    return QIcon(icon_pixmap(name, Theme.p["muted"], 16))
