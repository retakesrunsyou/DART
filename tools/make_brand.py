"""Export DART's shared SVG mark for the installers, Fabric, and Discord.

Run with PySide6-Essentials and Pillow. make_capes.py uses the same mark.
"""

from functools import cache
from io import BytesIO
import os
from pathlib import Path
from xml.etree import ElementTree

from PIL import Image, ImageFilter
from PySide6.QtCore import QBuffer, QIODevice
from PySide6.QtGui import QGuiApplication, QImage, QPainter
from PySide6.QtSvg import QSvgRenderer


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "assets"
GAME = ROOT / "client/core/src/main/resources/assets/peregrine-client"
SOURCE = ASSETS / "dart-client-mark.svg"
SVG_NS = "http://www.w3.org/2000/svg"


@cache
def graphics():
    os.environ.setdefault("QT_QPA_PLATFORM", "offscreen")
    return QGuiApplication.instance() or QGuiApplication([])


def raster(svg, width, height):
    graphics()
    renderer = QSvgRenderer(svg)
    if not renderer.isValid():
        raise ValueError("Invalid DART artwork")
    canvas = QImage(width, height, QImage.Format_ARGB32_Premultiplied)
    canvas.fill(0)
    painter = QPainter(canvas)
    painter.setRenderHint(QPainter.Antialiasing)
    renderer.render(painter)
    painter.end()
    buffer = QBuffer()
    buffer.open(QIODevice.WriteOnly)
    if not canvas.save(buffer, "PNG"):
        raise RuntimeError("Could not encode DART artwork")
    return Image.open(BytesIO(bytes(buffer.data()))).convert("RGBA")


@cache
def monogram_alpha():
    ElementTree.register_namespace("", SVG_NS)
    svg = ElementTree.fromstring(SOURCE.read_bytes())
    svg.remove(svg.find(f"{{{SVG_NS}}}rect"))
    alpha = raster(ElementTree.tostring(svg), 1024, 1024).getchannel("A")
    return alpha.crop(alpha.getbbox())


def monogram(width, height):
    """A white DC mark centered in a texture, with a transparent background."""
    alpha = monogram_alpha().copy()
    alpha.thumbnail((width, height), Image.Resampling.LANCZOS)
    mask = Image.new("L", (width, height))
    mask.paste(alpha, ((width - alpha.width) // 2, (height - alpha.height) // 2))
    image = Image.new("RGBA", mask.size, "white")
    image.putalpha(mask)
    return image


def inset_mark(width, height, content_width, content_height):
    image = Image.new("RGBA", (width, height))
    image.paste(monogram(content_width, content_height), ((width - content_width) // 2, (height - content_height) // 2))
    return image


def main():
    svg = SOURCE.read_bytes()
    (ROOT / "dart-client.svg").write_bytes(svg)
    icon = raster(svg, 512, 512)
    icon.save(ASSETS / "dart-client-512.png", optimize=True)
    icon.save(ASSETS / "discord/dart-client.png", optimize=True)
    icon.save(ASSETS / "dart-client.ico", sizes=[(n, n) for n in (16, 24, 32, 48, 64, 128, 256)])
    raster(svg, 128, 128).save(GAME / "icon.png", optimize=True)

    window_icons = GAME / "window-icon/icons"
    window_icons.mkdir(parents=True, exist_ok=True)
    for size in (16, 32, 48, 128, 256):
        raster(svg, size, size).save(window_icons / f"icon_{size}x{size}.png", optimize=True)
    icon.save(window_icons / "minecraft.icns")

    textures = GAME / "textures"
    # The bitmap font scales a 32px high cell to eight GUI pixels.
    inset_mark(56, 32, 52, 26).save(textures / "font/logo.png")
    inset_mark(224, 128, 208, 104).save(textures / "font/logo_big.png")
    for size in (64, 128, 256, 512):
        inset_mark(size, size, round(size * 0.82), size).save(textures / f"gui/falcon/{size}.png")
    glow = inset_mark(256, 256, 190, 160)
    glow.putalpha(glow.getchannel("A").filter(ImageFilter.GaussianBlur(13)))
    glow.save(textures / "gui/falcon_glow.png")
    effect = inset_mark(512, 512, 330, 260)
    effect.save(textures / "fx/logo.png")
    effect.save(textures / "fx/add/logo.png")

    wordmark = (ASSETS / "dart-wordmark.svg").read_bytes()
    for width in (256, 512, 1024):
        raster(wordmark, width, round(width * 160 / 620)).save(textures / f"gui/wordmark/{width}.png")


if __name__ == "__main__":
    main()
