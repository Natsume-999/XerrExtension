"""生成 image.yml 示例引用的占位贴图 assets/item_browser.png。"""

from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
TARGET = ROOT / "src" / "main" / "resources" / "assets" / "item_browser.png"
SIDE = 18


def main() -> None:
    TARGET.parent.mkdir(parents=True, exist_ok=True)
    image = Image.new("RGBA", (SIDE, SIDE), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rectangle([0, 0, SIDE - 1, SIDE - 1], fill=(38, 96, 180, 255))
    draw.rectangle([0, 0, SIDE - 1, SIDE - 1], outline=(196, 220, 255, 255))
    draw.rectangle([3, 3, SIDE - 4, SIDE - 4], fill=(238, 244, 255, 255))
    image.save(TARGET)
    print("generated", TARGET)


if __name__ == "__main__":
    main()
