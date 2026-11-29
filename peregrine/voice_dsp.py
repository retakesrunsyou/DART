"""Cleaning up the microphone for calls: noise suppression, a rumble filter and steady loudness.

Works on 20 ms pieces with numpy, in the frequency domain (half-overlapping windows), so it
can also hand the voice back at another sample rate without a separate resampler:
- the noise floor of every frequency is learned while you talk (it follows the quietest level
  heard lately), and each frequency is turned down by how much of it is noise. The gain is
  smoothed over time, which keeps the leftover hiss from "twinkling".
- everything below 90 Hz (desk bumps, fans, mains hum) is taken out.
- quiet voices are brought up and loud ones down towards one level, and a soft limiter
  stops shouting from clipping.
- when nobody is talking the line drops to near silence instead of carrying the room.

Without numpy the voice is sent as it comes from the microphone.
"""

try:
    import numpy as np
except ImportError:   # pragma: no cover - the apps ship numpy
    np = None

FRAME_MS = 20


def available() -> bool:
    return np is not None


class Cleaner:
    """Feed it 16-bit mono PCM at `rate`; get back 16-bit mono PCM at each rate in `outs`."""

    def __init__(self, rate: int, outs=(32000,), suppress: bool = True, strength: float = 1.0):
        if np is None:
            raise RuntimeError("numpy is missing")
        if rate % 50 or any(o % 50 for o in outs):
            raise ValueError("rates must be a multiple of 50 Hz")
        self.rate, self.outs = rate, tuple(outs)
        self.suppress = suppress
        self.strength = max(0.0, min(1.5, strength))
        self.n = rate * FRAME_MS // 1000            # window length (20 ms)
        self.hop = self.n // 2
        self.win = np.sqrt(np.hanning(self.n + 1)[:-1]).astype(np.float64)   # sqrt-Hann: analysis * synthesis = Hann
        self.bins = self.n // 2 + 1
        freqs = np.fft.rfftfreq(self.n, 1.0 / rate)
        self.low_cut = freqs < 90.0
        self.speech = (freqs > 300) & (freqs < 3800)
        self.noise = None                            # learned noise power per frequency
        self.smooth = None                           # smoothed power (for following the noise)
        self.gain = np.ones(self.bins)
        self.prev_clean = np.zeros(self.bins)
        self.frames = 0
        self.inbuf = np.zeros(0)
        self.tail = np.zeros(self.n)                 # input carried over to the next window
        self.out_n = {o: o * FRAME_MS // 1000 for o in self.outs}
        self.out_win = {o: np.sqrt(np.hanning(m + 1)[:-1]) for o, m in self.out_n.items()}
        self.overlap = {o: np.zeros(m // 2) for o, m in self.out_n.items()}
        self.level = 1.0                             # loudness gain (slowly following your voice)
        self.voice = 0.0                             # 0..1: how sure it is that someone is talking
        self.last_rms = 0.0                          # for the "you're talking" ring

    # ---- the public part

    def process(self, pcm: bytes) -> dict:
        """Returns {rate: bytes} with as many finished pieces as this input completes (may be empty)."""
        x = np.frombuffer(pcm[: len(pcm) // 2 * 2], dtype="<i2").astype(np.float64) / 32768.0
        self.inbuf = np.concatenate((self.inbuf, x))
        out = {o: [] for o in self.outs}
        while len(self.inbuf) >= self.hop:
            chunk, self.inbuf = self.inbuf[: self.hop], self.inbuf[self.hop:]
            frame = np.concatenate((self.tail[self.hop:], chunk))
            self.tail = frame
            for o, y in self._window(frame).items():
                out[o].append(y)
        return {o: self._pcm(np.concatenate(v)) if v else b"" for o, v in out.items()}

    # ---- one window

    def _window(self, frame):
        spec = np.fft.rfft(frame * self.win)
        power = spec.real ** 2 + spec.imag ** 2
        self.frames += 1
        if self.noise is None:
            self.noise = power.copy() + 1e-10
            self.smooth = power.copy()
        # follow the noise floor: the smoothed power's recent minimum, creeping up slowly so a
        # change of room is learned within a couple of seconds
        self.smooth = 0.8 * self.smooth + 0.2 * power
        if self.frames < 25:   # the first quarter second: take the quietest level heard so far
            self.noise = np.minimum(self.noise, self.smooth)
        else:                  # then let it creep up about 3 dB every two seconds unless it gets quieter
            self.noise = np.where(self.smooth < self.noise, self.smooth, self.noise * 1.0035)

        noise = self.noise * 2.2   # the quietest level sits under the average noise: lift it to the average
        snr_post = power / (noise + 1e-12)
        speech_snr = power[self.speech].sum() / (noise[self.speech].sum() + 1e-12)
        talking = 1.0 if speech_snr > 3.0 else 0.0
        self.voice = 0.75 * self.voice + 0.25 * talking if talking < self.voice else 0.4 * self.voice + 0.6 * talking

        if self.suppress:
            # decision-directed a-priori SNR (Ephraim-Malah), then a Wiener gain
            prio = 0.96 * self.prev_clean / (noise + 1e-12) + 0.04 * np.maximum(snr_post - 1.0, 0.0)
            over = 1.0 + 0.8 * self.strength
            g = prio / (prio + over)
            floor = 0.06 if self.strength >= 1.0 else 0.15
            # between words, the floor goes lower still: the room fades out
            floor = floor * (0.35 + 0.65 * self.voice)
            g = np.maximum(g, floor)
            self.gain = np.where(g > self.gain, 0.6 * g + 0.4 * self.gain, 0.3 * g + 0.7 * self.gain)
            spec = spec * self.gain
            self.prev_clean = (self.gain ** 2) * power
        spec[self.low_cut] = 0.0
        return {o: self._resynth(spec, o) for o in self.outs}

    def _resynth(self, spec, o):
        m = self.out_n[o]
        bins = m // 2 + 1
        if bins <= len(spec):
            s = spec[:bins]
        else:
            s = np.concatenate((spec, np.zeros(bins - len(spec), dtype=spec.dtype)))
        y = np.fft.irfft(s, m) * (m / self.n) * self.out_win[o]
        half = m // 2
        done = self.overlap[o] + y[:half]
        self.overlap[o] = y[half:].copy()
        return done

    def _pcm(self, y):
        # steady loudness: aim the talking level at about -20 dBFS, at most 4x up, never boost noise
        rms = float(np.sqrt(np.mean(y * y)) + 1e-9)
        self.last_rms = rms
        if self.voice > 0.5 and rms > 0.003:
            want = min(4.0, max(0.5, 0.1 / rms))
            self.level += (want - self.level) * (0.08 if want < self.level else 0.02)
        y = y * self.level
        y = np.tanh(y * 1.2) / np.tanh(1.2)          # soft limiter
        return (np.clip(y, -1.0, 1.0) * 32767.0).astype("<i2").tobytes()


def rms_level(pcm: bytes) -> float:
    """0..1 loudness of 16-bit PCM, for the talking rings."""
    if not pcm:
        return 0.0
    if np is not None:
        x = np.frombuffer(pcm[: len(pcm) // 2 * 2], dtype="<i2").astype(np.float64) / 32768.0
        return float(min(1.0, np.sqrt(np.mean(x * x)) * 6.0)) if len(x) else 0.0
    from array import array
    a = array("h")
    a.frombytes(pcm[: len(pcm) // 2 * 2])
    if not a:
        return 0.0
    step = max(1, len(a) // 200)
    vals = a[::step]
    return min(1.0, (sum(v * v for v in vals) / len(vals)) ** 0.5 / 32768.0 * 6.0)
