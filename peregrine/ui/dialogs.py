"""Pop-up windows: Microsoft sign-in, new instance, instance settings."""

from PySide6.QtCore import Qt, QUrl
from PySide6.QtGui import QDesktopServices, QFont, QGuiApplication
from PySide6.QtWidgets import (
    QAbstractSpinBox, QCheckBox, QComboBox, QFormLayout, QHBoxLayout, QLabel, QLineEdit, QPushButton, QScrollArea,
    QSlider, QSpinBox, QVBoxLayout, QWidget,
)

from .. import auth, config, fabric, game, hardware, instances, performance
from . import workers
from .sheet import Sheet, tell
from .theme import Theme
from .widgets import Toggle


def _toggle_row(text: str, checked: bool, sub: str = ""):
    """A label (and a quieter line under it, if given) with a switch on the right, used in forms."""
    w = QWidget()
    h = QHBoxLayout(w)
    h.setContentsMargins(0, 0, 0, 0)
    h.setSpacing(12)
    label = QLabel(text)
    label.setWordWrap(True)
    t = Toggle(checked)
    if sub:
        words = QVBoxLayout()
        words.setSpacing(1)
        label.setStyleSheet("font-weight: 600;")
        words.addWidget(label)
        hint = QLabel(sub, objectName="muted")
        hint.setWordWrap(True)
        hint.setStyleSheet("font-size: 12px;")
        words.addWidget(hint)
        h.addLayout(words, 1)
    else:
        h.addWidget(label, 1)
    h.addWidget(t, 0, Qt.AlignVCenter)
    w.toggle, w.label = t, label
    return w


def _buttons(dialog, ok_text: str):
    from .modern import PillButton
    row = QHBoxLayout()
    row.setSpacing(10)
    row.addStretch()
    cancel = PillButton("Cancel", None, "ghost")
    cancel.clicked.connect(dialog.reject)
    ok = PillButton(ok_text, "check", "primary")
    ok.clicked.connect(dialog.accept)
    row.addWidget(cancel)
    row.addWidget(ok)
    dialog.set_default(ok)
    return row, ok


def _title(text: str, sub: str = "") -> QWidget:
    w = QWidget()
    v = QVBoxLayout(w)
    v.setContentsMargins(0, 0, 40, 8)
    v.setSpacing(6)
    v.addWidget(QLabel(text, objectName="sheetTitle"))
    if sub:
        s = QLabel(sub, objectName="sheetText")
        s.setWordWrap(True)
        v.addWidget(s)
    return w


class LoginDialog(Sheet):
    def __init__(self, parent, client_id: str):
        super().__init__(parent)
        self.setWindowTitle("Sign in with Microsoft")
        self.client_id, self.flow, self.account, self.cancelled = client_id, None, None, False

        v = QVBoxLayout(self)
        v.setContentsMargins(24, 22, 24, 20)
        v.setSpacing(12)
        v.addWidget(_title("Sign in with Microsoft",
                           "Use the Microsoft account that owns Minecraft: Java Edition. "
                           "Your password stays with Microsoft."))
        self.code = QLabel("…")
        code_font = QFont(self.code.font())
        code_font.setPointSize(28)
        code_font.setBold(True)
        self.code.setFont(code_font)
        self.code.setAlignment(Qt.AlignCenter)
        self.code.setTextInteractionFlags(Qt.TextSelectableByMouse)
        self.code.setStyleSheet(f"color: {Theme.accent}; padding: 12px;")
        self.hint = QLabel("Getting a code from Microsoft…", objectName="muted")
        self.hint.setAlignment(Qt.AlignCenter)
        self.hint.setWordWrap(True)
        v.addWidget(self.code)
        v.addWidget(self.hint)

        from .modern import PillButton
        row = QHBoxLayout()
        row.setSpacing(10)
        row.addStretch()
        cancel = PillButton("Cancel", None, "ghost")
        cancel.clicked.connect(self.reject)
        self.open_btn = PillButton("Copy code and open browser", "search", "primary")
        self.set_default(self.open_btn)
        self.open_btn.setEnabled(False)
        self.open_btn.clicked.connect(self.open_browser)
        row.addWidget(cancel)
        row.addWidget(self.open_btn)
        v.addLayout(row)
        self.resize(460, 0)

        workers.run(auth.start_device_login, client_id, done=self.got_code, failed=self.fail)

    def got_code(self, flow):
        self.flow = flow
        self.code.setText(flow["user_code"])
        self.hint.setText(f"Enter this code at {flow['verification_uri']}")
        self.open_btn.setEnabled(True)
        workers.run(self._wait, done=self.success, failed=self.fail)

    def _wait(self):
        tokens = auth.wait_for_device_login(self.client_id, self.flow, lambda: self.cancelled)
        return auth.complete_login(tokens)

    def open_browser(self):
        QGuiApplication.clipboard().setText(self.flow["user_code"])
        QDesktopServices.openUrl(QUrl(self.flow["verification_uri"]))

    def success(self, account):
        self.account = account
        self.accept()

    def fail(self, msg):
        if not self.cancelled:
            self.reject()
            tell(self.host, "Sign-in failed", msg, "error")

    def reject(self):
        self.cancelled = True
        super().reject()


class NewInstanceDialog(Sheet):
    def __init__(self, parent, show_snapshots: bool):
        super().__init__(parent)
        self.setWindowTitle("New instance")
        v = QVBoxLayout(self)
        v.setContentsMargins(24, 22, 24, 20)
        v.addWidget(_title("New instance", "Its own worlds, mods and settings, separate from your others."))

        form = QFormLayout()
        form.setSpacing(12)
        self.name = QLineEdit(placeholderText="Survival")
        self.description = QLineEdit(placeholderText="A world to call your own")
        self.version = QComboBox()
        self.version.addItem("Loading versions…")
        self.version.setEnabled(False)
        snap_row = _toggle_row("Snapshots", show_snapshots)
        self.snapshots = snap_row.toggle
        self.snapshots.toggled.connect(self.load_versions)

        from .widgets import ChoiceCards
        self.loader = ChoiceCards([("fabric", "DART Client", "Fabric, with all the extras"),
                                   ("vanilla", "Plain Minecraft", "No mods, just the game")], "fabric")
        self.wanted_loader = "fabric"  # what the player picked; kept while versions load
        self.loader.changed.connect(self.pick_loader)
        loaders = QHBoxLayout()
        loaders.addWidget(self.loader, 1)

        perf_row = _toggle_row("FPS pack", True, "Sodium, Lithium, C2ME, ModernFix and more, matched to this version")
        self.perf, self.perf_row = perf_row.toggle, perf_row
        self.version.currentTextChanged.connect(self.update_options)

        # Bring settings, packs and mods over from an instance you already have.
        self.copy_from = QComboBox()
        self.copy_from.addItem("Start fresh", None)
        played = sorted(instances.all_instances(), key=lambda i: -(i.data.get("last_played") or 0))
        for inst in played:
            self.copy_from.addItem(f"{inst.name}   ·   {inst.subtitle()}", str(inst.folder))
        if played:
            self.copy_from.setCurrentIndex(1)  # the one played last
        self.copy_from.setToolTip("Copies game settings and keybinds, resource packs, shaders and mods. "
                                  "Mods are fetched again for the version you pick here.")

        # one column: a label above each thing, grouped like a game's setup screen
        def label(text):
            return QLabel(text, objectName="formLabel")
        col = QVBoxLayout()
        col.setSpacing(6)
        col.addWidget(label("Name"))
        col.addWidget(self.name)
        col.addSpacing(6)
        col.addWidget(label("Minecraft version"))
        vrow = QHBoxLayout()
        vrow.setSpacing(12)
        vrow.addWidget(self.version, 1)
        vrow.addWidget(snap_row)
        col.addLayout(vrow)
        col.addSpacing(6)
        col.addWidget(label("Play with"))
        col.addLayout(loaders)
        col.addSpacing(4)
        col.addWidget(perf_row)
        col.addSpacing(6)
        col.addWidget(label("Settings, packs and mods from"))
        col.addWidget(self.copy_from)
        col.addSpacing(6)
        col.addWidget(label("Note (optional)"))
        col.addWidget(self.description)
        v.addLayout(col)
        v.addSpacing(8)
        row, self.ok = _buttons(self, "Create instance")
        self.ok.setEnabled(False)
        v.addLayout(row)
        self.resize(520, 0)

        self.fabric_versions = frozenset()
        self.versions_loaded = False
        self.load_versions()
        workers.run(fabric.supported_game_versions, done=self.got_fabric)

    def load_versions(self):
        workers.run(game.list_versions, self.snapshots.isChecked(), done=self.got_versions,
                    failed=lambda m: tell(self, "Couldn't load versions",
                                                  f"Check your internet connection.\n\n{m}", "error"))

    def got_versions(self, versions):
        self.versions_loaded = False  # ignore the empty/partial states while refilling
        self.version.clear()
        self.version.addItems(versions)
        self.versions_loaded = True
        self.version.setEnabled(True)
        self.ok.setEnabled(True)
        self.update_options()

    def pick_loader(self, key):
        self.wanted_loader = key
        self.update_options()

    def got_fabric(self, versions):
        self.fabric_versions = versions
        self.update_options()

    def update_options(self):
        if not self.versions_loaded:
            return  # still showing "Loading versions…"
        v = self.version.currentText()
        fabric_ok = not self.fabric_versions or v in self.fabric_versions
        self.loader.set_enabled("fabric", fabric_ok)
        # Fabric when the player wants it and this version has it; Vanilla otherwise.
        self.loader.set("fabric" if fabric_ok and self.wanted_loader == "fabric" else "vanilla")
        fabric_on = self.loader.value() == "fabric"
        self.perf_row.setEnabled(fabric_on)
        if not fabric_on and self.perf.isChecked():
            self.perf.setChecked(False)  # Vanilla means vanilla: no mods
            self._perf_auto_off = True
        elif fabric_on and getattr(self, "_perf_auto_off", False):
            self.perf.setChecked(True)  # back to Fabric: performance mode back on
            self._perf_auto_off = False

    def create(self):
        loader = self.loader.value()
        inst = instances.create(self.name.text().strip() or self.version.currentText(),
                                self.version.currentText(), loader,
                                loader == "fabric" and self.perf.isChecked(),
                                self.description.text().strip())
        src = self.copy_from.currentData()
        if src:
            from pathlib import Path
            try:
                inst.copy_setup_from(instances.Instance(Path(src)))
            except (OSError, ValueError) as e:
                print(f"[DART Client] couldn't copy the setup: {e}")
        return inst


class VideoSettingsDialog(Sheet):
    def __init__(self, parent, inst, recommended: bool):
        super().__init__(parent)
        self.inst = inst
        self.recommended = recommended
        self._refreshing = False
        self.named_presets = self._supports_named_presets(inst.data.get("mc_version", ""))
        # Keep dialog construction immediate. GPU enumeration is slower on some
        # Windows/macOS systems, so the full scan below runs on a worker thread.
        self.system = hardware.detect_system(include_gpus=False)
        self.java_major = hardware.java_major_for_minecraft(inst.data.get("mc_version", ""))
        self.profile = hardware.recommend(self.system, self.java_major)
        self.changed = []
        self.edited = False
        self.values = (performance.recommended_settings(inst.game_dir, self.system, self.java_major) if recommended
                       else performance.read_game_settings(inst.game_dir))
        defaults = performance.recommended_settings(inst.game_dir, self.system, self.java_major)
        for key, value in defaults.items():
            self.values.setdefault(key, value)

        self.setWindowTitle(f"{inst.name} video settings")
        v = QVBoxLayout(self)
        v.setContentsMargins(24, 22, 24, 20)
        heading = "Recommended video settings" if recommended else "Video settings"
        v.addWidget(_title(heading,
                           "Applies on the next launch. Changes you make in Minecraft appear here."))
        machine_text = hardware.summary(self.system).replace("GPU unknown", "checking graphics hardware…")
        self.machine = QLabel(machine_text, objectName="muted")
        self.machine.setWordWrap(True)
        v.addWidget(self.machine)

        form = QFormLayout()
        form.setVerticalSpacing(6)
        form.setHorizontalSpacing(14)
        form.setContentsMargins(0, 2, 6, 2)
        self.render_distance = self._number(2, 32, "renderDistance", 10)
        self.simulation_distance = self._number(5, 32, "simulationDistance", 8)
        self.fps_cap = self._number(10, 260, "maxFps", 260)
        self.vsync = QCheckBox("Sync to monitor refresh rate")
        self.vsync.setChecked(self._bool("enableVsync", False))
        self.graphics = QComboBox()
        choices = [("Fast", "fast"), ("Fancy", "fancy"), ("Fabulous!", "fabulous")]
        if self.named_presets:
            choices.append(("Custom", "custom"))
        for label, value in choices:
            self.graphics.addItem(label, value)
        self.graphics.setCurrentIndex(self.graphics.findData(self._graphics_value()))
        self.graphics_api = None
        api_choices = performance.graphics_api_choices(inst.data.get("mc_version", ""))
        if api_choices:
            current_settings = performance.read_game_settings(inst.game_dir) if recommended else self.values
            backend = current_settings.get(performance.GRAPHICS_API_OPTION, '"default"').strip('"')
            self.graphics_api = QComboBox()
            for label, value in api_choices:
                self.graphics_api.addItem(label, value)
            self.graphics_api.setCurrentIndex(max(0, self.graphics_api.findData(backend)))
            self.initial_graphics_api = self.graphics_api.currentData()
            self.graphics_api.setToolTip("Uses Minecraft's native renderer on the next launch. "
                                         "Choose OpenGL for Iris shader packs.")
            self.graphics_api.currentIndexChanged.connect(self._mark_edited)
        self.particles = QComboBox()
        for label, value in (("Minimal", "2"), ("Decreased", "1"), ("All", "0")):
            self.particles.addItem(label, value)
        particle_index = self.particles.findData(str(self.values.get("particles", "1")))
        self.particles.setCurrentIndex(particle_index if particle_index >= 0 else 1)
        self.clouds = QComboBox()
        for label, value in (("Off", '"false"'), ("Fast", '"fast"'), ("Fancy", '"fancy"')):
            self.clouds.addItem(label, value)
        cloud_index = self.clouds.findData(self._cloud_value())
        self.clouds.setCurrentIndex(cloud_index if cloud_index >= 0 else 0)
        self.shadows = QCheckBox("Show entity shadows")
        self.shadows.setChecked(self._bool("entityShadows", False))
        self.smooth_lighting = QCheckBox("Smooth lighting")
        self.smooth_lighting.setChecked(self._bool("ao", False))
        self.memory = QComboBox()
        start_memory = self.profile["memory_mb"] if recommended else int(inst.data.get("memory_mb") or 0)
        self._fill_memory_options(start_memory, recommended)
        self.jvm_gc = QComboBox()
        self._fill_gc_options(recommended, self.profile["gc"] if recommended else inst.data.get("jvm_gc", "global"))

        form.addRow("Render distance", self._number_row(self.render_distance, "Render distance", "chunks"))
        form.addRow("Simulation distance", self._number_row(self.simulation_distance, "Simulation distance", "chunks"))
        fps_row = self._number_row(self.fps_cap, "FPS limit", "FPS")
        fps_row.setToolTip("260 is Minecraft's unlimited setting")
        form.addRow("FPS limit", fps_row)
        form.addRow("VSync", self.vsync)
        form.addRow("Graphics", self.graphics)
        if self.graphics_api is not None:
            form.addRow("Graphics API", self.graphics_api)
        form.addRow("Particles", self.particles)
        form.addRow("Clouds", self.clouds)
        form.addRow("Entity shadows", self.shadows)
        form.addRow("Smooth lighting", self.smooth_lighting)
        form.addRow("Memory for Minecraft", self.memory)
        form.addRow("Java garbage collector", self.jvm_gc)
        form_body = QWidget()
        form_body.setLayout(form)
        controls = QScrollArea()
        controls.setWidgetResizable(True)
        controls.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
        controls.setMinimumHeight(145)
        controls.setWidget(form_body)
        controls.viewport().setAutoFillBackground(False)
        form_body.setAutoFillBackground(False)
        v.addWidget(controls, 1)

        self.note = QLabel(" ", objectName="muted")
        self.note.setWordWrap(True)
        self.note.setVisible(recommended)
        v.addWidget(self.note)
        row, self.save_button = _buttons(self, "Save settings")
        v.addLayout(row)
        for control, signal in ((self.render_distance, self.render_distance.valueChanged),
                                (self.simulation_distance, self.simulation_distance.valueChanged),
                                (self.fps_cap, self.fps_cap.valueChanged),
                                (self.vsync, self.vsync.toggled), (self.graphics, self.graphics.currentIndexChanged),
                                (self.particles, self.particles.currentIndexChanged),
                                (self.clouds, self.clouds.currentIndexChanged), (self.shadows, self.shadows.toggled),
                                (self.smooth_lighting, self.smooth_lighting.toggled),
                                (self.memory, self.memory.currentIndexChanged),
                                (self.jvm_gc, self.jvm_gc.currentIndexChanged)):
            signal.connect(self._mark_edited)
        if str(inst.folder) in instances.RUNNING:
            self.save_button.setEnabled(False)
            self.note.setText("Close this Minecraft instance before changing its video settings.")
            self.note.show()
        elif recommended:
            self.save_button.setEnabled(False)
            self.note.setText("Checking graphics hardware to tune the recommendations…")
        self.resize(560, 0)
        self._hardware_task = workers.run(hardware.detect_system, done=self._hardware_detected,
                                          failed=self._hardware_failed)

    def _mark_edited(self, *_):
        if not self._refreshing:
            self.edited = True

    def _fill_memory_options(self, selected, recommended):
        self.memory.blockSignals(True)
        self.memory.clear()
        if recommended:
            self.memory.addItem(f"Detected · {selected / 1024:g} GB", selected)
        else:
            global_memory = config.load().get("max_memory_mb", 5120)
            self.memory.addItem(f"Same as Settings · {global_memory / 1024:g} GB", 0)
        for mb in range(2048, 5633, 512):
            if recommended and mb == selected:
                continue
            self.memory.addItem(f"{mb / 1024:g} GB", mb)
        if selected and self.memory.findData(selected) < 0:
            self.memory.addItem(f"Current · {selected / 1024:g} GB", selected)
        index = self.memory.findData(selected)
        self.memory.setCurrentIndex(index if index >= 0 else 0)
        self.memory.blockSignals(False)

    def _fill_gc_options(self, recommended, selected):
        self.jvm_gc.blockSignals(True)
        self.jvm_gc.clear()
        if recommended:
            name = "ZGC · low pauses" if selected == "zgc" else "G1 · balanced"
            self.jvm_gc.addItem(f"Recommended · {name}", selected)
        else:
            self.jvm_gc.addItem("Same as launcher Settings", "global")
        choices = [("Balanced (G1)", "g1")]
        if self.java_major >= 21:
            choices.append(("Low pauses (ZGC)", "zgc"))
        for label, value in choices:
            if self.jvm_gc.findData(value) < 0:
                self.jvm_gc.addItem(label, value)
        index = self.jvm_gc.findData(selected)
        self.jvm_gc.setCurrentIndex(index if index >= 0 else 0)
        self.jvm_gc.blockSignals(False)

    def _hardware_detected(self, system):
        self.system = system
        self.profile = hardware.recommend(system, self.java_major)
        profile_name = {"low": "Performance focused", "balanced": "Balanced", "high": "High performance"}
        self.machine.setText(f"{hardware.summary(system)}\nSuggested profile: {profile_name[self.profile['tier']]}")
        if self.recommended and not self.edited:
            self._refreshing = True
            fresh = performance.recommended_settings(self.inst.game_dir, system, self.java_major)
            self.render_distance.setValue(int(fresh["renderDistance"]))
            self.simulation_distance.setValue(int(fresh["simulationDistance"]))
            self.fps_cap.setValue(int(fresh["maxFps"]))
            self.particles.setCurrentIndex(max(0, self.particles.findData(fresh["particles"])))
            self.clouds.setCurrentIndex(max(0, self.clouds.findData(fresh["renderClouds"])))
            self.vsync.setChecked(str(fresh["enableVsync"]).strip('"').lower() == "true")
            self.shadows.setChecked(str(fresh["entityShadows"]).strip('"').lower() == "true")
            self.smooth_lighting.setChecked(str(fresh["ao"]).strip('"').lower() == "true")
            self.memory.blockSignals(True)
            self._fill_memory_options(self.profile["memory_mb"], True)
            self.jvm_gc.blockSignals(True)
            self._fill_gc_options(True, self.profile["gc"])
            self.jvm_gc.blockSignals(False)
            self.memory.blockSignals(False)
            self.values = fresh
            self._refreshing = False
        if self.save_button.isEnabled() is False and str(self.inst.folder) not in instances.RUNNING:
            self.save_button.setEnabled(True)
            self.note.setText("Recommendations use local hardware details. Review them, then save for the next launch.")

    def _hardware_failed(self, error):
        self.machine.setText(hardware.summary(self.system))
        if self.recommended and str(self.inst.folder) not in instances.RUNNING:
            self.save_button.setEnabled(True)
            self.note.setText("Graphics details weren't available. The recommendations use CPU and memory data.")

    @staticmethod
    def _number_row(slider, label, unit):
        row = QHBoxLayout()
        row.setContentsMargins(0, 0, 0, 0)
        row.setSpacing(8)
        slider.setAccessibleName(label)
        slider.setMinimumWidth(105)
        slider.setFixedHeight(26)
        row.addWidget(slider, 1)
        value = QSpinBox(objectName="videoValue")
        value.setAccessibleName(f"{label} in {unit}")
        value.setRange(slider.minimum(), slider.maximum())
        value.setButtonSymbols(QAbstractSpinBox.NoButtons)
        value.setKeyboardTracking(False)
        value.setAlignment(Qt.AlignCenter)
        value.setFixedWidth(51)
        value.setFixedHeight(26)
        value.setValue(slider.value())
        slider.valueChanged.connect(value.setValue)
        value.valueChanged.connect(slider.setValue)
        row.addWidget(value)
        unit_label = QLabel(unit, objectName="muted")
        unit_label.setFixedWidth(unit_label.fontMetrics().horizontalAdvance("chunks") + 12)
        row.addWidget(unit_label)
        holder = QWidget()
        holder.setLayout(row)
        return holder

    def _number(self, low, high, key, default):
        slider = QSlider(Qt.Horizontal)
        slider.setRange(low, high)
        slider.setSingleStep(1)
        slider.setPageStep(max(1, (high - low) // 10))
        slider.setTracking(True)
        try:
            slider.setValue(int(self.values.get(key, default)))
        except (TypeError, ValueError):
            slider.setValue(default)
        slider.setToolTip(f"{low}–{high}; use the arrow keys for single steps")
        return slider

    def _bool(self, key, default):
        value = str(self.values.get(key, str(default).lower())).strip().strip('"').lower()
        return value in ("true", "1", "on")

    def _cloud_value(self):
        value = str(self.values.get("renderClouds", '"false"')).strip().strip('"').lower()
        return {"false": '"false"', "off": '"false"', "fast": '"fast"',
                "true": '"fancy"', "fancy": '"fancy"'}.get(value, '"false"')

    def _graphics_value(self):
        if self.named_presets:
            value = str(self.values.get("graphicsPreset", '"custom"')).strip().strip('"').lower()
        else:
            value = {"0": "fast", "1": "fancy", "2": "fabulous"}.get(
                str(self.values.get("graphicsMode", "0")), "fast")
        return value if value in ("fast", "fancy", "fabulous", "custom") else "fast"

    @staticmethod
    def _supports_named_presets(version):
        try:
            parts = tuple(int(part.split("-", 1)[0]) for part in version.split(".")[:3])
        except ValueError:
            parts = (0,)
        return parts >= (1, 21, 11)

    def accept(self):
        if str(self.inst.folder) in instances.RUNNING:
            self.note.setText("Close this Minecraft instance before changing its video settings.")
            self.note.show()
            return
        values = {
            "renderDistance": str(self.render_distance.value()),
            "simulationDistance": str(self.simulation_distance.value()),
            "maxFps": str(self.fps_cap.value()),
            "enableVsync": str(self.vsync.isChecked()).lower(),
            "particles": self.particles.currentData(),
            "renderClouds": self.clouds.currentData(),
            "entityShadows": str(self.shadows.isChecked()).lower(),
            "ao": str(self.smooth_lighting.isChecked()).lower(),
        }
        preset = self.graphics.currentData()
        if self.named_presets:
            values["graphicsPreset"] = f'"{preset}"'
            values["graphicsMode"] = {"fast": "0", "fancy": "1", "fabulous": "2"}.get(
                preset, self.values.get("graphicsMode", "0"))
        else:
            values["graphicsMode"] = {"fast": "0", "fancy": "1", "fabulous": "2"}[preset]
        if self.graphics_api is not None:
            backend = self.graphics_api.currentData()
            if backend != self.initial_graphics_api:
                values[performance.GRAPHICS_API_OPTION] = f'"{backend}"'
        try:
            changed = self.inst.save_video_settings(values, self.memory.currentData(), self.jvm_gc.currentData())
        except (OSError, RuntimeError) as e:
            tell(self, "Couldn't save video settings", str(e), "error")
            return
        self.changed = changed
        super().accept()


class InstanceSettingsDialog(Sheet):
    def __init__(self, parent, inst):
        super().__init__(parent)
        self.inst = inst
        self.setWindowTitle(f"{inst.name} settings")
        v = QVBoxLayout(self)
        v.setContentsMargins(24, 22, 24, 20)
        v.addWidget(_title(inst.name, inst.subtitle()))

        form = QFormLayout()
        form.setSpacing(12)
        self.name = QLineEdit(inst.name)
        self.description = QLineEdit(inst.data.get("description", ""))
        self.memory = QComboBox()
        self.memory.addItem("Same as Settings", 0)
        for gb in (2, 3, 4, 4.5, 5, 5.5):
            self.memory.addItem(f"{gb:g} GB", int(gb * 1024))
        current = min(inst.data.get("memory_mb") or 0, 5632)
        found = self.memory.findData(current)
        if found < 0:  # an older custom value: keep it selectable
            self.memory.addItem(f"{current / 1024:g} GB", current)
            found = self.memory.count() - 1
        self.memory.setCurrentIndex(found)

        # Minecraft version: change it and the player's mods follow (fetched for the new version).
        self.mc = QComboBox()
        self.mc.addItem(inst.data["mc_version"])
        self.mc.setToolTip("Worlds, settings and your Modrinth mods come along; "
                           "the mods are fetched again for the new version on the next Play.")
        if not inst.data.get("modpack"):
            workers.run(game.list_versions, False, done=self.got_versions)
        else:
            self.mc.setEnabled(False)
            self.mc.setToolTip("A modpack's version is set by the pack.")

        colors = QHBoxLayout()
        self.color = inst.color
        self.swatches = []
        for c in instances.INSTANCE_COLORS:
            b = QPushButton(objectName="swatch", checkable=True)
            b.setStyleSheet(f"QPushButton {{ background: {c}; border: 2px solid transparent; }}"
                            f"QPushButton:checked {{ border-color: {Theme.p['text']}; }}")
            b.setChecked(c == self.color)
            b.clicked.connect(lambda _=False, c=c: self.pick(c))
            self.swatches.append((c, b))
            colors.addWidget(b)
        colors.addStretch()

        form.addRow("Name", self.name)
        form.addRow("Description", self.description)
        form.addRow("Color", colors)
        form.addRow("Version", self.mc)
        form.addRow("Memory", self.memory)
        perf_row = _toggle_row("Performance mode: speed-up mods matched to this version, "
                               "kept up to date, and fast settings", inst.performance)
        self.perf = perf_row.toggle
        form.addRow("Performance", perf_row)
        video_buttons = QHBoxLayout()
        recommended = QPushButton("Get optimizations")
        recommended.setObjectName("accent")
        recommended.setToolTip("Start with DART Client's recommended video settings, then adjust them.")
        recommended.clicked.connect(lambda: self.video_settings(True))
        own = QPushButton("Set my own")
        own.setToolTip("Edit the current Minecraft video settings.")
        own.clicked.connect(lambda: self.video_settings(False))
        video_buttons.addWidget(recommended)
        video_buttons.addWidget(own)
        video_buttons.setSpacing(8)
        form.addRow("Video settings", video_buttons)
        if str(inst.folder) in instances.RUNNING:
            recommended.setEnabled(False)
            own.setEnabled(False)
            recommended.setToolTip("Close this Minecraft instance before changing its video settings.")
            own.setToolTip("Close this Minecraft instance before changing its video settings.")
        v.addLayout(form)
        v.addSpacing(8)
        row, _ = _buttons(self, "Save")
        v.addLayout(row)
        self.resize(460, 0)

    def got_versions(self, versions):
        try:
            current = self.inst.data["mc_version"]
            self.mc.blockSignals(True)
            self.mc.clear()
            if current not in versions:
                self.mc.addItem(current)
            self.mc.addItems(versions)
            self.mc.setCurrentText(current)
            self.mc.blockSignals(False)
        except RuntimeError:
            pass  # the dialog was closed first

    def video_settings(self, recommended: bool):
        dialog = VideoSettingsDialog(self, self.inst, recommended)
        if dialog.exec() == Sheet.Accepted:
            memory_index = self.memory.findData(self.inst.data.get("memory_mb") or 0)
            if memory_index < 0:
                self.memory.addItem(f"{self.inst.data['memory_mb'] / 1024:g} GB",
                                    self.inst.data["memory_mb"])
                memory_index = self.memory.count() - 1
            self.memory.setCurrentIndex(memory_index)
            tell(self, "Video settings saved",
                 (f"Saved {len(dialog.changed)} settings. They apply the next time this instance starts."
                  if dialog.changed else "These settings already match Minecraft."), "success")

    def pick(self, color):
        self.color = color
        for c, b in self.swatches:
            b.setChecked(c == color)

    def save(self):
        d = self.inst.data
        d["name"] = self.name.text().strip() or d["name"]
        d["description"] = self.description.text().strip()
        d["color"] = self.color
        d["memory_mb"] = int(self.memory.currentData() or 0)
        self.inst.save()
        self.inst.match_folder()  # the folder follows the name
        new_mc = self.mc.currentText().strip()
        if new_mc and new_mc != self.inst.data["mc_version"]:
            if self.inst.data["loader"] == "fabric":
                try:
                    ok = new_mc in fabric.supported_game_versions()
                except Exception:
                    ok = True
                if not ok:
                    tell(self, "Version", f"Fabric isn't available for Minecraft {new_mc} yet.", "warning")
                    return
            self.inst.change_version(new_mc)
        if self.perf.isChecked() != self.inst.performance:
            try:
                self.inst.set_performance(self.perf.isChecked())
            except Exception as e:
                tell(self, "Performance mode", f"Couldn't change performance mode: {e}", "error")
