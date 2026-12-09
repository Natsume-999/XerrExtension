"""Generates the optional Xerr bossbar skin used by the Chemdah dialogue theme."""

from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent
TEXTURES = ROOT / "bossbar" / "textures"
WIDTH, HEIGHT = 182, 5


def background() -> Image.Image:
    image = Image.new("RGBA", (WIDTH, HEIGHT), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rectangle([0, 0, WIDTH - 1, HEIGHT - 1], fill=(18, 18, 22, 190))
    draw.rectangle([0, 0, WIDTH - 1, 0], fill=(198, 160, 74, 255))
    draw.rectangle([0, HEIGHT - 1, WIDTH - 1, HEIGHT - 1], fill=(46, 38, 24, 255))
    return image


def progress() -> Image.Image:
    image = Image.new("RGBA", (WIDTH, HEIGHT), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rectangle([0, 0, WIDTH - 1, HEIGHT - 1], fill=(214, 176, 88, 255))
    draw.rectangle([0, 0, WIDTH - 1, 1], fill=(248, 222, 160, 255))
    draw.rectangle([0, HEIGHT - 2, WIDTH - 1, HEIGHT - 2], fill=(156, 118, 52, 255))
    return image


def main() -> None:
    TEXTURES.mkdir(parents=True, exist_ok=True)
    background().save(TEXTURES / "dialog_background.png")
    progress().save(TEXTURES / "dialog_progress.png")
    print("generated", TEXTURES / "dialog_background.png", TEXTURES / "dialog_progress.png")


if __name__ == "__main__":
    main()