"""A call with Light Client friends: voice, and your screen if you share it.

Everything that leaves this PC is locked with the call's key first (friends.CallLock), so the
service only passes along bytes it can't read. Frames are [kind][locked data]; the service adds
the sender's seat number after the kind.

Voice is cleaned up first (noise suppression, rumble filter, steady loudness: voice_dsp.py) and
sent as 32 kHz mono in 60 ms pieces, squeezed to 8 bits with mu-law ("HD", kind 4). Someone on an
older Light Client gets the old 16 kHz voice (kind 1) instead, and theirs still plays here.
A shared screen goes out as a JPEG up to 1280 wide, a few times a second.
"""

import json
import queue
import threading
import time
from array import array

from PySide6.QtCore import QBuffer, QByteArray, QIODevice, QObject, QTimer, Qt, Signal
from PySide6.QtGui import QGuiApplication, QImage

from .. import config, friends, voice_dsp, wsclient

AUDIO, SCREEN, CONTROL, AUDIO_HD = 1, 2, 3, 4
RATE = 16000                       # the old voice (kind 1)
HD_RATE = 32000                    # the new one (kind 4)
PIECE_MS = 60
PIECE = RATE * PIECE_MS // 1000 * 2   # bytes of old 16-bit audio in 60 ms
SCREEN_FPS = 4
SCREEN_WIDTH = 1280


# ---------------------------------------------------------------------- mu-law

def _ulaw_tables():
    BIAS, CLIP = 0x84, 32635
    enc = bytearray(65536)
    for u in range(65536):
        s = u - 65536 if u >= 32768 else u
        sign = 0x80 if s < 0 else 0
        s = min(abs(s), CLIP) + BIAS
        exp, mask = 7, 0x4000
        while exp > 0 and not s & mask:
            exp -= 1
            mask >>= 1
        mant = (s >> (exp + 3)) & 0x0F
        enc[u] = ~(sign | (exp << 4) | mant) & 0xFF
    lo, hi = bytearray(256), bytearray(256)
    for b in range(256):
        v = ~b & 0xFF
        sign, exp, mant = v & 0x80, (v >> 4) & 7, v & 0x0F
        s = (((mant << 3) + BIAS) << exp) - BIAS
        s = -s if sign else s
        u = s & 0xFFFF
        lo[b], hi[b] = u & 0xFF, u >> 8
    return bytes(enc), bytes(lo), bytes(hi)


_ENC, _LO, _HI = _ulaw_tables()


def ulaw_encode(pcm: bytes) -> bytes:
    samples = array("H")
    samples.frombytes(pcm[: len(pcm) // 2 * 2])
    return bytes(_ENC[s] for s in samples)


def ulaw_encode_fast(pcm: bytes) -> bytes:
    """The same with numpy (for the bigger HD pieces)."""
    np = voice_dsp.np
    if np is None:
        return ulaw_encode(pcm)
    return _ENC_NP[np.frombuffer(pcm[: len(pcm) // 2 * 2], dtype="<u2")].tobytes()


_ENC_NP = voice_dsp.np.frombuffer(_ENC, dtype="uint8") if voice_dsp.np is not None else None


def ulaw_decode(data: bytes) -> bytes:
    out = bytearray(len(data) * 2)
    out[0::2] = data.translate(_LO)
    out[1::2] = data.translate(_HI)
    return bytes(out)


# ---------------------------------------------------------------------- the call

class Call(QObject):
    """One call. States: "calling" (waiting for them), "live", "ended"."""
    state_changed = Signal(str)
    members_changed = Signal(list)
    screen_frame = Signal(object, str)     # QImage, who
    sharing_changed = Signal(str, bool)    # who, sharing
    levels = Signal(object)                # "me" and each seat -> 0..1 loudness (for the talking rings)
    peer_muted = Signal(bool)              # the other side muted or unmuted
    problem = Signal(str)
    _incoming = Signal(int, int, bytes)    # kind, seat, data (from the network thread)
    _text = Signal(str)
    _closed = Signal(str)

    def __init__(self, client, friend: dict, room: str, key: bytes, outgoing: bool, parent=None):
        super().__init__(parent)
        self.client, self.friend, self.room, self.outgoing = client, friend, room, outgoing
        self.lock = friends.CallLock(key)
        self.state = "calling" if outgoing else "joining"
        self.started = 0.0
        self.muted = False
        self.sharing = False
        self.seats = {}          # seat -> {"uuid", "name"}
        self.my_seat = 0
        self.ws = None
        self.out = queue.Queue(maxsize=64)
        self.screen_busy = False
        self.mic = self.mic_io = None
        self.speakers = {}       # seat -> (sink, io)
        self.mic_buf = b""
        self.cleaner = None
        self.mic_rate = RATE
        self.peers = {}          # seat -> what they said about themselves (muted, hd...)
        self._levels = {}
        self.capture = None
        self.screen_timer = None
        self._incoming.connect(self._on_frame, Qt.QueuedConnection)
        self._text.connect(self._on_text, Qt.QueuedConnection)
        self._closed.connect(self._on_closed, Qt.QueuedConnection)
        self.give_up = QTimer(self, singleShot=True, interval=45_000, timeout=self._no_answer)
        self.level_timer = QTimer(self, interval=100, timeout=self._send_levels)

    # ---- starting and ending

    def start(self):
        threading.Thread(target=self._run, daemon=True).start()
        threading.Thread(target=self._send_loop, daemon=True).start()
        if self.outgoing:
            self.give_up.start()
        self.state_changed.emit(self.state)

    def _run(self):
        try:
            self.ws = self.client.join_call(self.room)
        except Exception as e:
            self._closed.emit(str(e) or "Couldn't connect the call")
            return
        last_ping = time.time()
        try:
            while True:
                kind, data = self.ws.recv()
                if kind == wsclient.TEXT:
                    self._text.emit(data)
                elif len(data) > 2:
                    try:
                        plain = self.lock.unlock(data[2:])
                    except Exception:
                        continue   # not locked with our key: ignore it
                    self._incoming.emit(data[0], data[1], plain)
                if time.time() - last_ping > 25:
                    self.out.put_nowait(("text", "ping"))
                    last_ping = time.time()
        except wsclient.Closed as e:
            if self.state != "ended":
                self._closed.emit(str(e))

    def _send_loop(self):
        while True:
            item = self.out.get()
            if item is None:
                return
            what, data = item
            ws = self.ws
            if ws is None:
                continue
            try:
                ws.send_text(data) if what == "text" else ws.send_binary(data)
            except wsclient.Closed:
                return
            finally:
                if what == "screen":
                    self.screen_busy = False

    def _send(self, kind: int, data: bytes, what: str = "bin"):
        if self.state == "ended":
            return
        try:
            self.out.put_nowait((what, bytes([kind]) + self.lock.lock(data)))
        except queue.Full:
            if what == "screen":   # the line is slow: drop this piece rather than fall behind
                self.screen_busy = False

    def hang_up(self, reason: str = ""):
        if self.state == "ended":
            return
        was_live = self.state == "live"
        self.state = "ended"
        self.give_up.stop()
        self._stop_audio()
        self.stop_screen()
        try:
            self.out.put_nowait(None)
        except queue.Full:
            pass
        if self.ws:
            threading.Thread(target=self.ws.close, daemon=True).start()
        seconds = int(time.time() - self.started) if was_live else 0
        self.ended_seconds = seconds
        self.ended_reason = reason
        self.state_changed.emit("ended")

    def duration(self) -> int:
        return int(time.time() - self.started) if self.state == "live" else 0

    def _no_answer(self):
        if self.state == "calling":
            self.hang_up("no answer")

    def _on_closed(self, why: str):
        if self.state != "ended":
            self.problem.emit(why)
            self.hang_up("lost")

    # ---- the room

    def _on_text(self, text: str):
        if text == "pong":
            return
        try:
            msg = json.loads(text)
        except ValueError:
            return
        if msg.get("type") == "welcome":
            self.my_seat = msg.get("id", 0)
        elif msg.get("type") == "members":
            self.seats = {m["id"]: m for m in msg.get("members", [])}
            others = [m for s, m in self.seats.items() if s != self.my_seat]
            self.members_changed.emit(others)
            if others and self.state in ("calling", "joining"):
                self.state = "live"
                self.started = time.time()
                self.give_up.stop()
                self._start_audio()
                self.state_changed.emit("live")
                self._control()
            elif not others and self.state == "live":
                self.hang_up("they left")
            for key in list(self.speakers):
                if key[0] not in self.seats:
                    sink, _ = self.speakers.pop(key)
                    sink.stop()
            for seat in list(self.peers):
                if seat not in self.seats:
                    self.peers.pop(seat)

    def _who(self, seat: int) -> str:
        m = self.seats.get(seat)
        return friends.cached_name(m["uuid"], m.get("name", "")) if m else "Someone"

    def _on_frame(self, kind: int, seat: int, data: bytes):
        if kind == AUDIO:
            self._play(seat, data, RATE)
        elif kind == AUDIO_HD:
            self._play(seat, data, HD_RATE)
        elif kind == SCREEN:
            img = QImage.fromData(data, "JPG")
            if not img.isNull():
                self.screen_frame.emit(img, self._who(seat))
        elif kind == CONTROL:
            try:
                c = json.loads(data)
            except ValueError:
                return
            was = self.peers.get(seat, {})
            self.peers[seat] = c
            if bool(was.get("muted")) != bool(c.get("muted")):
                self.peer_muted.emit(bool(c.get("muted")))
            if bool(was.get("sharing")) != bool(c.get("sharing")):
                self.sharing_changed.emit(self._who(seat), bool(c.get("sharing")))
            if not was:   # say who we are back, so they know we take HD voice too
                self._control()

    def _control(self):
        self._send(CONTROL, json.dumps({"muted": self.muted, "sharing": self.sharing, "hd": True}).encode())

    def _everyone_hd(self) -> bool:
        others = [s for s in self.seats if s != self.my_seat]
        return bool(others) and all(self.peers.get(s, {}).get("hd") for s in others)

    # ---- voice

    def _format(self, rate, channels=1):
        from PySide6.QtMultimedia import QAudioFormat
        f = QAudioFormat()
        f.setSampleRate(rate)
        f.setChannelCount(channels)
        f.setSampleFormat(QAudioFormat.Int16)
        return f

    @staticmethod
    def microphones():
        """[(id, name)] of the microphones, the default first."""
        try:
            from PySide6.QtMultimedia import QMediaDevices
        except ImportError:
            return []
        out = []
        default = QMediaDevices.defaultAudioInput()
        for d in QMediaDevices.audioInputs():
            item = (bytes(d.id()).hex(), d.description())
            out.insert(0, item) if d.id() == default.id() else out.append(item)
        return out

    def _mic_device(self):
        from PySide6.QtMultimedia import QMediaDevices
        want = config.load().get("call_mic", "")
        if want:
            for d in QMediaDevices.audioInputs():
                if bytes(d.id()).hex() == want:
                    return d
        return QMediaDevices.defaultAudioInput()

    def _start_audio(self):
        try:
            from PySide6.QtMultimedia import QAudioSource
        except ImportError:
            self.problem.emit("This Light Client can't use the microphone (Qt Multimedia is missing).")
            return
        self.level_timer.start()
        dev = self._mic_device()
        if dev.isNull():
            self.problem.emit("No microphone found. You can still hear them.")
            return
        # the microphone's own rate when it's a usual one (no resampling in the system), cleaned up here
        rates = []
        if voice_dsp.available():
            pref = dev.preferredFormat().sampleRate()
            rates = [r for r in (pref, 48000, 44100, 32000) if r and r % 50 == 0 and r >= 16000]
        rates.append(RATE)
        fmt = None
        for r in dict.fromkeys(rates):
            f = self._format(r)
            if dev.isFormatSupported(f):
                fmt = f
                break
        if fmt is None:
            fmt = self._format(RATE)   # let the system convert, as before
        self.mic_rate = fmt.sampleRate()
        self.cleaner = None
        if voice_dsp.available():
            try:
                self.cleaner = voice_dsp.Cleaner(self.mic_rate, (HD_RATE, RATE),
                                                 suppress=config.load().get("call_noise", True))
            except Exception:
                self.cleaner = None
        self.mic_buf = b""
        self.hd_buf, self.sd_buf = b"", b""
        self.mic = QAudioSource(dev, fmt, self)
        self.mic.setBufferSize(self.mic_rate * 2 * 120 // 1000)
        self.mic_io = self.mic.start()
        if self.mic_io is None:
            self.problem.emit("Couldn't open the microphone.")
            return
        self.mic_io.readyRead.connect(self._mic_ready)

    def restart_mic(self):
        """After picking another microphone or switching noise suppression."""
        if self.state != "live":
            return
        if self.mic:
            self.mic.stop()
        self.mic = self.mic_io = None
        self._start_audio()

    def _mic_ready(self):
        if not self.mic_io:
            return
        raw = bytes(self.mic_io.readAll())
        if self.cleaner is None:   # no numpy: the old way
            self.mic_buf += raw
            self._levels["me"] = 0.0 if self.muted else voice_dsp.rms_level(raw)
            while len(self.mic_buf) >= PIECE:
                piece, self.mic_buf = self.mic_buf[:PIECE], self.mic_buf[PIECE:]
                if not self.muted:
                    self._send(AUDIO, ulaw_encode(piece))
            return
        out = self.cleaner.process(raw)
        self.hd_buf += out[HD_RATE]
        self.sd_buf += out[RATE]
        self._levels["me"] = 0.0 if self.muted else min(1.0, self.cleaner.last_rms * self.cleaner.level * 6.0)
        hd_piece = HD_RATE * PIECE_MS // 1000 * 2
        hd = self._everyone_hd()
        while len(self.hd_buf) >= hd_piece and len(self.sd_buf) >= PIECE:
            a, self.hd_buf = self.hd_buf[:hd_piece], self.hd_buf[hd_piece:]
            b, self.sd_buf = self.sd_buf[:PIECE], self.sd_buf[PIECE:]
            if not self.muted:
                if hd:
                    self._send(AUDIO_HD, ulaw_encode_fast(a))
                else:
                    self._send(AUDIO, ulaw_encode_fast(b))

    def _play(self, seat: int, data: bytes, rate: int):
        key = (seat, rate)
        if key not in self.speakers:
            try:
                from PySide6.QtMultimedia import QAudioSink, QMediaDevices
            except ImportError:
                return
            sink = QAudioSink(QMediaDevices.defaultAudioOutput(), self._format(rate), self)
            sink.setBufferSize(rate * 2 // 2)   # half a second of room for an uneven line
            io = sink.start()
            if io is None:
                return
            io.write(QByteArray(bytes(rate * 2 * 80 // 1000)))   # a little cushion so the first gap doesn't crackle
            self.speakers[key] = (sink, io)
        sink, io = self.speakers[key]
        pcm = ulaw_decode(data)
        self._levels[seat] = voice_dsp.rms_level(pcm)
        if sink.bytesFree() >= len(pcm):
            io.write(QByteArray(pcm))
        # else: it's running behind; skip this piece so the delay doesn't grow

    def _send_levels(self):
        lv = dict(self._levels)
        for k in self._levels:
            self._levels[k] *= 0.5   # fades when nothing new comes in
        self.levels.emit(lv)

    def set_muted(self, muted: bool):
        self.muted = muted
        self._control()

    def _stop_audio(self):
        self.level_timer.stop()
        if self.mic:
            self.mic.stop()
        self.mic = self.mic_io = None
        for sink, _ in self.speakers.values():
            sink.stop()
        self.speakers.clear()

    # ---- sharing your screen

    def start_screen(self):
        if self.sharing or self.state != "live":
            return
        self.sharing = True
        started = False
        try:
            from PySide6.QtMultimedia import QMediaCaptureSession, QScreenCapture, QVideoSink
            self.capture = QScreenCapture(self)
            self.capture.setScreen(QGuiApplication.primaryScreen())
            self.session = QMediaCaptureSession(self)
            self.session.setScreenCapture(self.capture)
            self.sink = QVideoSink(self)
            self.session.setVideoSink(self.sink)
            self.last_frame = 0.0
            self.sink.videoFrameChanged.connect(self._video_frame)
            self.capture.errorOccurred.connect(lambda *_: self._fallback_screen())
            self.capture.start()
            started = True
        except Exception:
            started = False
        if not started:
            self._fallback_screen()
        self._control()

    def _fallback_screen(self):
        """Older systems: grab the screen with a timer instead."""
        if self.screen_timer or not self.sharing:
            return
        if self.capture:
            self.capture.stop()
            self.capture = None
        self.screen_timer = QTimer(self, interval=1000 // SCREEN_FPS, timeout=self._grab)
        self.screen_timer.start()

    def _grab(self):
        screen = QGuiApplication.primaryScreen()
        if screen:
            self._send_image(screen.grabWindow(0).toImage())

    def _video_frame(self, frame):
        now = time.time()
        if now - self.last_frame < 1.0 / SCREEN_FPS:
            return
        self.last_frame = now
        self._send_image(frame.toImage())

    def _send_image(self, img: QImage):
        if img.isNull() or self.screen_busy:
            return
        if img.width() > SCREEN_WIDTH:
            img = img.scaledToWidth(SCREEN_WIDTH, Qt.SmoothTransformation)
        buf = QBuffer()
        buf.open(QIODevice.WriteOnly)
        img.save(buf, "JPG", 55)
        data = bytes(buf.data())
        if len(data) < 900_000:
            self.screen_busy = True
            self._send(SCREEN, data, "screen")

    def stop_screen(self):
        was = self.sharing
        self.sharing = False
        if self.capture:
            self.capture.stop()
            self.capture = None
        if self.screen_timer:
            self.screen_timer.stop()
            self.screen_timer = None
        if was and self.state == "live":
            self._control()
