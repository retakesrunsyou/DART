"""How calls look: the card at the top of a chat, and the small window that rings over
everything (even the game) so a call is one click to pick up, then stays as a little call bar
while the launcher is out of sight."""

import math
import struct
import tempfile
import wave
from pathlib import Path

from PySide6.QtCore import QEasingCurve, QPoint, QRectF, QSize, Qt, QTimer, QUrl, QVariantAnimation, Signal
from PySide6.QtGui import QColor, QFont, QGuiApplication, QPainter, QPen
from PySide6.QtWidgets import QFrame, QHBoxLayout, QLabel, QMenu, QPushButton, QVBoxLayout, QWidget

from .. import config
from .theme import Theme, avatar_pixmap, icon

GREEN, RED = "#2fa866", "#e0524c"


def _rgba(color: str, a: float) -> str:
    c = color.lstrip("#")
    return f"rgba({int(c[0:2], 16)}, {int(c[2:4], 16)}, {int(c[4:6], 16)}, {a})" if len(c) == 6 else color


def minutes(s: int) -> str:
    return f"{s // 3600}:{s // 60 % 60:02d}:{s % 60:02d}" if s >= 3600 else f"{s // 60}:{s % 60:02d}"


# ---------------------------------------------------------------------- a face that lights up when they talk

class TalkingFace(QWidget):
    """A player's face with a ring that glows while they talk, and a mic-off dot when muted."""

    def __init__(self, size: int, parent=None):
        super().__init__(parent)
        self.size_ = size
        self.pix = None
        self.level = 0.0
        self.muted = False
        self.pulse = 0.0          # 0..1, for ringing
        self.setFixedSize(size + 16, size + 16)

    def set_pixmap(self, pix):
        self.pix = pix
        self.update()

    def setPixmap(self, pix):     # so the shared face loader can fill it like a QLabel
        self.set_pixmap(pix)

    def set_level(self, level: float):
        level = max(0.0, min(1.0, level))
        # rises quickly, falls gently
        self.level = level if level > self.level else self.level * 0.6 + level * 0.4
        self.update()

    def set_muted(self, muted: bool):
        self.muted = muted
        self.update()

    def paintEvent(self, _e):
        p = QPainter(self)
        p.setRenderHint(QPainter.Antialiasing)
        s, pad = self.size_, 8
        r = QRectF(pad, pad, s, s)
        if self.pulse > 0:
            for k in (0.0, 0.5):
                t = (self.pulse + k) % 1.0
                c = QColor(GREEN)
                c.setAlphaF(0.45 * (1 - t))
                p.setPen(QPen(c, 2))
                grow = 7 * t
                p.drawRoundedRect(r.adjusted(-grow, -grow, grow, grow), s * 0.24 + grow, s * 0.24 + grow)
        if self.level > 0.04 and not self.muted:
            c = QColor(GREEN)
            c.setAlphaF(min(1.0, 0.35 + self.level))
            p.setPen(QPen(c, 2.5 + 2.5 * self.level))
            p.drawRoundedRect(r.adjusted(-3, -3, 3, 3), s * 0.24 + 3, s * 0.24 + 3)
        if self.pix is not None:
            p.drawPixmap(r.toRect(), self.pix)
        if self.muted:
            d = max(18, s // 3)
            dot = QRectF(pad + s - d * 0.75, pad + s - d * 0.75, d, d)
            p.setPen(Qt.NoPen)
            p.setBrush(QColor(RED))
            p.drawEllipse(dot)
            ic = icon("mic_off", "#ffffff", int(d * 0.62)).pixmap(int(d * 0.62), int(d * 0.62))
            p.drawPixmap(int(dot.x() + d * 0.19), int(dot.y() + d * 0.19), ic)
        p.end()


def round_button(name: str, tip: str, kind: str = "plain", size: int = 44, label: str = None) -> QWidget:
    """A round icon button, with a small caption under it when `label` is given."""
    b = QPushButton(objectName="roundBtn")
    b.setProperty("kind", kind)
    b.setFixedSize(size, size)
    b.setIcon(icon(name, "#ffffff" if kind in ("go", "stop", "on") else Theme.p["text"], int(size * 0.42)))
    b.setIconSize(QSize(int(size * 0.42), int(size * 0.42)))
    b.setToolTip(tip)
    b.setCursor(Qt.PointingHandCursor)
    if not label:
        return b
    w = QWidget(objectName="capWrap")
    v = QVBoxLayout(w)
    v.setContentsMargins(0, 0, 0, 0)
    v.setSpacing(4)
    v.addWidget(b, 0, Qt.AlignHCenter)
    cap = QLabel(label, objectName="btnCaption")
    cap.setAlignment(Qt.AlignHCenter)
    v.addWidget(cap)
    w.button = b
    return w


def button_style() -> str:
    p = Theme.p
    on_text = "#111111" if Theme.accent.lower() in ("#ffffff", "#fff") else "#ffffff"
    return f"""
QPushButton#roundBtn {{ background: {_rgba(p['text'], 0.10)}; border: none; border-radius: {{r}}px; }}
QPushButton#roundBtn:hover {{ background: {_rgba(p['text'], 0.18)}; }}
QPushButton#roundBtn:disabled {{ background: {_rgba(p['text'], 0.04)}; }}
QPushButton#roundBtn[kind="go"] {{ background: {GREEN}; }}
QPushButton#roundBtn[kind="go"]:hover {{ background: #38bb73; }}
QPushButton#roundBtn[kind="stop"] {{ background: {RED}; }}
QPushButton#roundBtn[kind="stop"]:hover {{ background: #ef615b; }}
QPushButton#roundBtn[kind="on"] {{ background: {RED}; }}
QLabel#btnCaption {{ color: {p['muted']}; font-size: 11px; }}
""".replace("{r}", "22")


def mic_menu(parent, call, after=None) -> QMenu:
    """Pick a microphone and switch noise suppression."""
    from .call import Call
    m = QMenu(parent)
    cfg = config.load()
    m.addSection("Microphone")
    current = cfg.get("call_mic", "")
    mics = Call.microphones()
    for i, (mid, name) in enumerate(mics):
        a = m.addAction(name + ("  (default)" if i == 0 else ""))
        a.setCheckable(True)
        a.setChecked(mid == current or (not current and i == 0))
        a.triggered.connect(lambda _=False, mid=mid, first=(i == 0): _set(call, "call_mic", "" if first else mid, after))
    if not mics:
        m.addAction("No microphone found").setEnabled(False)
    m.addSeparator()
    ns = m.addAction("Noise suppression")
    ns.setCheckable(True)
    ns.setChecked(cfg.get("call_noise", True))
    ns.triggered.connect(lambda on: _set(call, "call_noise", bool(on), after))
    ring = m.addAction("Ring out loud for calls")
    ring.setCheckable(True)
    ring.setChecked(cfg.get("call_ring", True))
    ring.triggered.connect(lambda on: _set(None, "call_ring", bool(on), after))
    return m


def _set(call, key, value, after):
    cfg = config.load()
    cfg[key] = value
    config.save(cfg)
    if call is not None:
        call.restart_mic()
    if after:
        after()


# ---------------------------------------------------------------------- the card in a chat

class CallCard(QFrame):
    """The call you're on (or one ringing), at the top of the chat with that friend."""
    mute = Signal()
    screen = Signal()
    hang_up = Signal()
    answer = Signal()
    decline = Signal()

    def __init__(self, page, person: dict, call=None, ringing=None, faces=None):
        super().__init__(objectName="callCard")
        self.page, self.person, self.call, self.ringing = page, person, call, ringing
        p = Theme.p
        self.setStyleSheet(f"""
QFrame#callCard {{ background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 {_rgba(p['text'], 0.09)},
                   stop:1 {_rgba(p['text'], 0.04)}); border: 1px solid {_rgba(p['text'], 0.10)}; border-radius: 16px; }}
QLabel, QWidget#capWrap {{ background: transparent; }}
QLabel#callName {{ font-size: 16px; font-weight: 700; }}
QLabel#callStatus {{ color: {p['muted']}; font-size: 12px; }}
""" + button_style())
        v = QVBoxLayout(self)
        v.setContentsMargins(18, 14, 18, 14)
        v.setSpacing(10)
        faces_row = QHBoxLayout()
        faces_row.setSpacing(18)
        faces_row.addStretch()
        self.them = TalkingFace(64)
        self.them.set_pixmap(avatar_pixmap(None, person["name"], 64))
        if faces:
            faces.get(person["uuid"], person["name"], 64, self.them)
        faces_row.addWidget(self.them)
        self.me = None
        if call is not None and call.state == "live":
            self.me = TalkingFace(44)
            me = page.account() or {}
            self.me.set_pixmap(avatar_pixmap(None, me.get("name", "You"), 44))
            if faces and me:
                faces.get(me.get("uuid", "").replace("-", ""), me.get("name", ""), 44, self.me)
            self.me.set_muted(call.muted)
            faces_row.addWidget(self.me, 0, Qt.AlignBottom)
        faces_row.addStretch()
        v.addLayout(faces_row)
        self.name = QLabel(person["name"], objectName="callName")
        self.name.setAlignment(Qt.AlignHCenter)
        v.addWidget(self.name)
        self.status = QLabel("", objectName="callStatus")
        self.status.setAlignment(Qt.AlignHCenter)
        v.addWidget(self.status)
        row = QHBoxLayout()
        row.setSpacing(16)
        row.addStretch()
        if ringing is not None:
            self.status.setText("wants to share their screen with you" if ringing.get("screen") else "is calling you")
            yes = round_button("phone", "Answer", "go", 48, "Answer")
            yes.button.clicked.connect(self.answer.emit)
            no = round_button("phone_off", "Decline", "stop", 48, "Decline")
            no.button.clicked.connect(self.decline.emit)
            row.addWidget(no)
            row.addWidget(yes)
            self._pulse = QVariantAnimation(self, startValue=0.0, endValue=1.0, duration=1400, loopCount=-1)
            self._pulse.valueChanged.connect(lambda t: (setattr(self.them, "pulse", float(t)), self.them.update()))
            self._pulse.start()
        else:
            live = call.state == "live"
            mute = round_button("mic_off" if call.muted else "mic", "Unmute" if call.muted else "Mute",
                                "on" if call.muted else "plain", 44, "Unmute" if call.muted else "Mute")
            mute.button.clicked.connect(self.mute.emit)
            share = round_button("screen", "Stop sharing" if call.sharing else "Share your screen",
                                 "go" if call.sharing else "plain", 44, "Stop sharing" if call.sharing else "Share screen")
            share.button.setEnabled(live)
            share.button.clicked.connect(self.screen.emit)
            gear = round_button("settings", "Microphone and noise suppression", "plain", 44, "Audio")
            gear.button.clicked.connect(lambda: mic_menu(self, call, None).exec(
                gear.button.mapToGlobal(QPoint(0, gear.button.height() + 4))))
            end = round_button("phone_off", "Hang up", "stop", 44, "Hang up")
            end.button.clicked.connect(self.hang_up.emit)
            for b in (mute, share, gear, end):
                row.addWidget(b)
            call.levels.connect(self._levels)
            call.peer_muted.connect(self.them.set_muted)
            self.them.set_muted(any(pp.get("muted") for pp in getattr(call, "peers", {}).values()))
            if not live:
                self._pulse = QVariantAnimation(self, startValue=0.0, endValue=1.0, duration=1400, loopCount=-1)
                self._pulse.valueChanged.connect(lambda t: (setattr(self.them, "pulse", float(t)), self.them.update()))
                self._pulse.start()
            self.tick()
        row.addStretch()
        v.addLayout(row)

    def tick(self):
        if self.call is None:
            return
        c = self.call
        try:
            if c.state == "calling":
                self.status.setText("Ringing…")
            elif c.state == "joining":
                self.status.setText("Connecting…")
            elif c.state == "live":
                hd = c._everyone_hd() if hasattr(c, "_everyone_hd") else False
                extra = " · HD voice" if hd and c.cleaner is not None else ""
                self.status.setText(minutes(c.duration()) + extra)
        except RuntimeError:
            pass

    def _levels(self, lv: dict):
        try:
            if self.me is not None:
                self.me.set_level(lv.get("me", 0.0))
            them = max((v for k, v in lv.items() if k != "me"), default=0.0)
            self.them.set_level(them)
        except RuntimeError:
            pass


# ---------------------------------------------------------------------- the window that rings over everything

class Ringtone:
    """A soft two-note chime, every two seconds, made on the fly (no sound file to ship)."""
    _file = None

    def __init__(self, parent):
        self.parent = parent
        self.effect = None
        self.tried = False

    def _ready(self):
        """Made on the first ring only, so starting the launcher never touches the sound system."""
        if self.tried:
            return self.effect is not None
        self.tried = True
        try:
            from PySide6.QtMultimedia import QSoundEffect
        except ImportError:
            return False
        if Ringtone._file is None:
            Ringtone._file = self._make()
        if Ringtone._file is None:
            return False
        self.effect = QSoundEffect(self.parent)
        self.effect.setSource(QUrl.fromLocalFile(str(Ringtone._file)))
        self.effect.setLoopCount(QSoundEffect.Infinite if hasattr(QSoundEffect, "Infinite") else -2)
        self.effect.setVolume(0.55)
        return True

    @staticmethod
    def _make():
        rate, total = 22050, 2.0
        notes = ((0.00, 659.25), (0.18, 987.77))   # E5 then B5
        frames = bytearray()
        for i in range(int(rate * total)):
            t = i / rate
            v = 0.0
            for start, f in notes:
                dt = t - start
                if 0 <= dt < 1.2:
                    env = min(1.0, dt * 200) * math.exp(-dt * 4.2)
                    v += env * (math.sin(2 * math.pi * f * dt) + 0.25 * math.sin(4 * math.pi * f * dt))
            frames += struct.pack("<h", int(max(-1.0, min(1.0, v * 0.38)) * 32767))
        try:
            path = Path(tempfile.gettempdir()) / "light-client-ring.wav"
            with wave.open(str(path), "wb") as w:
                w.setnchannels(1)
                w.setsampwidth(2)
                w.setframerate(rate)
                w.writeframes(bytes(frames))
            return path
        except OSError:
            return None

    def play(self):
        if config.load().get("call_ring", True) and self._ready():
            self.effect.play()

    def stop(self):
        if self.effect is not None:
            self.effect.stop()


class CallPopup(QWidget):
    """Rings over everything: picture, name, Answer and Decline (Enter / Esc). While you're on a
    call and the launcher is out of sight it turns into a small call bar with mute and hang up."""
    answer = Signal()
    decline = Signal()
    mute = Signal()
    hang_up = Signal()
    open_launcher = Signal()

    def __init__(self, faces=None):
        super().__init__(None, Qt.Tool | Qt.FramelessWindowHint | Qt.WindowStaysOnTopHint)
        self.setAttribute(Qt.WA_TranslucentBackground)
        self.setAttribute(Qt.WA_ShowWithoutActivating)
        self.setWindowTitle("Light Client call")
        self.faces = faces
        self.mode = None
        self.call = None
        self.ring = Ringtone(self)
        self.box = QFrame(self, objectName="popBox")
        outer = QVBoxLayout(self)
        outer.setContentsMargins(10, 10, 10, 10)
        outer.addWidget(self.box)
        self.lay = QHBoxLayout(self.box)
        self.lay.setContentsMargins(14, 12, 14, 12)
        self.lay.setSpacing(12)
        self.face = TalkingFace(48)
        self.lay.addWidget(self.face)
        col = QVBoxLayout()
        col.setSpacing(1)
        self.title = QLabel("", objectName="popName")
        self.sub = QLabel("", objectName="popSub")
        col.addStretch()
        col.addWidget(self.title)
        col.addWidget(self.sub)
        col.addStretch()
        self.lay.addLayout(col, 1)
        self.buttons = QHBoxLayout()
        self.buttons.setSpacing(8)
        self.lay.addLayout(self.buttons)
        self.pulse = QVariantAnimation(self, startValue=0.0, endValue=1.0, duration=1400, loopCount=-1)
        self.pulse.valueChanged.connect(lambda t: (setattr(self.face, "pulse", float(t)), self.face.update()))
        self.timer = QTimer(self, interval=1000, timeout=self._tick)
        self.slide = QVariantAnimation(self, duration=260, easingCurve=QEasingCurve.OutCubic)
        self.slide.valueChanged.connect(lambda y: self.move(self.x(), int(y)))

    def _style(self):
        p = Theme.p
        self.setStyleSheet(f"""
QFrame#popBox {{ background: {p['surface']}; border: 1px solid {p['border']}; border-radius: 16px; }}
QLabel {{ background: transparent; }}
QLabel#popName {{ color: {p['text']}; font-size: 14px; font-weight: 700; }}
QLabel#popSub {{ color: {p['muted']}; font-size: 12px; }}
""" + button_style().replace("22px", "19px"))

    def _clear_buttons(self):
        while self.buttons.count():
            w = self.buttons.takeAt(0).widget()
            if w:
                w.hide()
                w.setParent(None)
                w.deleteLater()

    def _place(self, animate=True):
        self.adjustSize()
        scr = QGuiApplication.primaryScreen()
        g = scr.availableGeometry() if scr else None
        if g is None:
            return
        x = g.right() - self.width() - 14
        y = g.bottom() - self.height() - 14
        if animate and not self.isVisible():
            self.move(x, g.bottom())
            self.show()
            self.slide.setStartValue(g.bottom())
            self.slide.setEndValue(y)
            self.slide.start()
        else:
            self.move(x, y)
            self.show()
        self.raise_()

    def show_ringing(self, person: dict, screen: bool = False):
        self._style()
        self.mode, self.call = "ringing", None
        self.timer.stop()
        if self.faces:
            self.faces.get(person["uuid"], person["name"], 48, self.face)
        self.face.set_pixmap(avatar_pixmap(None, person["name"], 48))
        if self.faces:
            self.faces.get(person["uuid"], person["name"], 48, self.face)
        self.face.set_muted(False)
        self.face.set_level(0)
        self.title.setText(person["name"])
        self.sub.setText("Incoming call · wants to share their screen" if screen else "Incoming call")
        self._clear_buttons()
        no = round_button("phone_off", "Decline (Esc)", "stop", 38)
        no.clicked.connect(self.decline.emit)
        yes = round_button("phone", "Answer (Enter)", "go", 38)
        yes.clicked.connect(self.answer.emit)
        self.buttons.addWidget(no)
        self.buttons.addWidget(yes)
        self.setFixedWidth(360)
        self.pulse.start()
        self.ring.play()
        self._place()
        self.activateWindow()   # so Enter / Esc work straight away (it doesn't steal focus from a game on its own)

    def show_call(self, call):
        """The small call bar while the launcher is hidden."""
        self._style()
        self.ring.stop()
        self.pulse.stop()
        self.face.pulse = 0.0
        if self.mode == "call" and self.call is call and self.isVisible():
            return
        self.mode, self.call = "call", call
        p = call.friend
        self.face.set_pixmap(avatar_pixmap(None, p["name"], 48))
        if self.faces:
            self.faces.get(p["uuid"], p["name"], 48, self.face)
        self.title.setText(p["name"])
        self._clear_buttons()
        self.mute_btn = round_button("mic", "Mute", "plain", 38)
        self.mute_btn.clicked.connect(self.mute.emit)
        open_btn = round_button("users", "Open Light Client", "plain", 38)
        open_btn.clicked.connect(self.open_launcher.emit)
        end = round_button("phone_off", "Hang up", "stop", 38)
        end.clicked.connect(self.hang_up.emit)
        for b in (self.mute_btn, open_btn, end):
            self.buttons.addWidget(b)
        try:
            call.levels.connect(self._levels)
        except RuntimeError:
            pass
        self.setFixedWidth(330)
        self._tick()
        self.timer.start()
        self._place()

    def _levels(self, lv):
        if self.mode == "call":
            self.face.set_level(max((v for k, v in lv.items() if k != "me"), default=0.0))

    def _tick(self):
        c = self.call
        if self.mode != "call" or c is None:
            return
        try:
            self.sub.setText({"calling": "Ringing…", "joining": "Connecting…"}.get(c.state, minutes(c.duration()))
                             + (" · muted" if c.muted else ""))
            self.mute_btn.setIcon(icon("mic_off" if c.muted else "mic", "#ffffff" if c.muted else Theme.p["text"], 16))
            self.mute_btn.setProperty("kind", "on" if c.muted else "plain")
            self.mute_btn.setToolTip("Unmute" if c.muted else "Mute")
            self.mute_btn.style().unpolish(self.mute_btn)
            self.mute_btn.style().polish(self.mute_btn)
        except RuntimeError:
            pass

    def close_popup(self):
        self.ring.stop()
        self.pulse.stop()
        self.timer.stop()
        self.mode, self.call = None, None
        self.hide()

    def keyPressEvent(self, e):
        if self.mode == "ringing" and e.key() in (Qt.Key_Return, Qt.Key_Enter):
            self.answer.emit()
        elif self.mode == "ringing" and e.key() == Qt.Key_Escape:
            self.decline.emit()
        else:
            super().keyPressEvent(e)
