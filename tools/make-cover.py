"""Builds the dsh-planet cover (1600x1600) and mod icon (512x512).

The title uses the same two-line bilingual lockup as the previous cover:
large Chinese name, small letterspaced English subtitle.
Run with the bundled Python (Pillow) from the workspace dependencies.
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "assets" / "cover-base.jpg"
COVER = ROOT / "assets" / "cover.png"
ICON = ROOT / "icon.png"

FONT_BOLD = "C:/Windows/Fonts/msyhbd.ttc"
FONT_REGULAR = "C:/Windows/Fonts/msyh.ttc"

SIZE = 1600
TITLE = "自定义工坊"
SUBTITLE = "CUSTOM WORKSHOP"


def letterspaced(draw, xy, text, font, spacing, fill):
    total = sum(draw.textlength(ch, font=font) for ch in text) + spacing * (len(text) - 1)
    x = xy[0] - total / 2
    for ch in text:
        draw.text((x, xy[1]), ch, font=font, fill=fill, anchor="ls")
        x += draw.textlength(ch, font=font) + spacing


def text_layer(size, draw_fn):
    layer = Image.new("RGBA", size, (0, 0, 0, 0))
    draw_fn(ImageDraw.Draw(layer))
    return layer


def main():
    base = Image.open(SRC).convert("RGBA").resize((SIZE, SIZE), Image.LANCZOS)

    # Soft bottom gradient so the title stays readable over the starfield.
    overlay = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    start = int(SIZE * 0.55)
    for y in range(start, SIZE):
        t = (y - start) / (SIZE - start)
        alpha = int(150 * t ** 1.6)
        od.line([(0, y), (SIZE, y)], fill=(2, 4, 9, alpha))
    base = Image.alpha_composite(base, overlay)

    # Title lockup.
    title_font = ImageFont.truetype(FONT_BOLD, 180)
    sub_font = ImageFont.truetype(FONT_REGULAR, 52)
    title_y = 1318
    sub_y = 1516

    # Shadow layer: blur makes the text readable on both planet and stars.
    def shadow(d):
        d.text((SIZE / 2, title_y + 8), TITLE, font=title_font, fill=(0, 0, 0, 190), anchor="mm")
        letterspaced(d, (SIZE / 2, sub_y + 5), SUBTITLE, sub_font, 16, (0, 0, 0, 200))

    sh = text_layer((SIZE, SIZE), shadow).filter(ImageFilter.GaussianBlur(9))
    base = Image.alpha_composite(base, sh)

    def text(d):
        d.text((SIZE / 2, title_y), TITLE, font=title_font, fill=(244, 249, 251, 255), anchor="mm")
        letterspaced(d, (SIZE / 2, sub_y), SUBTITLE, sub_font, 16, (182, 214, 226, 250))

    base = Image.alpha_composite(base, text_layer((SIZE, SIZE), text))

    COVER.parent.mkdir(parents=True, exist_ok=True)
    base.save(COVER, "PNG")
    base.resize((512, 512), Image.LANCZOS).save(ICON, "PNG")
    print(f"wrote {COVER} ({COVER.stat().st_size} bytes)")
    print(f"wrote {ICON} ({ICON.stat().st_size} bytes)")


if __name__ == "__main__":
    main()
