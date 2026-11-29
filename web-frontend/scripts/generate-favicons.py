"""Generate theme-aware favicons from smart-factory-logo.png."""
from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageOps

ROOT = Path(__file__).resolve().parents[1] / "public"
SOURCE = ROOT / "smart-factory-logo.png"


def flatten_on(color: tuple[int, int, int], src: Image.Image) -> Image.Image:
    background = Image.new("RGBA", src.size, (*color, 255))
    return Image.alpha_composite(background, src.convert("RGBA"))


def resize_square(img: Image.Image, size: int) -> Image.Image:
    return img.resize((size, size), Image.Resampling.LANCZOS)


def main() -> None:
    src = Image.open(SOURCE).convert("RGBA")
    dark_rgb = flatten_on((0, 0, 0), src).convert("RGB")
    light_rgb = ImageOps.invert(dark_rgb)

    sizes = {
        "favicon-dark.png": 32,
        "favicon-light.png": 32,
        "apple-touch-icon-dark.png": 180,
        "apple-touch-icon-light.png": 180,
        "icon-192-dark.png": 192,
        "icon-192-light.png": 192,
    }

    for name, size in sizes.items():
        base = dark_rgb if "dark" in name else light_rgb
        resize_square(base, size).save(ROOT / name, optimize=True)

    ico_images = [resize_square(dark_rgb, s) for s in (16, 32, 48)]
    ico_images[0].save(
        ROOT / "favicon.ico",
        format="ICO",
        sizes=[(im.width, im.height) for im in ico_images],
        append_images=ico_images[1:],
    )
    print("Wrote favicons to", ROOT)


if __name__ == "__main__":
    main()